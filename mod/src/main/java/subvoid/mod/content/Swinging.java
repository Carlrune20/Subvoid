package subvoid.mod.content;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import net.neoforged.neoforge.entity.PartEntity;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Wire;
import subvoid.blueprint.Welded;

/**
 * Welded blocks that a {@link Bearing} turns. At a quarter turn they are ordinary blocks, unless one of them cannot stand that way.
 * At any other angle they stay like this, solid but without a function.
 *
 * <p>It stands in the block of its bearing. Angles are in degrees, clockwise for someone who looks at the bearing's front.
 */
public final class Swinging extends Entity implements IEntityWithComplexSpawn {
    /** An angle to go to for something that never stops. */
    static final double FOREVER = 1e6;
    private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(Swinging.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> END = SynchedEntityData.defineId(Swinging.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> ANGLE = SynchedEntityData.defineId(Swinging.class, EntityDataSerializers.FLOAT);
    /** How long blocks and entity overlap, so that nobody falls through while one replaces the other. */
    private static final int HANDOVER = 4;
    /** How often clients hear the exact angle, in ticks, and how many steps they may be off before they correct it. */
    private static final int REPORT_TICKS = 10, DRIFT = 4;
    /** Its far end moves at most this far in a tick, in blocks. Otherwise it could jump over someone. */
    private static final double MAX_STEP = 0.25;
    /** The longest edge of a solid box while it turns, and the same for something large. */
    private static final double FINE = 0.5, COARSE = 1;
    private static final int MANY = 600;
    /** Half the size of what must not touch other blocks around the middle of each box. The corners of a door in its frame just clip. */
    private static final double CORE = 0.1;
    private static final double CLOSE = 1e-3;
    /** How far it may reach into someone. */
    private static final double TOUCH = 0.01;
    private static final Vec3 CENTER = new Vec3(0, 0.5, 0);
    /** Lets a client's world know the parts, which arrive after the entity. Set by client code only. */
    public static Consumer<Swinging> partsListener = swinging -> {};

    /** A small solid box, from the middle of the bearing, as it was at the angle where the blocks were taken. */
    private record Bit(Vec3 middle, Vec3 half) {}

    private Direction axis = Direction.UP;
    private Assembly assembly = Assembly.NONE;
    /** The angle that the blocks had when they were taken. */
    private double base;
    private double angle, before;
    private List<Bit> bits = List.of();
    private Solid[] parts = {};
    /** From the axis to the farthest corner, and all places it can reach. */
    private double radius = 1;
    private AABB bounds = new AABB(-0.5, 0, -0.5, 0.5, 1, 0.5);
    private int age, leaving;

    public Swinging(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** Starts to turn blocks that stand in the world. */
    static Swinging start(Bearing bearing, Welded load, double angle) {
        Level level = bearing.getLevel();
        Swinging swinging = new Swinging(Content.SWINGING.get(), level);
        swinging.setPos(bearing.getBlockPos().getBottomCenter());
        swinging.build(Assembly.look(level, load, bearing.getBlockPos()), bearing.front(), angle, angle);
        level.addFreshEntity(swinging);
        return swinging;
    }

    private void build(Assembly made, Direction front, double from, double now) {
        assembly = made;
        axis = front;
        base = from;
        angle = before = now;
        List<AABB> boxes = made.boxes().stream().map(box -> box.move(-0.5, -0.5, -0.5)).toList();
        bits = cut(boxes, FINE);
        if (bits.size() > MANY) bits = cut(boxes, COARSE);
        radius = boxes.stream().flatMap(box -> Stream.of(box.getMinPosition(), box.getMaxPosition())).mapToDouble(p -> across(p).length()).max().orElse(1);
        AABB all = boxes.stream().reduce(AABB::minmax).orElse(new AABB(-0.5, -0.5, -0.5, 0.5, 0.5, 0.5));
        double reach = radius * Math.sqrt(2);
        Vec3 wide = new Vec3(reach, reach, reach).with(axis.getAxis(), 0);
        bounds = new AABB(wide.reverse().with(axis.getAxis(), all.min(axis.getAxis())), wide.with(axis.getAxis(), all.max(axis.getAxis()))).move(CENTER);
        parts = bits.stream().map(bit -> new Solid(this, box(bit, angle))).toArray(Solid[]::new);
        setPos(position());
        if (!level().isClientSide) entityData.set(ANGLE, (float) angle);
    }

    /** The part of a way that is at right angles to the axis. */
    private Vec3 across(Vec3 way) { return way.with(axis.getAxis(), 0); }

    /** Cuts boxes into pieces that are small in every direction that turns. */
    private List<Bit> cut(List<AABB> boxes, double size) {
        List<Bit> cut = new ArrayList<>();
        for (AABB box : boxes) {
            Vec3 whole = new Vec3(box.getXsize(), box.getYsize(), box.getZsize());
            int[] count = IntStream.range(0, 3).map(i -> i == axis.getAxis().ordinal() ? 1 : Mth.ceil(whole.get(Direction.Axis.VALUES[i]) / size - 1e-6)).toArray();
            Vec3 piece = new Vec3(whole.x / count[0], whole.y / count[1], whole.z / count[2]);
            for (int x = 0; x < count[0]; x++)
                for (int y = 0; y < count[1]; y++)
                    for (int z = 0; z < count[2]; z++) cut.add(new Bit(box.getMinPosition().add(piece.multiply(x + 0.5, y + 0.5, z + 0.5)), piece.scale(0.5)));
        }
        return cut;
    }

    /** Where a box is at an angle, relative to this entity. It is exact at quarter turns. Between them the boxes form a flight of small steps. */
    private AABB box(Bit bit, double at) {
        Vec3 middle = Turn.point(bit.middle, axis, at - base).add(CENTER), half = bit.half;
        double cos = Math.pow(Math.cos(Math.toRadians(at - base)), 2), sin = 1 - cos;
        Vec3 square = half.multiply(half);
        Vec3 now = switch (axis.getAxis()) {
            case X -> new Vec3(half.x, Math.sqrt(square.y * cos + square.z * sin), Math.sqrt(square.z * cos + square.y * sin));
            case Y -> new Vec3(Math.sqrt(square.x * cos + square.z * sin), half.y, Math.sqrt(square.z * cos + square.x * sin));
            case Z -> new Vec3(Math.sqrt(square.x * cos + square.y * sin), Math.sqrt(square.y * cos + square.x * sin), half.z);
        };
        return new AABB(middle.subtract(now), middle.add(now));
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { builder.define(SPEED, 0f).define(END, 0f).define(ANGLE, 0f); }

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

    /** The block of its bearing. */
    public BlockPos bearing() { return blockPosition(); }

    int size() { return assembly.pieces().size(); }

    double angle() { return angle; }

    /** Whether it is not just held at an angle. */
    boolean turning() { return entityData.get(SPEED) != 0; }

    // What it looks like, for the client

    public Direction axis() { return axis; }

    /** The angle to draw it at. */
    public double angle(float partialTick) { return Mth.lerp(partialTick, before, angle); }

    /** How far to turn the blocks from how {@link #eachBlock} shows them. */
    public double turned(float partialTick) { return angle(partialTick) - base; }

    /** Shows each block, with its position relative to the bearing, before it is turned. */
    public void eachBlock(BiConsumer<BlockPos, BlockState> action) { assembly.pieces().forEach(p -> action.accept(p.at(), p.state())); }

    public List<Wire> wires() { return assembly.wires(); }

    /** The block that something is nearest to now. */
    public BlockPos place(BlockPos at) {
        return BlockPos.containing(Turn.point(Vec3.atLowerCornerOf(at), axis, angle - base).add(position()).add(CENTER));
    }

    /** Whether the blocks themselves are there to be seen. */
    public boolean standing() {
        return Math.abs(Mth.wrapDegrees(angle - Math.round(angle / 90) * 90)) < CLOSE && assembly.pieces().stream().limit(1).anyMatch(p -> level().getBlockState(place(p.at())).is(p.state().getBlock()));
    }

    @Override
    public void tick() {
        before = angle;
        age++;
        if (level() instanceof ServerLevel server) tickServer(server);
        else {
            double speed = entityData.get(SPEED), left = entityData.get(END) - angle;
            if (speed * left > 0) turn(Math.copySign(Math.min(Math.abs(speed), Math.abs(left)), speed));
        }
    }

    private void tickServer(ServerLevel server) {
        if (leaving > 0) {
            if (--leaving == 0) discard();
            return;
        }
        if (!server.isLoaded(bearing())) return;
        Bearing bearing = server.getBlockEntity(bearing()) instanceof Bearing found && found.front() == axis ? found : null;
        if (bearing != null) bearing.adopt(this);
        if (age < HANDOVER) return;
        if (age == HANDOVER) {
            if (!assembly.stands(server, bearing())) {
                // Someone broke a block at the last moment, so it has to be looked at again.
                discard();
                return;
            }
            assembly = assembly.lift(server, bearing());
        }
        if (bearing == null) {
            settle(server);
            return;
        }
        double to = bearing.goal(), left = to - angle;
        boolean there = Math.abs(left) < CLOSE;
        double step = there ? 0 : Math.copySign(Math.min(Math.abs(left), Math.min(bearing.speed(), Math.toDegrees(MAX_STEP / radius))), left);
        Assembly stood = step != 0 && Math.abs(left - step) < CLOSE ? standing(to) : null;
        boolean blocked = step != 0 && (blocked(server, step) || stood != null && !room(server, stood));
        bearing.trouble(blocked ? "something is in the way" : "");
        if (blocked) step = 0;
        if (step != 0) turn(step);
        boolean arrived = !blocked && Math.abs(to - angle) < CLOSE;
        if (arrived) angle = to;
        float speed = arrived ? 0 : (float) step;
        if (speed != entityData.get(SPEED) || age % REPORT_TICKS == 0) entityData.set(ANGLE, (float) angle);
        entityData.set(END, (float) to);
        entityData.set(SPEED, speed);
        if (stood != null && arrived) land(server, stood);
        if (arrived) bearing.arrived(stood != null);
    }

    /** The blocks as they would stand at an angle, or null if they cannot. */
    private @Nullable Assembly standing(double at) {
        double quarters = (at - base) / 90;
        return Math.abs(quarters - Math.rint(quarters)) * 90 < CLOSE ? assembly.turned(level(), axis, (int) Math.rint(quarters)) : null;
    }

    private boolean room(ServerLevel server, Assembly stood) { return stood.pieces().stream().allMatch(p -> server.getBlockState(bearing().offset(p.at())).canBeReplaced()); }

    private boolean blocked(ServerLevel server, double step) {
        List<AABB> next = bits.stream().map(bit -> box(bit, angle + step).move(position())).toList();
        for (AABB box : next) if (!server.noBlockCollision(null, AABB.ofSize(box.getCenter(), 2 * CORE, 2 * CORE, 2 * CORE))) return true;
        // Whoever goes around with it is not in its way. For others it may move out of someone, but not farther in.
        Set<Entity> riders = riders().keySet();
        for (Entity entity : server.getEntities(this, getBoundingBox(), e -> e.isPickable() && !e.isSpectator() && !e.isMultipartEntity() && !(e instanceof PartEntity) && !riders.contains(e))) {
            AABB body = entity.getBoundingBox();
            for (int i = 0; i < parts.length; i++)
                if (depth(next.get(i), body) > Math.max(TOUCH, depth(parts[i].getBoundingBox(), body) + 1e-6)) return true;
        }
        return false;
    }

    /** How far one box reaches into another, or something below 0. */
    private static double depth(AABB a, AABB b) {
        return Math.min(Math.min(Math.min(a.maxX, b.maxX) - Math.max(a.minX, b.minX), Math.min(a.maxY, b.maxY) - Math.max(a.minY, b.minY)), Math.min(a.maxZ, b.maxZ) - Math.max(a.minZ, b.minZ));
    }

    /** Whoever stands on a floor that turns. */
    private Map<Entity, Double> riders() { return axis.getAxis() == Direction.Axis.Y ? Solid.riders(this, parts) : Map.of(); }

    /** Turns by one step. Whoever stands on a turning floor goes around with it. */
    private void turn(double step) {
        Set<Entity> riders = riders().keySet();
        angle += step;
        if (Math.abs(angle) >= 360 && Math.abs(entityData.get(END)) >= FOREVER) {
            before -= Math.copySign(360, angle);
            angle -= Math.copySign(360, angle);
        }
        for (int i = 0; i < parts.length; i++) parts[i].box(box(bits.get(i), angle));
        for (Entity rider : riders) {
            if (!Solid.moves(rider)) continue;
            Vec3 at = Turn.point(rider.position().subtract(position()), axis, step).add(position());
            // A wall beside the floor holds them back.
            if (!level().noBlockCollision(rider, rider.getBoundingBox().move(at.x - rider.getX(), 0, at.z - rider.getZ()).deflate(1e-3))) continue;
            rider.setPos(at.x, rider.getY(), at.z);
            float way = (float) (axis == Direction.UP ? step : -step);
            rider.setYRot(rider.getYRot() + way);
            rider.setYHeadRot(rider.getYHeadRot() + way);
        }
    }

    private void land(ServerLevel server, Assembly stood) {
        entityData.set(SPEED, 0f);
        entityData.set(ANGLE, (float) angle);
        stood.place(server, bearing());
        leaving = HANDOVER;
    }

    /** Without its bearing it goes to the nearest place where the blocks can stand. */
    private void settle(ServerLevel server) {
        double nearest = base + Math.rint((angle - base) / 90) * 90;
        for (double to : new double[] {nearest, nearest + 90, nearest - 90, nearest + 180, base}) {
            Assembly stood = standing(to);
            if (stood == null || to != base && !room(server, stood)) continue;
            turn(to - angle);
            land(server, stood);
            return;
        }
    }

    /** Its blocks must not vanish with it. */
    @Override
    public void kill() {
        if (level() instanceof ServerLevel server && age >= HANDOVER && leaving == 0) {
            settle(server);
            if (server.getBlockEntity(bearing()) instanceof Bearing bearing) bearing.arrived(true);
        }
        super.kill();
    }

    /** A client turns it by itself, and only corrects large mistakes and the end. */
    @Override
    public void onSyncedDataUpdated(List<SynchedEntityData.DataValue<?>> values) {
        super.onSyncedDataUpdated(values);
        if (!level().isClientSide || values.stream().noneMatch(v -> v.id() == ANGLE.id())) return;
        double speed = entityData.get(SPEED), off = Mth.wrapDegrees(entityData.get(ANGLE) - angle);
        if (off != 0 && (speed == 0 || Math.abs(off) > DRIFT * Math.abs(speed))) turn(off);
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
        buffer.writeEnum(axis);
        buffer.writeDouble(base);
        buffer.writeDouble(angle);
        assembly.write(buffer);
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        Direction front = buffer.readEnum(Direction.class);
        double from = buffer.readDouble(), now = buffer.readDouble();
        build(Assembly.read(buffer), front, from, now);
        partsListener.accept(this);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putString("axis", axis.getName());
        tag.putDouble("base", base);
        tag.putDouble("angle", angle);
        tag.put("assembly", assembly.save());
        tag.putInt("age", age);
        tag.putInt("leaving", leaving);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        build(Assembly.load(level(), tag.getCompound("assembly")), Objects.requireNonNullElse(Direction.byName(tag.getString("axis")), Direction.UP), tag.getDouble("base"), tag.getDouble("angle"));
        age = tag.getInt("age");
        leaving = tag.getInt("leaving");
    }
}
