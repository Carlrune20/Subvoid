package subvoid.mod.guard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.arms.Bullets;

/** Finds places to hide from someone. */
final class Cover {
    private static final int REACH = 11, UP = 2, TRIED = 6, STRONG = 3;
    private static final double EYES = 1.62, DUCKED = 0.75, CHEST = 0.5, TOO_CLOSE = 6, APART = 1.6;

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
    static boolean clear(Level level, Vec3 from, Vec3 to) { return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS; }

    /** The best place that a guard can walk to, or null. */
    static @Nullable Spot find(Guard guard, Wish wish, List<BlockPos> taken) {
        Level level = guard.level();
        BlockPos here = guard.blockPosition();
        List<Found> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(here.offset(-REACH, -UP, -REACH), here.offset(REACH, UP, REACH))) {
            if (!shielded(level, pos, wish.threat) || !free(level, pos)) continue;
            BlockPos at = pos.immutable();
            if (taken.stream().anyMatch(other -> other.closerThan(at, APART))) continue;
            Spot spot = look(level, at, wish);
            if (spot != null) found.add(new Found(spot, cost(guard, spot, wish)));
        }
        found.sort(Comparator.comparingDouble(Found::cost));
        for (Found f : found.subList(0, Math.min(TRIED, found.size()))) {
            Path path = guard.getNavigation().createPath(f.spot.at, 0);
            if (path != null && path.canReach()) return f.spot;
        }
        return null;
    }

    /** Whether something stands right between a place and the threat. Cheap, so it comes before anything else. */
    private static boolean shielded(Level level, BlockPos pos, Vec3 threat) {
        double x = threat.x - pos.getX() - 0.5, z = threat.z - pos.getZ() - 0.5, far = Math.sqrt(x * x + z * z);
        if (far < 2) return false;
        return solid(level, BlockPos.containing(pos.getX() + 0.5 + x / far, pos.getY(), pos.getZ() + 0.5 + z / far));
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
            if (free(level, aside) && clear(level, wish.threat, aside.getBottomCenter().add(0, EYES, 0))) return new Spot(at, aside, false);
        }
        return null;
    }

    private static double cost(Guard guard, Spot spot, Wish wish) {
        Vec3 at = spot.at.getBottomCenter();
        double far = at.distanceTo(wish.threat), cost = at.distanceTo(guard.position()) + 0.6 * Math.abs(far - wish.range) + 2 * guard.getRandom().nextDouble();
        if (far < TOO_CLOSE) cost += 4 * (TOO_CLOSE - far);
        BlockPos wall = BlockPos.containing(at.add(wish.threat.subtract(at).multiply(1, 0, 1).normalize()));
        if (Bullets.tier(guard.level().getBlockState(wall)) < STRONG) cost += 3;
        if (wish.around != null) {
            Vec3 other = wish.around.subtract(wish.threat).multiply(1, 0, 1).normalize(), own = at.subtract(wish.threat).multiply(1, 0, 1).normalize();
            // Nothing for someone who comes from the opposite side, and a lot for the same side.
            cost += 10 * (1 + other.dot(own));
        }
        return cost;
    }
}
