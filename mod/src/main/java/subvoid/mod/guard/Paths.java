package subvoid.mod.guard;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/** How guards find their way: through doors that they can open, and around places where they would be shot. */
final class Paths extends GroundPathNavigation {
    Paths(Guard guard, Level level) {
        super(guard, level);
        setCanOpenDoors(true);
    }

    @Override
    protected PathFinder createPathFinder(int most) {
        nodeEvaluator = new Steps();
        nodeEvaluator.setCanPassDoors(true);
        return new PathFinder(nodeEvaluator, most);
    }

    private static final class Steps extends WalkNodeEvaluator {
        private Set<BlockPos> doors = Set.of();
        /** Places whose danger is already part of their cost. */
        private final LongOpenHashSet judged = new LongOpenHashSet();
        private Guard guard;

        @Override
        public void prepare(PathNavigationRegion region, Mob mob) {
            guard = (Guard) mob;
            doors = guard.doors();
            judged.clear();
            super.prepare(region, mob);
        }

        @Override
        public PathType getPathType(PathfindingContext context, int x, int y, int z) {
            return !doors.isEmpty() && doors.contains(new BlockPos(x, y, z)) ? PathType.DOOR_WOOD_CLOSED : super.getPathType(context, x, y, z);
        }

        @Override
        public int getNeighbors(Node[] neighbors, Node from) {
            int count = super.getNeighbors(neighbors, from);
            if (guard.mind.wary()) for (int i = 0; i < count; i++) if (judged.add(BlockPos.asLong(neighbors[i].x, neighbors[i].y, neighbors[i].z))) neighbors[i].costMalus += (float) guard.mind.cost(neighbors[i].x, neighbors[i].y, neighbors[i].z);
            return count;
        }
    }
}
