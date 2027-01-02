package subvoid.mod.arms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.entity.PartEntity;
import org.apache.commons.lang3.function.TriConsumer;
import org.jetbrains.annotations.Nullable;
import subvoid.api.MaterialProfile;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Materials;
import subvoid.mod.content.Moving;
import subvoid.mod.content.Panes;
import subvoid.mod.content.Look;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Swinging;
import subvoid.sim.arms.Figure;
import subvoid.sim.arms.Flight;
import subvoid.sim.arms.Flight.Obstacle;
import subvoid.sim.arms.Flight.Strike;
import subvoid.sim.arms.Gun;
import subvoid.sim.arms.Luck;

/** Follows bullets through the world. Server and client do the same, so that shooters see their own shots at once. */
public final class Bullets {
    /** How far bullets go, and how much of their curve is drawn as one straight line. */
    private static final double FARTHEST = 192, STEP = 8;
    private static final double BODY = 0.3, TALL = 1.5, WHERE_THEY_WERE = 4;
    private static final int STRONGEST = 5, STEEL = 4, BREAKS = 2;
    /** What people can look through although it is solid, besides glass that Minecraft knows as such. */
    public static final TagKey<Block> WINDOWS = BlockTags.create(Subvoid.id("windows"));
    private static final float VERY_HARD = 25;

    /** Something in the way of a bullet. Either a block or someone. Blocks that move have no place of their own. */
    private record Thing(@Nullable BlockState block, @Nullable BlockPos pos, Direction face, Direction back, @Nullable LivingEntity body, Figure.@Nullable Zone zone) {}

    /**
     * A place where a bullet struck something.
     *
     * @param block what it struck, or null if it was a body
     * @param pos where that block is, or null for a body and for blocks that move
     * @param way where the bullet was going
     * @param left the share of its damage that it still had
     * @param out where it came out on the other side, or null if it did not
     * @param back the side where it came out
     */
    public record Struck(Vec3 at, Vec3 way, @Nullable BlockState block, @Nullable BlockPos pos, Direction face, @Nullable LivingEntity body, Figure.@Nullable Zone zone, double left, @Nullable Vec3 out, Direction back) {
        public boolean metal() { return block != null && tier(block) == STEEL; }
    }

    /** @param points the curve of the bullet, from the gun to where it ended */
    public record Path(List<Vec3> points, List<Struck> struck) {
        public Vec3 end() { return points.getLast(); }
    }

    private Bullets() {}

    /** Where each bullet of a shot goes. All of them stray together, and pellets also from each other. */
    public static List<Vec3> directions(float yaw, float pitch, int shot, double spread, int pellets, double scatter) {
        double[] all = Luck.stray(shot, 0, spread);
        List<Vec3> directions = new ArrayList<>();
        for (int i = 0; i < pellets; i++) {
            double[] own = Luck.stray(shot, i + 1, scatter);
            directions.add(turned(yaw, pitch, all[0] + own[0], all[1] + own[1]));
        }
        return directions;
    }

    private static Vec3 turned(float yaw, float pitch, double up, double side) {
        Vec3 ahead = Vec3.directionFromRotation(pitch, yaw), top = Vec3.directionFromRotation(pitch - 90, yaw), right = ahead.cross(top);
        return ahead.add(top.scale(Math.tan(Math.toRadians(up)))).add(right.scale(Math.tan(Math.toRadians(side)))).normalize();
    }

    /** @param where where everyone was when the shooter saw them, or null for those who cannot be hit */
    public static Path fly(Level level, Entity shooter, Gun gun, int power, Vec3 from, Vec3 direction, Function<LivingEntity, Past.Moment> where) {
        List<Vec3> points = new ArrayList<>(List.of(from));
        List<Obstacle<Thing>> obstacles = new ArrayList<>();
        List<Strike<Thing>> strikes = List.of();
        for (double done = 0; done < FARTHEST; done += STEP) {
            Vec3 start = points.getLast(), end = along(gun, from, direction, done + STEP);
            if (!level.isLoaded(BlockPos.containing(end))) break;
            int before = obstacles.size();
            blocks(level, shooter, start, end, done, obstacles);
            entities(level, shooter, start, end, done, where, obstacles);
            points.add(end);
            if (obstacles.size() == before) continue;
            strikes = Flight.through(power, obstacles);
            if (strikes.isEmpty() || strikes.getLast().through()) continue;
            points.set(points.size() - 1, along(gun, from, direction, strikes.getLast().obstacle().enter()));
            break;
        }
        List<Struck> struck = new ArrayList<>();
        for (Strike<Thing> strike : strikes) {
            Thing thing = strike.obstacle().what();
            double at = strike.obstacle().enter();
            struck.add(new Struck(along(gun, from, direction, at), direction, thing.block, thing.pos, thing.face, thing.body, thing.zone, strike.left() * gun.damageLeft(at), strike.through() ? along(gun, from, direction, strike.obstacle().exit()) : null, thing.back));
        }
        return new Path(points, struck);
    }

    /** What a bullet does to a block that it struck. The server calls this, whoever shoots. @param damage of the whole bullet */
    public static void damage(ServerLevel level, Struck struck, int power, double damage) {
        if (struck.pos() == null) return;
        if (level.getBlockEntity(struck.pos()) instanceof MachineBlockEntity machine) machine.shot(struck.face(), power, damage * struck.left());
        else Panes.shot(level, struck.pos(), struck.face(), damage * struck.left());
    }

    /** The first thing in reach of an arm, or null. */
    static @Nullable Struck touch(Level level, Entity attacker, Vec3 from, Vec3 direction, double reach, Function<LivingEntity, Past.Moment> where) {
        List<Obstacle<Thing>> obstacles = new ArrayList<>();
        Vec3 end = from.add(direction.scale(reach));
        blocks(level, attacker, from, end, 0, obstacles);
        entities(level, attacker, from, end, 0, where, obstacles);
        return obstacles.stream().min(Comparator.comparingDouble(Obstacle::enter)).map(o -> new Struck(from.add(direction.scale(o.enter())), direction, o.what().block, o.what().pos, o.what().face, o.what().body, o.what().zone, 1, null, o.what().back)).orElse(null);
    }

    /**
     * How far a bullet gets on the straight way between two points, in blocks, before something stops it. People do not count, but doors on the move do.
     * Glass that is not armored does not count either, because it breaks.
     */
    public static double reaches(Level level, Entity shooter, int power, Vec3 from, Vec3 to) {
        List<Obstacle<Thing>> obstacles = new ArrayList<>();
        blocks(level, shooter, from, to, 0, obstacles);
        entities(level, shooter, from, to, 0, body -> null, obstacles);
        obstacles.removeIf(thing -> thing.tier() <= BREAKS && thing.what().block != null && (thing.what().block.is(WINDOWS) || thing.what().block.getBlock() instanceof TransparentBlock));
        List<Strike<Thing>> strikes = Flight.through(power, obstacles);
        return strikes.isEmpty() || strikes.getLast().through() ? from.distanceTo(to) : strikes.getLast().obstacle().enter();
    }

    private static Vec3 along(Gun gun, Vec3 from, Vec3 direction, double distance) { return from.add(direction.scale(distance)).subtract(0, gun.drop(distance), 0); }

    private static void blocks(Level level, Entity shooter, Vec3 start, Vec3 end, double done, List<Obstacle<Thing>> obstacles) {
        CollisionContext context = CollisionContext.of(shooter);
        BlockGetter.traverseBlocks(start, end, context, (c, pos) -> {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) return null;
            for (AABB box : state.getCollisionShape(level, pos, c).toAabbs()) {
                Span span = Span.of(start, end, box.move(pos));
                if (span != null) obstacles.add(new Obstacle<>(done + span.enter, done + span.exit, tier(state), new Thing(state, pos.immutable(), span.face, span.back, null, null)));
            }
            return null;
        }, c -> null);
    }

    private static void entities(Level level, Entity shooter, Vec3 start, Vec3 end, double done, Function<LivingEntity, Past.Moment> where, List<Obstacle<Thing>> obstacles) {
        for (Entity entity : level.getEntities(shooter, new AABB(start, end).inflate(WHERE_THEY_WERE), e -> e instanceof PartEntity || e instanceof LivingEntity && e.isAlive() && e.isPickable() && !e.isPassengerOfSameVehicle(shooter))) {
            if (entity instanceof LivingEntity body) {
                Past.Moment moment = where.apply(body);
                if (moment != null) body(body, moment, start, end, done, obstacles);
            } else if (entity instanceof PartEntity<?> part && Span.of(start, end, part.getBoundingBox()) instanceof Span span && strongest(part.getParent()) instanceof BlockState state)
                obstacles.add(new Obstacle<>(done + span.enter, done + span.exit, tier(state), new Thing(state, null, span.face, span.back, null, null)));
        }
    }

    private static void body(LivingEntity body, Past.Moment moment, Vec3 start, Vec3 end, double done, List<Obstacle<Thing>> obstacles) {
        Vec3 from = start.subtract(moment.at()), way = end.subtract(start);
        double enter;
        Figure.Zone zone;
        if (moment.lying() || moment.height() > TALL * body.getBbWidth()) {
            Figure.Hit hit = Figure.strike(from.x, from.y, from.z, way.x, way.y, way.z, moment.yaw(), moment.height(), moment.lying());
            if (hit == null) return;
            enter = hit.at() * way.length();
            zone = hit.zone();
        } else {
            Span span = Span.of(start, end, body.getDimensions(body.getPose()).makeBoundingBox(moment.at()));
            if (span == null) return;
            enter = span.enter;
            zone = Figure.Zone.BODY;
        }
        obstacles.add(new Obstacle<>(done + enter, done + enter + BODY, Flight.BODY, new Thing(null, null, Direction.UP, Direction.DOWN, body, zone)));
    }

    /** Moving doors and elevators are as strong as the strongest block in them. */
    private static @Nullable BlockState strongest(Entity entity) {
        BlockState[] strongest = {null};
        TriConsumer<BlockPos, BlockState, Look> look = (pos, state, shown) -> { if (strongest[0] == null || tier(state) > tier(strongest[0])) strongest[0] = state; };
        if (entity instanceof Moving moving) moving.eachBlock(look);
        else if (entity instanceof Swinging swinging) swinging.eachBlock(look);
        return strongest[0];
    }

    /** How strong a block is against bullets. Minecraft's blocks are judged by the tools they need. */
    public static int tier(BlockState state) {
        MaterialProfile material = Materials.of(state.getBlock());
        if (material != null) return material.breachTier();
        float hardness = state.getBlock().defaultDestroyTime();
        if (hardness < 0) return STRONGEST + 1;
        if (hardness >= VERY_HARD) return STRONGEST;
        if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) return state.is(BlockTags.NEEDS_STONE_TOOL) || state.is(BlockTags.NEEDS_IRON_TOOL) || state.requiresCorrectToolForDrops() && hardness >= STEEL ? STEEL : STEEL - 1;
        return state.is(BlockTags.MINEABLE_WITH_AXE) || state.is(BlockTags.MINEABLE_WITH_SHOVEL) ? 2 : 1;
    }

    /** The part of a line that is inside a box, measured in blocks from its start, and the sides where it goes in and out. */
    private record Span(double enter, double exit, Direction face, Direction back) {
        static @Nullable Span of(Vec3 start, Vec3 end, AABB box) {
            Vec3 way = end.subtract(start);
            double length = way.length(), in = 0, out = 1;
            Direction face = Direction.getNearest(-way.x, -way.y, -way.z), back = face.getOpposite();
            for (Direction.Axis axis : Direction.Axis.values()) {
                double from = start.get(axis), step = way.get(axis);
                if (Math.abs(step) < 1e-9) {
                    if (from <= box.min(axis) || from >= box.max(axis)) return null;
                    continue;
                }
                double a = (box.min(axis) - from) / step, b = (box.max(axis) - from) / step;
                if (Math.min(a, b) > in) {
                    in = Math.min(a, b);
                    face = Direction.fromAxisAndDirection(axis, step > 0 ? Direction.AxisDirection.NEGATIVE : Direction.AxisDirection.POSITIVE);
                }
                if (Math.max(a, b) < out) {
                    out = Math.max(a, b);
                    back = Direction.fromAxisAndDirection(axis, step > 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
                }
            }
            return in < out ? new Span(in * length, out * length, face, back) : null;
        }
    }
}
