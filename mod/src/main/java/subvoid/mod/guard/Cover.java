package subvoid.mod.guard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.entity.PartEntity;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.arms.Bullets;
import subvoid.sim.guard.Danger;

/** Finds places to hide from someone. */
final class Cover {
    private static final int REACH = 11, UP = 2, TRIED = 6, STRONG = 3;
    /** How many steps in sight of the enemy someone takes who does not see them, to get to cover. More is for a whole squad. */
    private static final int DASH = 2;
    private static final double EYES = 1.62, DUCKED = 0.75, CHEST = 0.5, TOO_CLOSE = 6, APART = 1.6, DANGER = 8;

    /**
     * A place next to something that stops bullets.
     *
     * @param aside where to step out and shoot, or null for those who only have to stand up
     * @param low whether they have to duck to be hidden
     */
    record Spot(BlockPos at, @Nullable BlockPos aside, boolean low) {}

    /**
     * What someone wants from their cover.
     *
     * @param threat the eyes that they hide from
     * @param range how far away from those they would like to be
     * @param around where someone else fights the same enemy, if they should come from another side
     * @param deep whether it is enough to be hidden, without a way to shoot
     */
    record Wish(Vec3 threat, double range, @Nullable Vec3 around, boolean deep) {}

    private record Found(Spot spot, double cost) {}

    private Cover() {}

    /** Whether nothing solid is between two points. People look through glass. */
    static boolean clear(Level level, Vec3 from, Vec3 to) {
        return BlockGetter.traverseBlocks(from, to, level, (world, pos) -> {
            BlockState state = world.getBlockState(pos);
            if (state.isAir() || state.is(Bullets.WINDOWS)) return null;
            var shape = state.getVisualShape(world, pos, CollisionContext.empty());
            return !shape.isEmpty() && world.clipWithInteractionOverride(from, to, pos.immutable(), shape, state) != null ? Boolean.FALSE : null;
        }, world -> Boolean.TRUE);
    }

    /** The same, but doors and elevators on the move are in the way too. */
    static boolean sight(Level level, Vec3 from, Vec3 to) {
        return clear(level, from, to) && level.getEntities((Entity) null, new AABB(from, to), other -> other instanceof PartEntity).stream().noneMatch(part -> part.getBoundingBox().clip(from, to).isPresent());
    }

    /** The best place that a guard can walk to, or null. */
    static @Nullable Spot find(Guard guard, Wish wish, List<BlockPos> taken) {
        Level level = guard.level();
        BlockPos here = guard.blockPosition();
        List<Found> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(here.offset(-REACH, -UP, -REACH), here.offset(REACH, UP, REACH))) {
            if (!shielded(level, pos, wish.threat) || !free(level, pos)) continue;
            if (narrow(level, pos)) continue;
            BlockPos at = pos.immutable();
            if (taken.stream().anyMatch(other -> other.closerThan(at, APART))) continue;
            Spot spot = look(level, at, wish);
            if (spot != null) found.add(new Found(spot, cost(guard, spot, wish)));
        }
        found.sort(Comparator.comparingDouble(Found::cost));
        for (Found f : found.subList(0, Math.min(TRIED, found.size()))) {
            Path path = guard.getNavigation().createPath(f.spot.at, 0);
            // Better no cover than a way to it past those who died there.
            if (path != null && path.canReach() && guard.mind.risk(path) < Danger.DEADLY && (guard.mind.sees() || guard.mind.exposed(path) <= DASH)) return f.spot;
        }
        return null;
    }

    /** Whether something stands right between a place and the threat. Cheap, so it comes before anything else. */
    private static boolean shielded(Level level, BlockPos pos, Vec3 threat) {
        double x = threat.x - pos.getX() - 0.5, z = threat.z - pos.getZ() - 0.5, far = Math.sqrt(x * x + z * z);
        if (far < 2) return false;
        return solid(level, BlockPos.containing(pos.getX() + 0.5 + x / far, pos.getY(), pos.getZ() + 0.5 + z / far));
    }

    /** Whether a place is in a doorway or a passage one or two blocks wide. Whoever stops there is in everyone's way, and the first one to be shot. */
    static boolean narrow(Level level, BlockPos pos) {
        for (Direction way : new Direction[] {Direction.NORTH, Direction.EAST}) {
            boolean here = solid(level, pos.relative(way)), there = solid(level, pos.relative(way.getOpposite()));
            if (here && there || here && solid(level, pos.relative(way.getOpposite(), 2)) || there && solid(level, pos.relative(way, 2))) return true;
        }
        return false;
    }

    private static boolean solid(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return false;
        var shape = state.getCollisionShape(level, pos);
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) > 0.85;
    }

    /** Whether someone could stand there. */
    static boolean free(Level level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty() && level.getBlockState(pos).getFluidState().isEmpty()
                && solid(level, pos.below());
    }

    private static @Nullable Spot look(Level level, BlockPos at, Wish wish) {
        Vec3 feet = at.getBottomCenter();
        if (clear(level, wish.threat, feet.add(0, DUCKED, 0)) || clear(level, wish.threat, feet.add(0, CHEST, 0))) return null;
        if (clear(level, wish.threat, feet.add(0, EYES, 0))) return new Spot(at, null, true);
        if (wish.deep) return new Spot(at, null, false);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos aside = at.relative(side);
            if (free(level, aside) && !narrow(level, aside) && clear(level, wish.threat, aside.getBottomCenter().add(0, EYES, 0))) return new Spot(at, aside, false);
        }
        return null;
    }

    private static double cost(Guard guard, Spot spot, Wish wish) {
        Vec3 at = spot.at.getBottomCenter();
        double far = at.distanceTo(wish.threat), cost = at.distanceTo(guard.position()) + 0.6 * Math.abs(far - wish.range) + 2 * guard.getRandom().nextDouble();
        if (far < TOO_CLOSE) cost += 4 * (TOO_CLOSE - far);
        BlockPos wall = BlockPos.containing(at.add(wish.threat.subtract(at).multiply(1, 0, 1).normalize()));
        if (Bullets.tier(guard.level().getBlockState(wall)) < STRONG) cost += 3;
        long now = guard.level().getGameTime();
        cost += DANGER * guard.mind.danger.at(at.x, at.y, at.z, now);
        if (spot.aside != null) cost += DANGER * guard.mind.danger.at(spot.aside.getX() + 0.5, spot.aside.getY(), spot.aside.getZ() + 0.5, now);
        if (wish.around != null) {
            Vec3 other = wish.around.subtract(wish.threat).multiply(1, 0, 1).normalize(), own = at.subtract(wish.threat).multiply(1, 0, 1).normalize();
            // Nothing for someone who comes from the opposite side, and a lot for the same side.
            cost += 10 * (1 + other.dot(own));
        }
        return cost;
    }
}
