package subvoid.mod.guard;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.content.Structures.ContainerDoor;

/** Opens the steel doors of containers on the way, and shuts them behind the last one through. */
final class HeavyDoorGoal extends Goal {
    private static final double NEAR = 1.8, PAST = 1.6;
    /** In ticks. A door that nobody goes through is shut after this long. */
    private static final int LONG = 100;
    private final Guard me;
    private @Nullable BlockPos door;
    private int open;

    HeavyDoorGoal(Guard me) {
        this.me = me;
        setFlags(EnumSet.noneOf(Flag.class));
    }

    @Override
    public boolean canUse() {
        Path path = me.getNavigation().getPath();
        if (path == null || path.isDone()) return false;
        for (int i = Math.max(0, path.getNextNodeIndex() - 1); i < Math.min(path.getNextNodeIndex() + 2, path.getNodeCount()); i++) {
            BlockPos at = path.getNodePos(i);
            if (at.distToCenterSqr(me.position()) < NEAR * NEAR && shut(at)) {
                door = at;
                return true;
            }
        }
        return false;
    }

    private boolean shut(BlockPos at) { return me.level().getBlockState(at).getBlock() instanceof ContainerDoor && !me.level().getBlockState(at).getValue(ContainerDoor.OPEN); }

    @Override
    public void start() {
        open = 0;
        turn(true);
    }

    @Override public boolean canContinueToUse() { return door != null && !shut(door) && open < LONG && !clear(); }

    @Override public void tick() { open++; }

    /** Waits until they had time to go in. */
    private boolean clear() { return open > LONG / 5 && door.distToCenterSqr(me.position()) > PAST * PAST && me.level().getEntitiesOfClass(LivingEntity.class, new AABB(door).inflate(PAST - 1)).isEmpty(); }

    @Override
    public void stop() {
        if (door != null && !shut(door)) turn(false);
        door = null;
    }

    private void turn(boolean open) {
        BlockState state = me.level().getBlockState(door);
        if (state.getBlock() instanceof ContainerDoor heavy) heavy.open(me.level(), door, state, open);
    }
}
