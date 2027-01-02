package subvoid.mod.guard;

import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.content.Ways;

/** Takes an elevator: calls it, gets in, sends it on from inside, and gets out at the right floor. */
final class Ride {
    private enum Step { CALL, WAIT, ENTER, SEND, STAND, LEAVE }

    private static final int PATIENCE = 900, AGAIN = 120, HANDS = 8;
    private static final double REACH = 20, ARM = 4.5, LEVELS = 3.5;

    private final Guard me;
    private final BlockPos mover;
    private final int from, to;
    private Step step = Step.CALL;
    private int ticks, since;

    private Ride(Guard me, BlockPos mover, int from, int to) {
        this.me = me;
        this.mover = mover;
        this.from = from;
        this.to = to;
    }

    private static ServerLevel level(Guard guard) { return (ServerLevel) guard.level(); }

    /** A ride from the floor someone is on to the one closest to another height, or null if there is none or it is no use. */
    static @Nullable Ride find(Guard guard, double height) {
        for (Ways.Lift lift : Ways.lifts(level(guard), guard.position(), REACH)) {
            Integer here = closest(lift, guard.getY()), there = closest(lift, height);
            if (here == null || there == null || here.equals(there) || Math.abs(there + 1 - height) >= Math.abs(guard.getY() - height)) continue;
            Path path = guard.getNavigation().createPath(lift.floors().get(here), 2);
            if (path != null && path.getEndNode() != null && path.getEndNode().asVec3().distanceTo(lift.floors().get(here).getCenter()) < ARM) return new Ride(guard, lift.mover(), here, there);
        }
        return null;
    }

    private static @Nullable Integer closest(Ways.Lift lift, double height) {
        return lift.floors().keySet().stream().filter(floor -> Math.abs(floor + 1 - height) < LEVELS).min(Comparator.comparingDouble(floor -> Math.abs(floor + 1 - height))).orElse(null);
    }

    /** Where they get out. */
    Vec3 exit() {
        Ways.Lift lift = Ways.lifts(level(me), me.position(), 2 * REACH).stream().filter(found -> found.mover().equals(mover)).findFirst().orElse(null);
        return lift == null ? me.position() : lift.floors().get(to).getCenter().with(net.minecraft.core.Direction.Axis.Y, to + 1);
    }

    private void step(Step next) {
        step = next;
        since = 0;
    }

    private boolean aboard(Ways.Lift lift) {
        AABB car = lift.car();
        return me.getX() > car.minX && me.getX() < car.maxX && me.getZ() > car.minZ && me.getZ() < car.maxZ && me.getY() > car.minY && me.getY() < car.maxY + 1;
    }

    private void press(BlockPos panel) {
        me.swing(InteractionHand.MAIN_HAND);
        Ways.call(level(me), panel);
    }

    /** Returns false when they are there, or gave up. */
    boolean tick() {
        since++;
        if (ticks++ > PATIENCE) return false;
        Ways.Lift lift = Ways.lifts(level(me), me.position(), 2 * REACH).stream().filter(found -> found.mover().equals(mover)).findFirst().orElse(null);
        if (lift == null || !lift.floors().containsKey(from) || !lift.floors().containsKey(to)) return false;
        BlockPos panel = lift.floors().get(from);
        Vec3 middle = new Vec3(lift.car().getCenter().x, from + 1, lift.car().getCenter().z);
        switch (step) {
            case CALL -> {
                if (me.getEyePosition().distanceTo(panel.getCenter()) > ARM - 1) {
                    if (me.getNavigation().isDone()) me.getNavigation().moveTo(me.getNavigation().createPath(panel, 1), Mind.WALK);
                    return true;
                }
                me.getNavigation().stop();
                me.getLookControl().setLookAt(panel.getCenter());
                if (since < HANDS) return true;
                Integer at = lift.floor();
                if (at == null || at != from) {
                    press(panel);
                    me.say(Call.LIFT);
                }
                step(Step.WAIT);
            }
            case WAIT -> {
                me.getLookControl().setLookAt(middle);
                if (lift.floor() instanceof Integer at && at == from) step(Step.ENTER);
                else if (since > AGAIN && !lift.moving()) step(Step.CALL);
            }
            case ENTER -> {
                if (!(lift.floor() instanceof Integer at) || at != from) step(Step.CALL);
                else if (aboard(lift) && Math.hypot(me.getX() - middle.x, me.getZ() - middle.z) < 0.8) step(Step.SEND);
                else if (me.getNavigation().isDone()) {
                    // Paths may end next to it, so the last steps are taken without one.
                    if (me.position().distanceTo(middle) < 2.5) me.getMoveControl().setWantedPosition(middle.x, middle.y, middle.z, Mind.WALK);
                    else me.getNavigation().moveTo(middle.x, middle.y, middle.z, Mind.WALK);
                }
            }
            case SEND -> {
                me.getNavigation().stop();
                me.getLookControl().setLookAt(panel.getCenter());
                if (since == HANDS) press(panel);
                if (lift.moving()) step(Step.STAND);
                else if (since > AGAIN) return false;
            }
            case STAND -> {
                me.getNavigation().stop();
                if (lift.moving() || !(lift.floor() instanceof Integer at)) return true;
                if (at == to) step(Step.LEAVE);
                // Someone called it to another floor, so they send it on from there.
                else if (since > AGAIN / 3) {
                    press(lift.floors().get(at));
                    since = 0;
                }
            }
            case LEAVE -> {
                BlockPos out = lift.floors().get(to);
                if (!aboard(lift)) return false;
                if (me.getNavigation().isDone()) me.getNavigation().moveTo(me.getNavigation().createPath(new BlockPos(out.getX(), to + 1, out.getZ()), 1), Mind.WALK);
                if (since > AGAIN) return false;
            }
        }
        return true;
    }
}
