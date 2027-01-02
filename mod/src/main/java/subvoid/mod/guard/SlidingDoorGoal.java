package subvoid.mod.guard;

import java.util.Comparator;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.content.Ways;

/** Opens the sliding doors and blast doors on the way: waits for those that open by themselves, and works the switch of the others. */
final class SlidingDoorGoal extends Goal {
    private static final double NEAR = 3.2, ARM = 4.5, CLEAR = 1.5;
    /** In ticks: how long it takes to work a switch, to wait for a door, to believe that it is broken, and to shut it behind them. */
    private static final int HANDS = 6, WAITS = 200, BROKEN = 1200, BEHIND = 120, TRIES = 20;
    private static final int AHEAD = 4;
    private final Guard me;
    private Ways.@Nullable Gate gate;
    private @Nullable BlockPos button, target;
    private int waited;
    /** A door to shut again, and when. */
    private Ways.@Nullable Gate behind;
    private long shuts;

    SlidingDoorGoal(Guard me) {
        this.me = me;
        setFlags(EnumSet.noneOf(Flag.class));
    }

    private ServerLevel level() { return (ServerLevel) me.level(); }

    @Override
    public boolean canUse() {
        shut();
        Path path = me.getNavigation().getPath();
        if (path == null || path.isDone()) return false;
        for (int i = path.getNextNodeIndex(); i < Math.min(path.getNextNodeIndex() + AHEAD, path.getNodeCount()); i++) {
            BlockPos at = path.getNodePos(i);
            if (at.distToCenterSqr(me.position()) > NEAR * NEAR || !me.doors().contains(at)) continue;
            for (Ways.Gate found : Ways.gates(level(), me.position(), 16)) if (found.blocks().contains(at)) {
                gate = found;
                target = path.getTarget();
                return true;
            }
        }
        return false;
    }

    /** Whether someone at a place is on the same side of a door as they are. */
    private boolean here(Ways.Gate gate, Vec3 at) {
        AABB all = gate.blocks().stream().map(AABB::new).reduce(AABB::minmax).orElseThrow();
        Vec3 middle = all.getCenter();
        return all.getXsize() < all.getZsize() ? (at.x - middle.x) * (me.getX() - middle.x) > 0 : (at.z - middle.z) * (me.getZ() - middle.z) > 0;
    }

    private boolean reaches(BlockPos at) {
        HitResult hit = me.level().clip(new ClipContext(me.getEyePosition(), at.getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me));
        return me.getEyePosition().distanceTo(at.getCenter()) < ARM && (hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceTo(at.getCenter()) < 1);
    }

    @Override
    public void start() {
        waited = 0;
        button = gate.switches().stream().filter(at -> here(gate, at.getCenter())).min(Comparator.comparingDouble(at -> at.distToCenterSqr(me.position()))).orElse(null);
        if (!gate.automatic()) me.getNavigation().stop();
    }

    @Override
    public void tick() {
        waited++;
        if (gate.automatic()) return;
        if (button != null && reaches(button)) {
            me.getLookControl().setLookAt(button.getCenter());
            if (waited < HANDS || waited % TRIES != HANDS) return;
            me.swing(InteractionHand.MAIN_HAND);
            if (Ways.work(level(), gate, button)) {
                me.say(Call.DOOR);
                if (me.mind.mood() == Mind.Mood.CALM) {
                    behind = gate;
                    shuts = me.level().getGameTime() + BEHIND;
                }
            }
        } else if (waited == HANDS && (!me.mind.control().ask(gate, true) || waited > WAITS)) waited = WAITS;
    }

    @Override
    public boolean canContinueToUse() {
        if (waited >= WAITS) {
            me.broken(gate.mover(), me.level().getGameTime() + BROKEN);
            return false;
        }
        return Ways.gates(level(), me.position(), 16).stream().anyMatch(now -> now.mover().equals(gate.mover()) && (now.shut() || now.moving()));
    }

    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void stop() {
        if (target != null && waited < WAITS) me.getNavigation().moveTo(me.getNavigation().createPath(target, 1), me.mind.mood() == Mind.Mood.CALM ? Mind.WALK : Mind.RUN);
        gate = null;
    }

    /** Shuts a door that they opened on a patrol, when nobody is in it. */
    private void shut() {
        if (behind == null || me.level().getGameTime() < shuts) return;
        Ways.Gate door = behind;
        behind = null;
        if (me.mind.mood() != Mind.Mood.CALM || me.position().distanceTo(door.middle()) > 3 * ARM) return;
        boolean open = Ways.gates(level(), me.position(), 16).stream().anyMatch(now -> now.mover().equals(door.mover()) && !now.shut() && !now.moving());
        if (!open || !me.level().getEntitiesOfClass(LivingEntity.class, door.blocks().stream().map(AABB::new).reduce(AABB::minmax).orElseThrow().inflate(CLEAR, 0, CLEAR)).isEmpty()) {
            if (open) {
                behind = door;
                shuts = me.level().getGameTime() + TRIES;
            }
            return;
        }
        Ways.work(level(), door, null);
    }
}
