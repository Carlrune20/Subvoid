package subvoid.mod.content;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Frame;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;

/**
 * Elevators. A drive at the top of the shaft lifts the platform that hangs below it. The platform is made of blocks while it
 * stands still, and is one entity while it moves.
 */
public final class Elevators {
    private static final int MAX_DEPTH = 64, MAX_WIDTH = 7;
    /** Height of a platform's surface and underside in its block. */
    private static final double TOP = 1, BOTTOM = 0.75;

    private Elevators() {}

    public static final class PlatformBlock extends Block {
        private static final VoxelShape SHAPE = box(0, 16 * BOTTOM, 0, 16, 16 * TOP, 16);

        public PlatformBlock(Properties properties) { super(properties); }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
    }

    public static final class Drive extends Machines.Turning {
        private static final int FORGET_TICKS = 60;
        private static final double BLOCKS_PER_TURN = 1, LOAD_EMPTY = 2, LOAD_PER_BLOCK = 0.5, LOAD_PER_RIDER = 4, LOAD_RESTING = 0.5;

        /** Heights where call panels say it can stop, with ticks until each is forgotten. */
        private final TreeMap<Integer, Integer> stops = new TreeMap<>();
        private @Nullable Integer target;
        private @Nullable Platform platform;
        /** Height of the platform's block when last seen, for its rope and its report. */
        private int height = Integer.MIN_VALUE;
        private String trouble = "";

        Drive(BlockPos pos, BlockState state) { super(pos, state); }

        @Override protected String kind() { return "elevator"; }

        /** The floor it stands at, counted from 1 at the bottom, or 0 while it moves. */
        @Override protected String state() { return String.valueOf(moving() || !stops.containsKey(height) ? 0 : stops.headMap(height, true).size()); }

        private boolean moving() { return platform != null; }

        @Override
        public void receive(String port, Frame frame) {
            int number;
            try {
                number = Integer.parseInt(frame.body());
            } catch (NumberFormatException e) {
                return;
            }
            switch (frame.topic()) {
                case Frame.STOP -> stops.put(number, FORGET_TICKS);
                case Frame.CALL -> go(number);
                // A switch on the same network says 0 and 1 to everyone, which would send it to the bottom.
                case Frame.SET -> { if (frame.to().equals(address()) && number >= 1 && number <= stops.size()) go(stops.keySet().stream().skip(number - 1).findFirst().orElseThrow()); }
                default -> {}
            }
        }

        private void go(int y) {
            if (y >= worldPosition.getY()) return;
            target = y;
            changed();
        }

        @Override
        protected void run(Outbox outbox) {
            stops.entrySet().removeIf(e -> e.setValue(e.getValue() - 1) <= 1);
            if (platform != null && platform.isRemoved()) platform = null;
            if (moving()) return;
            if (level.getGameTime() % 10 == 0 || target != null) look();
            if (target == null || height == Integer.MIN_VALUE) return;
            if (height == target) {
                target = null;
                changed();
                return;
            }
            if (turning().rpm() == 0) return;
            List<BlockPos> blocks = blocks(height);
            AABB area = blocks.isEmpty() ? null : rectangle(blocks);
            if (area == null) {
                trouble = "the platform must be a full rectangle";
                return;
            }
            trouble = "";
            platform = new Platform(Content.PLATFORM_ENTITY.get(), level);
            platform.begin(this, area);
            level.addFreshEntity(platform);
        }

        /** Finds the platform below. */
        private void look() {
            int found = Integer.MIN_VALUE;
            for (int y = worldPosition.getY() - 1; y >= Math.max(level.getMinBuildHeight(), worldPosition.getY() - MAX_DEPTH); y--) {
                BlockState state = level.getBlockState(worldPosition.atY(y));
                if (state.is(Content.ELEVATOR_PLATFORM)) found = y;
                if (!state.isAir()) break;
            }
            if (found == height) return;
            height = found;
            sync();
        }

        private List<BlockPos> blocks(int y) {
            List<BlockPos> found = new ArrayList<>(List.of(worldPosition.atY(y)));
            for (int i = 0; i < found.size(); i++)
                for (var side : Direction.Plane.HORIZONTAL) {
                    BlockPos next = found.get(i).relative(side);
                    if (Math.max(Math.abs(next.getX() - worldPosition.getX()), Math.abs(next.getZ() - worldPosition.getZ())) > MAX_WIDTH / 2) continue;
                    if (!found.contains(next) && level.getBlockState(next).is(Content.ELEVATOR_PLATFORM)) found.add(next);
                }
            return found;
        }

        private static @Nullable AABB rectangle(List<BlockPos> blocks) {
            AABB all = blocks.stream().map(AABB::new).reduce(AABB::minmax).orElseThrow();
            return Math.round(all.getXsize() * all.getZsize()) == blocks.size() ? all : null;
        }

        /** Blocks per tick. */
        double speed() { return Math.abs(turning().rpm()) * BLOCKS_PER_TURN / 1200; }

        @Nullable Integer target() { return target; }

        /** The platform has reached a floor and is made of blocks again. */
        void arrived(int y) {
            if (target != null && target == y) target = null;
            platform = null;
            height = y;
            changed();
            sync();
        }

        void adopt(Platform found) { if (platform == null) platform = found; }

        void trouble(String what) { trouble = what; }

        @Override
        public RotationSpec rotation(String port) {
            if (platform == null) return new RotationSpec(0, 0, LOAD_RESTING);
            return new RotationSpec(0, 0, LOAD_EMPTY + LOAD_PER_BLOCK * platform.area() + LOAD_PER_RIDER * platform.riders().stream().filter(LivingEntity.class::isInstance).count());
        }

        @Override public void rotated(String port, RotationResult result) { turning(result); }

        /** Height of the platform's surface for the rope, or null if there is none. */
        public @Nullable Double ropeEnd(float partialTick) {
            if (height == Integer.MIN_VALUE) return null;
            return level.getEntitiesOfClass(Platform.class, new AABB(worldPosition).expandTowards(0, -MAX_DEPTH, 0)).stream()
                    .map(p -> Mth.lerp(partialTick, p.yOld, p.getY()) + TOP).min(Comparator.naturalOrder()).orElse(height + TOP);
        }

        @Override
        public String reading() {
            String place = height == Integer.MIN_VALUE && !moving() ? "no platform" : moving() ? "moving" : "at height " + height;
            return place + ", " + stops.size() + " floors, " + (trouble.isEmpty() ? "" : trouble + ", ") + super.reading();
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (target != null) tag.putInt("target", target);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            target = tag.contains("target") ? tag.getInt("target") : null;
        }

        @Override
        protected void writeClient(CompoundTag tag) {
            super.writeClient(tag);
            tag.putInt("height", height);
        }

        @Override
        protected void readClient(CompoundTag tag) {
            super.readClient(tag);
            height = tag.getInt("height");
        }
    }

    /** A platform on the move. Its y is that of the blocks it stands for. */
    public static final class Platform extends Entity {
        private static final EntityDataAccessor<BlockPos> LOW = SynchedEntityData.defineId(Platform.class, EntityDataSerializers.BLOCK_POS);
        private static final EntityDataAccessor<BlockPos> HIGH = SynchedEntityData.defineId(Platform.class, EntityDataSerializers.BLOCK_POS);
        private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(Platform.class, EntityDataSerializers.FLOAT);
        /** How long blocks and entity overlap, so that nobody falls through while one replaces the other. */
        private static final int HANDOVER = 4;
        /** How far a client lets its own reckoning drift from the server's. */
        private static final double DRIFT = 0.5;

        private BlockPos drive = BlockPos.ZERO;
        private int age, leaving;

        public Platform(EntityType<?> type, Level level) {
            super(type, level);
            noPhysics = true;
            blocksBuilding = true;
        }

        private void begin(Drive drive, AABB area) {
            this.drive = drive.getBlockPos();
            BlockPos at = this.drive.atY((int) area.minY);
            entityData.set(LOW, BlockPos.containing(area.minX, area.minY, area.minZ).subtract(at));
            entityData.set(HIGH, BlockPos.containing(area.maxX - 1, area.minY, area.maxZ - 1).subtract(at));
            setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        }

        @Override
        protected void defineSynchedData(SynchedEntityData.Builder builder) {
            builder.define(LOW, BlockPos.ZERO);
            builder.define(HIGH, BlockPos.ZERO);
            builder.define(SPEED, 0f);
        }

        @Override
        public void onSyncedDataUpdated(EntityDataAccessor<?> changed) {
            super.onSyncedDataUpdated(changed);
            if (changed.equals(LOW) || changed.equals(HIGH)) setBoundingBox(makeBoundingBox());
        }

        public BlockPos low() { return entityData.get(LOW); }

        public BlockPos high() { return entityData.get(HIGH); }

        int area() { return (high().getX() - low().getX() + 1) * (high().getZ() - low().getZ() + 1); }

        @Override
        protected AABB makeBoundingBox() {
            // The constructor of the parent class asks before the data exists.
            if (entityData == null) return super.makeBoundingBox();
            double x = getX() - 0.5, z = getZ() - 0.5;
            return new AABB(x + low().getX(), getY() + BOTTOM, z + low().getZ(), x + high().getX() + 1, getY() + TOP, z + high().getZ() + 1);
        }

        @Override public boolean canBeCollidedWith() { return isAlive(); }
        @Override public boolean isPickable() { return false; }
        @Override public boolean isPushable() { return false; }
        @Override public PushReaction getPistonPushReaction() { return PushReaction.IGNORE; }
        @Override protected MovementEmission getMovementEmission() { return MovementEmission.NONE; }

        /** Everything that stands on it. */
        List<Entity> riders() {
            AABB box = getBoundingBox();
            return level().getEntities(this, new AABB(box.minX, box.maxY - 0.3, box.minZ, box.maxX, box.maxY + 0.3, box.maxZ),
                    e -> !(e instanceof Platform) && !e.isSpectator() && !e.noPhysics && !e.isPassenger() && e.getY() > box.maxY - 0.3 && !(e instanceof Player p && p.getAbilities().flying));
        }

        @Override
        public void tick() {
            xo = xOld = getX();
            yo = yOld = getY();
            zo = zOld = getZ();
            age++;
            if (level() instanceof ServerLevel server) tickServer(server);
            else if (entityData.get(SPEED) != 0) move(entityData.get(SPEED));
        }

        private void tickServer(ServerLevel server) {
            for (Entity rider : riders()) if (rider instanceof ServerPlayer player) player.connection.aboveGroundTickCount = 0;
            if (leaving > 0) {
                if (--leaving == 0) discard();
                return;
            }
            if (!server.isLoaded(drive) || !(server.getBlockEntity(drive) instanceof Drive machine)) {
                // Its rope is gone, so it stays at the nearest place where blocks can stand.
                if (server.isLoaded(drive)) land(server, null, (int) Math.round(getY()));
                return;
            }
            machine.adopt(this);
            if (age < HANDOVER) return;
            if (age == HANDOVER) blocks(server, Content.ELEVATOR_PLATFORM.get().defaultBlockState(), Blocks.AIR.defaultBlockState(), (int) Math.round(getY()));
            Integer target = machine.target();
            if (target == null) target = (int) Math.round(getY());
            double way = target - getY(), step = Math.copySign(Math.min(Math.abs(way), machine.speed()), way);
            if (step != 0 && blocked(server, step)) {
                machine.trouble("something is in the way");
                step = 0;
            } else if (step != 0) machine.trouble("");
            entityData.set(SPEED, (float) step);
            if (step != 0) move(step);
            if (Math.abs(target - getY()) < 1e-4) land(server, machine, target);
        }

        private boolean blocked(ServerLevel server, double step) {
            AABB next = getBoundingBox().move(0, step, 0).deflate(0.01, 0, 0.01);
            for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(next.minX, next.minY, next.minZ), BlockPos.containing(next.maxX, next.maxY - 1e-6, next.maxZ)))
                for (AABB box : server.getBlockState(at).getCollisionShape(server, at).toAabbs()) if (box.move(at).intersects(next)) return true;
            // Going down it stops for whoever is underneath.
            return step < 0 && !server.getEntities(this, next, e -> e.isPickable() && !e.isSpectator() && e.getBoundingBox().maxY < next.maxY + 0.3 && e.getY() < next.minY).isEmpty();
        }

        /** Moves up or down together with everything on it. */
        private void move(double step) {
            List<Entity> riders = riders();
            setPos(getX(), getY() + step, getZ());
            for (Entity rider : riders) {
                // Each player's own client moves that player.
                boolean mine = level().isClientSide ? rider.isControlledByLocalInstance() : !(rider instanceof Player);
                if (!mine || rider.getDeltaMovement().y > 0.1) continue;
                rider.setPos(rider.getX(), getBoundingBox().maxY, rider.getZ());
                rider.setDeltaMovement(rider.getDeltaMovement().multiply(1, 0, 1));
                rider.setOnGround(true);
                rider.fallDistance = 0;
            }
        }

        private void land(ServerLevel server, @Nullable Drive machine, int y) {
            entityData.set(SPEED, 0f);
            setPos(getX(), y, getZ());
            blocks(server, Blocks.AIR.defaultBlockState(), Content.ELEVATOR_PLATFORM.get().defaultBlockState(), y);
            if (machine != null) machine.arrived(y);
            leaving = HANDOVER;
        }

        private void blocks(ServerLevel server, BlockState from, BlockState to, int y) {
            BlockPos at = blockPosition().atY(y);
            for (BlockPos pos : BlockPos.betweenClosed(at.offset(low()), at.offset(high()))) if (server.getBlockState(pos).is(from.getBlock())) server.setBlockAndUpdate(pos, to);
        }

        /** A client moves the platform itself, and only corrects large mistakes. */
        @Override
        public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) { if (entityData.get(SPEED) == 0 || Math.abs(y - getY()) > DRIFT) setPos(x, y, z); }

        @Override
        protected void addAdditionalSaveData(CompoundTag tag) {
            tag.putLong("drive", drive.asLong());
            tag.putLong("low", low().asLong());
            tag.putLong("high", high().asLong());
            tag.putInt("age", age);
            tag.putInt("leaving", leaving);
        }

        @Override
        protected void readAdditionalSaveData(CompoundTag tag) {
            drive = BlockPos.of(tag.getLong("drive"));
            entityData.set(LOW, BlockPos.of(tag.getLong("low")));
            entityData.set(HIGH, BlockPos.of(tag.getLong("high")));
            age = tag.getInt("age");
            leaving = tag.getInt("leaving");
        }
    }
}
