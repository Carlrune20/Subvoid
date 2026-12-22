package subvoid.mod.content;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import net.neoforged.neoforge.entity.PartEntity;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Frame;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;
import subvoid.api.Wire;
import subvoid.blueprint.Glued;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Glue;
import subvoid.mod.wiring.Wiring;

/**
 * Elevators and big doors. A rope pulley raises and lowers whatever is glued together below it. The load is made of blocks
 * while it stands still, and is one entity while it moves.
 */
public final class Pulleys {
    private static final int MAX_DEPTH = 64;

    private Pulleys() {}

    public static final class Pulley extends Machines.Turning {
        private static final int FORGET_TICKS = 60, LOOK_TICKS = 10;
        private static final double BLOCKS_PER_TURN = 1, LOAD_EMPTY = 2, LOAD_PER_BLOCK = 0.15, LOAD_PER_RIDER = 4, LOAD_RESTING = 0.5;
        private static final int NOTHING = Integer.MIN_VALUE;
        private static final String MODE = "mode", DOOR = "door";

        /** Heights where call panels say it can stop, with ticks until each is forgotten. */
        private final TreeMap<Integer, Integer> stops = new TreeMap<>();
        private @Nullable Integer target;
        /** Whether a door should be up, and the height it closes to. */
        private boolean open;
        private int closed = NOTHING;
        private @Nullable Moving moving;
        /** Heights of the lowest block of the load, of the block on the rope, and of the whole load, when last seen. */
        private int height = NOTHING, hook = NOTHING, size;
        private String trouble = "";

        Pulley(BlockPos pos, BlockState state) { super(pos, state); }

        /** As an elevator it goes to floors when called. As a door it goes up by its own height, and down again. */
        private boolean door() { return setting(MODE).equals(DOOR); }

        @Override public Set<String> settingNames() { return Set.of(NAME, MODE); }
        @Override protected String kind() { return door() ? "door" : "elevator"; }
        @Override public boolean usable() { return true; }

        @Override
        public void use(Player player) {
            configure(MODE, door() ? "" : DOOR);
            // Where it hangs now is where it closes.
            open = false;
            closed = NOTHING;
            player.displayClientMessage(Component.translatable(door() ? "subvoid.pulley.door" : "subvoid.pulley.elevator"), true);
        }

        /** For a door whether it is open. Otherwise the floor it stands at, counted from 1 at the bottom, or 0 while it moves. */
        @Override
        protected String state() {
            if (door()) return open ? "1" : "0";
            return String.valueOf(moving != null || !stops.containsKey(height) ? 0 : stops.headMap(height, true).size());
        }

        @Override
        public void receive(String port, Frame frame) {
            if (door()) {
                if (!frame.topic().equals(Frame.SET) || Machines.isOn(frame) == open) return;
                open = !open;
                changed();
                return;
            }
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

        /** Where the lowest block of the load should be, or null if it may stay. */
        private @Nullable Integer goal() {
            if (!door()) return target;
            return closed == NOTHING ? null : Integer.valueOf(open ? closed + size : closed);
        }

        @Override
        protected void run(Outbox outbox) {
            stops.entrySet().removeIf(e -> e.setValue(e.getValue() - 1) <= 1);
            if (moving != null && moving.isRemoved()) moving = null;
            if (moving != null) return;
            Integer goal = goal();
            if (level.getGameTime() % LOOK_TICKS != 0 && (goal == null || goal == height)) return;
            Glued load = look();
            if (door() && closed == NOTHING && height != NOTHING) closed = open ? height - size : height;
            goal = goal();
            if (goal == null || height == NOTHING) return;
            if (height == goal) {
                target = null;
                return;
            }
            if (turning().rpm() == 0 || !trouble.isEmpty()) return;
            moving = new Moving(Content.MOVING.get(), level);
            moving.begin(this, Assembly.look(level, load, worldPosition.atY(height)), hook - height);
            level.addFreshEntity(moving);
        }

        /** Finds the load below, and what keeps it from moving. */
        private Glued look() {
            BlockPos.MutableBlockPos at = worldPosition.mutable().move(0, -1, 0);
            int lowest = Math.max(level.getMinBuildHeight(), worldPosition.getY() - MAX_DEPTH);
            while (at.getY() > lowest && level.getBlockState(at).isAir()) at.move(0, -1, 0);
            Glued load = Glue.glued(level, at);
            List<BlockPos> blocks = load.blocks().stream().map(Convert::pos).toList();
            if (blocks.isEmpty()) trouble = "nothing glued below";
            else if (blocks.size() > Glued.MAX_BLOCKS) trouble = "more than " + Glued.MAX_BLOCKS + " blocks";
            else if (blocks.contains(worldPosition)) trouble = "glued to its own load";
            else if (blocks.stream().anyMatch(b -> level.getBlockState(b).getDestroySpeed(level, b) < 0)) trouble = "glued to something that cannot move";
            else if (Wiring.tied((ServerLevel) level, blocks)) trouble = "held back by a wire";
            else trouble = "";
            int low = blocks.stream().mapToInt(BlockPos::getY).min().orElse(NOTHING), rope = blocks.isEmpty() ? NOTHING : at.getY();
            size = blocks.stream().mapToInt(BlockPos::getY).max().orElse(-1) - (blocks.isEmpty() ? 0 : low) + 1;
            if (low == height && rope == hook) return load;
            height = low;
            hook = rope;
            sync();
            return load;
        }

        /** Blocks per tick. */
        private double speed() { return Math.abs(turning().rpm()) * BLOCKS_PER_TURN / 1200; }

        /** The load stands somewhere and is made of blocks again. */
        private void arrived() {
            if (target != null && target == Mth.floor(moving.getY() + 0.5)) target = null;
            moving = null;
            look();
            changed();
        }

        @Override
        public RotationSpec rotation(String port) {
            if (moving == null) return new RotationSpec(0, 0, LOAD_RESTING);
            return new RotationSpec(0, 0, LOAD_EMPTY + LOAD_PER_BLOCK * moving.assembly.pieces().size() + LOAD_PER_RIDER * moving.riders().keySet().stream().filter(LivingEntity.class::isInstance).count());
        }

        @Override public void rotated(String port, RotationResult result) { turning(result); }

        /** Height where the rope ends, or null if nothing hangs on it. */
        public @Nullable Double ropeEnd(float partialTick) {
            return level.getEntitiesOfClass(Moving.class, new AABB(worldPosition).expandTowards(0, -MAX_DEPTH, 0), m -> m.pulley.equals(worldPosition)).stream()
                    .map(m -> Mth.lerp(partialTick, m.yOld, m.getY()) + m.hook + 1).min(Comparator.naturalOrder()).orElse(hook == NOTHING ? null : Double.valueOf(hook + 1));
        }

        @Override
        public String reading() {
            String place = moving != null ? "moving" : height == NOTHING ? "no load" : door() && closed != NOTHING && height == closed ? "closed"
                    : door() && height == closed + size ? "open" : "at height " + height;
            return place + ", " + (door() ? "" : stops.size() + " floors, ") + (trouble.isEmpty() ? "" : trouble + ", ") + super.reading();
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (target != null) tag.putInt("target", target);
            tag.putBoolean("open", open);
            if (closed != NOTHING) tag.putInt("closed", closed);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            target = tag.contains("target") ? tag.getInt("target") : null;
            open = tag.getBoolean("open");
            closed = tag.contains("closed") ? tag.getInt("closed") : NOTHING;
        }

        @Override
        protected void writeClient(CompoundTag tag) {
            super.writeClient(tag);
            tag.putInt("hook", hook);
        }

        @Override
        protected void readClient(CompoundTag tag) {
            super.readClient(tag);
            hook = tag.getInt("hook");
        }
    }

    /** Glued blocks on the move. Its y is that of their lowest layer. */
    public static final class Moving extends Entity implements IEntityWithComplexSpawn {
        private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(Moving.class, EntityDataSerializers.FLOAT);
        /** How long blocks and entity overlap, so that nobody falls through while one replaces the other. */
        private static final int HANDOVER = 4;
        /** How far a client lets its own reckoning drift from the server's. */
        private static final double DRIFT = 0.5;
        /** How far above or below a surface someone still counts as standing on it. */
        private static final double REACH = 0.3;
        /** Lets a client's world know the parts, which arrive after the entity. Set by client code only. */
        public static Consumer<Moving> partsListener = moving -> {};

        private BlockPos pulley = BlockPos.ZERO;
        private Assembly assembly = Assembly.NONE;
        private Solid[] parts = {};
        /** All parts together, relative to this entity. */
        private AABB bounds = new AABB(-0.5, 0, -0.5, 0.5, 1, 0.5);
        /** Layers between the lowest block and the one on the rope. */
        private int hook;
        private int age, leaving;

        public Moving(EntityType<?> type, Level level) {
            super(type, level);
            noPhysics = true;
        }

        private void begin(Pulley machine, Assembly assembly, int hook) {
            pulley = machine.getBlockPos();
            this.hook = hook;
            build(assembly);
            setPos(pulley.getX() + 0.5, machine.height, pulley.getZ() + 0.5);
        }

        private void build(Assembly made) {
            assembly = made;
            List<AABB> boxes = made.boxes();
            bounds = boxes.stream().reduce(AABB::minmax).orElse(bounds.move(0.5, 0, 0.5)).move(-0.5, 0, -0.5);
            parts = boxes.stream().map(box -> new Solid(this, box.move(-0.5, 0, -0.5))).toArray(Solid[]::new);
            setPos(position());
        }

        @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { builder.define(SPEED, 0f); }

        @Override
        public void setPos(double x, double y, double z) {
            super.setPos(x, y, z);
            // The constructor of the parent class calls this before there are parts.
            if (parts != null) for (Solid part : parts) part.setPos(x, y, z);
        }

        @Override protected AABB makeBoundingBox() { return bounds == null ? super.makeBoundingBox() : bounds.move(position()); }
        @Override public boolean isMultipartEntity() { return true; }
        @Override public PartEntity<?>[] getParts() { return parts; }
        @Override public boolean isPickable() { return false; }
        @Override public boolean isPushable() { return false; }
        @Override public PushReaction getPistonPushReaction() { return PushReaction.IGNORE; }
        @Override protected MovementEmission getMovementEmission() { return MovementEmission.NONE; }

        // What it looks like, for the client

        /** Shows each block, with its position relative to the corner of the block that this entity stands in. */
        public void eachBlock(BiConsumer<BlockPos, BlockState> action) { assembly.pieces().forEach(p -> action.accept(p.at(), p.state())); }

        public List<Wire> wires() { return assembly.wires(); }

        /** Whether the blocks themselves are there to be seen. */
        public boolean standing() {
            return assembly.pieces().stream().limit(1).anyMatch(p -> level().getBlockState(blockPosition().offset(p.at())).is(p.state().getBlock()));
        }

        /** Everyone who stands on it, with the height of the surface under them. */
        private Map<Entity, Double> riders() {
            Map<Entity, Double> riders = new HashMap<>();
            for (Solid part : parts) {
                AABB box = part.getBoundingBox();
                double top = box.maxY;
                for (Entity rider : level().getEntities(this, new AABB(box.minX, top - REACH, box.minZ, box.maxX, top + REACH, box.maxZ),
                        e -> !(e instanceof PartEntity) && !(e instanceof Moving) && !e.isSpectator() && !e.noPhysics && !e.isPassenger() && Math.abs(e.getY() - top) < REACH
                                && !(e instanceof Player p && p.getAbilities().flying))) riders.merge(rider, top, Math::max);
            }
            return riders;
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
            for (Entity rider : riders().keySet()) if (rider instanceof ServerPlayer player) player.connection.aboveGroundTickCount = 0;
            if (leaving > 0) {
                if (--leaving == 0) discard();
                return;
            }
            if (!server.isLoaded(pulley)) return;
            Pulley machine = server.getBlockEntity(pulley) instanceof Pulley found ? found : null;
            if (machine != null && machine.moving == null) machine.moving = this;
            if (age < HANDOVER) return;
            if (age == HANDOVER) {
                BlockPos origin = pulley.atY(Mth.floor(getY() + 0.5));
                if (!assembly.stands(server, origin)) {
                    // Someone broke a block at the last moment, so it has to be looked at again.
                    discard();
                    return;
                }
                assembly = assembly.lift(server, origin);
            }
            Integer goal = machine == null ? null : machine.goal();
            // Without its rope or a goal it settles at the nearest place where blocks can stand.
            double to = goal == null ? Math.floor(getY() + 0.5) : goal, way = to - getY();
            double step = Math.copySign(Math.min(Math.abs(way), machine == null ? Math.abs(way) : machine.speed()), way);
            boolean blocked = step != 0 && blocked(server, step);
            if (machine != null) machine.trouble = blocked ? "something is in the way" : "";
            if (blocked) step = 0;
            entityData.set(SPEED, (float) step);
            if (step != 0) move(step);
            if (Math.abs(to - getY()) < 1e-4 || machine == null) land(server, machine);
        }

        private boolean blocked(ServerLevel server, double step) {
            double y = getY() + step;
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int layer = Mth.floor(y + 1e-6); layer <= Mth.ceil(y - 1e-6); layer++)
                for (Assembly.Piece piece : assembly.pieces()) {
                    at.set(pulley.getX() + piece.at().getX(), layer + piece.at().getY(), pulley.getZ() + piece.at().getZ());
                    if (!server.getBlockState(at).canBeReplaced()) return true;
                }
            // Going up it stops before it crushes a rider, and going down for whoever is underneath.
            if (step > 0) return riders().keySet().stream().anyMatch(r -> server.noBlockCollision(r, r.getBoundingBox()) && !server.noBlockCollision(r, r.getBoundingBox().move(0, step, 0)));
            double bottom = getBoundingBox().minY;
            for (Solid part : parts)
                if (!server.getEntities(this, part.getBoundingBox().move(0, step, 0).deflate(0.01, 0, 0.01), e -> e.isPickable() && !e.isSpectator() && e.getY() < bottom).isEmpty()) return true;
            return false;
        }

        /** Moves up or down together with everyone on it. */
        private void move(double step) {
            Map<Entity, Double> riders = riders();
            setPos(getX(), getY() + step, getZ());
            riders.forEach((rider, top) -> {
                // Each player's own client moves that player.
                boolean mine = level().isClientSide ? rider.isControlledByLocalInstance() : !(rider instanceof Player);
                if (!mine || rider.getDeltaMovement().y > 0.1) return;
                rider.setPos(rider.getX(), top + step, rider.getZ());
                rider.setDeltaMovement(rider.getDeltaMovement().multiply(1, 0, 1));
                rider.setOnGround(true);
                rider.fallDistance = 0;
            });
        }

        private void land(ServerLevel server, @Nullable Pulley machine) {
            entityData.set(SPEED, 0f);
            int y = Mth.floor(getY() + 0.5);
            setPos(getX(), y, getZ());
            assembly.place(server, pulley.atY(y));
            if (machine != null) machine.arrived();
            leaving = HANDOVER;
        }

        /** Its blocks must not vanish with it. */
        @Override
        public void kill() {
            if (level() instanceof ServerLevel server && age >= HANDOVER && leaving == 0) land(server, server.getBlockEntity(pulley) instanceof Pulley machine && machine.moving == this ? machine : null);
            super.kill();
        }

        /** A client moves it by itself, and only corrects large mistakes. */
        @Override
        public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) { if (entityData.get(SPEED) == 0 || Math.abs(y - getY()) > DRIFT) setPos(x, y, z); }

        @Override
        public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
            buffer.writeBlockPos(pulley);
            buffer.writeVarInt(hook);
            assembly.write(buffer);
        }

        @Override
        public void readSpawnData(RegistryFriendlyByteBuf buffer) {
            pulley = buffer.readBlockPos();
            hook = buffer.readVarInt();
            build(Assembly.read(buffer));
            partsListener.accept(this);
        }

        @Override
        protected void addAdditionalSaveData(CompoundTag tag) {
            tag.putLong("pulley", pulley.asLong());
            tag.putInt("hook", hook);
            tag.put("assembly", assembly.save());
            tag.putInt("age", age);
            tag.putInt("leaving", leaving);
        }

        @Override
        protected void readAdditionalSaveData(CompoundTag tag) {
            pulley = BlockPos.of(tag.getLong("pulley"));
            hook = tag.getInt("hook");
            build(Assembly.load(level(), tag.getCompound("assembly")));
            age = tag.getInt("age");
            leaving = tag.getInt("leaving");
        }
    }

    /** One solid box of what moves. An entity has only one box of its own, and people must be able to walk into an elevator. */
    private static final class Solid extends PartEntity<Moving> {
        private final AABB box;

        Solid(Moving parent, AABB box) {
            super(parent);
            this.box = box;
            noPhysics = true;
            blocksBuilding = true;
        }

        @Override protected AABB makeBoundingBox() { return box == null ? super.makeBoundingBox() : box.move(position()); }
        @Override public boolean canBeCollidedWith() { return getParent().isAlive(); }
        @Override public boolean isPickable() { return false; }
        @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
        @Override protected void readAdditionalSaveData(CompoundTag tag) {}
        @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    }
}
