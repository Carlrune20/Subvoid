package subvoid.mod.content;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Wire;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Wiring;

/**
 * Welded blocks on the move along one axis. While they stand still they are ordinary blocks. Their position is that of the
 * assembly's origin, which is as far along the axis as the {@link Mover} says and otherwise in line with it.
 */
public final class Moving extends Entity implements IEntityWithComplexSpawn {
    private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(Moving.class, EntityDataSerializers.FLOAT);
    /** Where it is going, along its axis. */
    private static final EntityDataAccessor<Float> END = SynchedEntityData.defineId(Moving.class, EntityDataSerializers.FLOAT);
    /** How long blocks and entity overlap, so that nobody falls through while one replaces the other. */
    private static final int HANDOVER = 4;
    /** How far a client lets its own reckoning drift from the server's. */
    private static final double DRIFT = 0.5;
    /** How many ticks a player's computer may take to catch up. */
    private static final int LAG = 100;
    private static final Map<ServerPlayer, Ride> RIDES = new WeakHashMap<>();

    /** A player on an elevator, and the space it has passed through. */
    private record Ride(Moving on, AABB around, long until) {}

    /** How far above or below a surface someone still counts as standing on it. */
    private static final double REACH = 0.3;
    /** Lets a client's world know the parts, which arrive after the entity. Set by client code only. */
    public static Consumer<Moving> partsListener = moving -> {};

    private BlockPos mover = BlockPos.ZERO;
    private Direction.Axis axis = Direction.Axis.Y;
    private Assembly assembly = Assembly.NONE;
    private Solid[] parts = {};
    /** All parts together, relative to this entity. */
    private AABB bounds = new AABB(-0.5, 0, -0.5, 0.5, 1, 0.5);
    /** Layers between the lowest block and the one on the rope. */
    private int hook;
    private @Nullable AABB swept;
    /** Where the server says it is, on a client. */
    private @Nullable Vec3 told;
    private int age, leaving;

    public Moving(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /**
     * Starts to move blocks that stand in the world.
     *
     * @param at how far along the axis they are now
     * @param hook layers between the origin and the block on the rope, if there is one
     */
    static Moving start(Mover machine, Direction.Axis axis, Welded load, int at, int hook) {
        Level level = machine.getLevel();
        Moving moving = new Moving(Content.MOVING.get(), level);
        moving.mover = machine.getBlockPos();
        moving.axis = axis;
        moving.hook = hook;
        moving.build(Assembly.look(level, load, moving.origin(at)));
        moving.setPos(moving.origin(at).getBottomCenter());
        level.addFreshEntity(moving);
        return moving;
    }

    /** What keeps blocks from moving, or nothing. */
    static String fault(ServerLevel level, Welded load, BlockPos mover) {
        List<BlockPos> blocks = load.blocks().stream().map(Convert::pos).toList();
        if (blocks.isEmpty()) return "nothing below to move";
        if (blocks.size() > Welded.MAX_BLOCKS) return "more than " + Welded.MAX_BLOCKS + " blocks";
        if (blocks.contains(mover)) return "welded to its own load";
        if (blocks.stream().anyMatch(b -> level.getBlockState(b).getDestroySpeed(level, b) < 0)) return "welded to something that cannot move";
        return Wiring.tied(level, blocks) ? "held back by a wire" : "";
    }

    BlockPos mover() { return mover; }

    int hook() { return hook; }

    int size() { return assembly.pieces().size(); }

    private static BlockPos with(BlockPos pos, Direction.Axis axis, int at) { return pos.relative(axis, at - pos.get(axis)); }

    private BlockPos origin(int at) { return with(mover, axis, at); }

    /** How far along its axis it is. */
    private double along() { return axis == Direction.Axis.Y ? getY() : position().get(axis) - 0.5; }

    private int nearest() { return Mth.floor(along() + 0.5); }

    /** The block its origin is in, or nearest to. */
    public BlockPos origin() { return origin(nearest()); }

    private Vec3 position(double at) {
        Vec3 home = mover.getBottomCenter();
        return home.with(axis, axis == Direction.Axis.Y ? at : at + 0.5);
    }

    private void build(Assembly made) {
        assembly = made;
        List<AABB> boxes = made.boxes();
        bounds = boxes.stream().reduce(AABB::minmax).orElse(bounds.move(0.5, 0, 0.5)).move(-0.5, 0, -0.5);
        parts = boxes.stream().map(box -> new Solid(this, box.move(-0.5, 0, -0.5))).toArray(Solid[]::new);
        setPos(position());
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { builder.define(SPEED, 0f).define(END, 0f); }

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
        return assembly.pieces().stream().limit(1).anyMatch(p -> level().getBlockState(origin().offset(p.at())).is(p.state().getBlock()));
    }

    /** Everyone who stands on it, with the height of the surface under them. */
    Map<Entity, Double> riders() {
        Map<Entity, Double> riders = new HashMap<>();
        for (Solid part : parts) {
            AABB box = part.getBoundingBox();
            double top = box.maxY;
            for (Entity rider : level().getEntities(this, new AABB(box.minX, top - REACH, box.minZ, box.maxX, top + REACH, box.maxZ),
                    e -> !(e instanceof PartEntity) && !(e instanceof Moving) && !e.isSpectator() && (!e.noPhysics || e instanceof Player) && !e.isPassenger() && Math.abs(e.getY() - top) < REACH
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
        else {
            // A client runs ahead when the server is slow, but it must not show the blocks beyond their end.
            double speed = entityData.get(SPEED), left = entityData.get(END) - along();
            if (speed * left > 0) move(Math.copySign(Math.min(Math.abs(speed), Math.abs(left)), speed));
        }
    }

    private void tickServer(ServerLevel server) {
        if (axis == Direction.Axis.Y) carry(server);
        if (leaving > 0) {
            if (--leaving == 0) discard();
            return;
        }
        if (!server.isLoaded(mover)) return;
        Mover machine = server.getBlockEntity(mover) instanceof Mover found ? found : null;
        if (machine != null) machine.adopt(this);
        if (age < HANDOVER) return;
        if (age == HANDOVER) {
            BlockPos origin = origin();
            if (!assembly.stands(server, origin)) {
                // Someone broke a block at the last moment, so it has to be looked at again.
                discard();
                return;
            }
            assembly = assembly.lift(server, origin);
        }
        Integer goal = machine == null ? null : machine.goal();
        // Without its rope or a goal it settles at the nearest place where blocks can stand.
        double to = goal == null ? nearest() : goal, way = to - along();
        double step = Math.copySign(Math.min(Math.abs(way), machine == null ? Math.abs(way) : machine.speed()), way);
        boolean blocked = step != 0 && blocked(server, step);
        if (machine != null) machine.trouble(blocked ? "something is in the way" : "");
        if (blocked) step = 0;
        entityData.set(END, (float) to);
        entityData.set(SPEED, (float) step);
        if (step != 0) move(step);
        if (Math.abs(to - along()) < 1e-4 || machine == null) land(server, machine);
    }

    /** Remembers which players are on board, even if their computers lag behind. */
    private void carry(ServerLevel server) {
        swept = swept == null ? getBoundingBox() : swept.minmax(getBoundingBox());
        AABB around = swept.inflate(1);
        Set<Entity> riders = riders().keySet();
        for (ServerPlayer player : server.players()) {
            Ride ride = RIDES.get(player);
            if (!riders.contains(player) && (ride == null || ride.on != this || !around.intersects(player.getBoundingBox()))) continue;
            RIDES.put(player, new Ride(this, around, server.getGameTime() + LAG));
            player.connection.aboveGroundTickCount = 0;
        }
    }

    /**
     * A player's own computer moves them with the elevator. After it hangs for a moment, the elevator here is ahead of them, and
     * the server would refuse to let them pass through its floor to catch up. So it does not check riders for collisions.
     */
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Ride ride = RIDES.get(player);
        if (ride == null) return;
        if (ride.on.level() == player.level() && player.level().getGameTime() < ride.until && ride.around.intersects(player.getBoundingBox())) player.noPhysics = true;
        else RIDES.remove(player);
    }

    private boolean blocked(ServerLevel server, double step) {
        double next = along() + step;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int layer = Mth.floor(next + 1e-6); layer <= Mth.ceil(next - 1e-6); layer++) {
            BlockPos origin = origin(layer);
            for (Assembly.Piece piece : assembly.pieces()) {
                at.setWithOffset(origin, piece.at());
                if (!server.getBlockState(at).canBeReplaced()) return true;
            }
        }
        if (axis != Direction.Axis.Y) return pushes(server, step);
        // Going up it stops before it crushes a rider, and going down for whoever is underneath.
        if (step > 0) return riders().keySet().stream().anyMatch(r -> server.noBlockCollision(r, r.getBoundingBox()) && !server.noBlockCollision(r, r.getBoundingBox().move(0, step, 0)));
        double bottom = getBoundingBox().minY;
        for (Solid part : parts)
            if (!server.getEntities(this, part.getBoundingBox().move(0, step, 0).deflate(0.01, 0, 0.01), e -> e.isPickable() && !e.isSpectator() && e.getY() < bottom).isEmpty()) return true;
        return false;
    }

    /** Whether it would run into someone sideways. Someone it already touches does not count, or it could never let go. */
    private boolean pushes(ServerLevel server, double step) {
        for (Solid part : parts) {
            AABB now = part.getBoundingBox().deflate(0.01), next = now.move(Vec3.ZERO.with(axis, step));
            if (!server.getEntities(this, next, e -> e.isPickable() && !e.isSpectator() && !e.getBoundingBox().intersects(now)).isEmpty()) return true;
        }
        return false;
    }

    /** Moves by one step. Whoever stands on it goes up and down with it. */
    private void move(double step) {
        Map<Entity, Double> riders = axis == Direction.Axis.Y ? riders() : Map.of();
        setPos(position(along() + step));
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

    private void land(ServerLevel server, @Nullable Mover machine) {
        entityData.set(SPEED, 0f);
        int at = nearest();
        setPos(position(at));
        assembly.place(server, origin(at));
        if (machine != null) machine.arrived(at);
        leaving = HANDOVER;
    }

    /** Its blocks must not vanish with it. */
    @Override
    public void kill() {
        if (level() instanceof ServerLevel server && age >= HANDOVER && leaving == 0) land(server, server.getBlockEntity(mover) instanceof Mover machine ? machine : null);
        super.kill();
    }

    /** A client moves it by itself, and only corrects large mistakes. Riders come along, or a slow computer would drop them. */
    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        told = new Vec3(x, y, z);
        if (entityData.get(SPEED) == 0 || position().distanceToSqr(told) > DRIFT * DRIFT) correct();
    }

    /** The news that it stopped comes after the place where it stopped, so the last small mistake is corrected here. */
    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key.equals(SPEED) && entityData.get(SPEED) == 0 && told != null) correct();
    }

    private void correct() {
        if (axis == Direction.Axis.Y) move(told.y - getY());
        else setPos(told);
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
        buffer.writeBlockPos(mover);
        buffer.writeEnum(axis);
        buffer.writeVarInt(hook);
        assembly.write(buffer);
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        mover = buffer.readBlockPos();
        axis = buffer.readEnum(Direction.Axis.class);
        hook = buffer.readVarInt();
        build(Assembly.read(buffer));
        partsListener.accept(this);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putLong("mover", mover.asLong());
        tag.putString("axis", axis.getName());
        tag.putInt("hook", hook);
        tag.put("assembly", assembly.save());
        tag.putInt("age", age);
        tag.putInt("leaving", leaving);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        mover = BlockPos.of(tag.getLong("mover"));
        axis = Objects.requireNonNullElse(Direction.Axis.byName(tag.getString("axis")), Direction.Axis.Y);
        hook = tag.getInt("hook");
        build(Assembly.load(level(), tag.getCompound("assembly")));
        age = tag.getInt("age");
        leaving = tag.getInt("leaving");
    }

    /** A machine that moves blocks. All its answers are about positions along the axis. */
    interface Mover {
        BlockPos getBlockPos();

        @Nullable Level getLevel();

        /** Where the blocks should go, or null to let them settle where they are. */
        @Nullable Integer goal();

        /** Blocks per tick. */
        double speed();

        /** Takes over blocks that were already on the move, such as after a restart. */
        void adopt(Moving moving);

        /** What holds them up, or nothing. */
        void trouble(String what);

        /** They stand somewhere, and are ordinary blocks again. */
        void arrived(int at);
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
