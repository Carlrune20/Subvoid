package subvoid.mod.guard;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Controls;

/** Things that guards do with their hands: switch on the light, open doors by their switches, reset breakers and write into computers. */
final class Chores {
    private static final int DARK = 5, PATIENCE = 240, HANDS = 12, AGAIN = 400, REPORTS = 2400, OPENS = 60;
    private static final double REACH = 3.2, ARM = 2.6, CLOSE = 2, NEAR = 14, DOORS = 9, COMPUTERS = 24, SPEED = 0.85, FAST = 1.2;

    /** @param reach how close their eyes have to be to it @param urgent whether it is worth doing in a fight @param after ticks to wait when it is done, until a door is open */
    private record Job(BlockPos at, Runnable work, @Nullable Call call, boolean urgent, int after, double reach) {}

    private final Guard me;
    private final RandomSource random;
    private @Nullable Job job;
    private int left, hands, after;
    /** What they have just worked, and until when they leave it alone. */
    private final Map<BlockPos, Long> done = new HashMap<>();
    private long reported = -REPORTS;

    Chores(Guard me) {
        this.me = me;
        random = me.getRandom();
    }

    private ServerLevel level() { return (ServerLevel) me.level(); }

    void drop() { job = null; }

    boolean urgent() { return job != null && job.urgent; }

    private void start(Job job) {
        this.job = job;
        left = PATIENCE;
        hands = HANDS;
        after = job.after;
        me.getNavigation().moveTo(me.getNavigation().createPath(job.at, 1), job.urgent ? FAST : SPEED);
    }

    /** Goes on with what they are doing. Returns whether there is anything. */
    boolean tick() {
        if (job == null) return false;
        if (left-- <= 0) return finish();
        if (hands == 0) return after-- > 0 || finish();
        Vec3 at = job.at.getCenter();
        if (me.getEyePosition().distanceTo(at) > job.reach) {
            if (me.getNavigation().isDone() && left % 20 == 0) me.getNavigation().moveTo(me.getNavigation().createPath(job.at, 1), job.urgent ? FAST : SPEED);
            return true;
        }
        me.getNavigation().stop();
        me.getLookControl().setLookAt(at.x, at.y, at.z, 30, 30);
        if (--hands > 0) return true;
        me.swing(InteractionHand.MAIN_HAND);
        job.work.run();
        done.put(job.at, me.level().getGameTime() + AGAIN);
        if (job.call != null) me.say(job.call);
        return true;
    }

    private boolean finish() {
        if (job != null && hands > 0) done.put(job.at, me.level().getGameTime() + AGAIN);
        job = null;
        return false;
    }

    private boolean rested(BlockPos at) { return done.getOrDefault(at, 0L) <= me.level().getGameTime(); }

    private boolean reachable(BlockPos at) {
        Path path = me.getNavigation().createPath(at, 1);
        return path != null && path.getEndNode() != null && path.getEndNode().asVec3().add(0.5, 1.62, 0.5).distanceTo(at.getCenter()) < ARM;
    }

    private void work(Controls.Control control, @Nullable Call call, int after) { start(new Job(control.at(), control::use, call, false, after, REACH)); }

    /** Looks for something to do on a patrol. */
    boolean look() {
        List<Controls.Control> near = Controls.near(level(), me.position(), NEAR);
        for (Controls.Control control : near) if (control.kind() == Controls.Kind.BREAKER && rested(control.at()) && reachable(control.at())) {
            work(control, Call.LIGHTS, 0);
            return true;
        }
        if (me.level().getMaxLocalRawBrightness(me.blockPosition()) <= DARK)
            for (Controls.Control control : near) if (!control.on() && (control.kind() == Controls.Kind.LIGHT || control.kind() == Controls.Kind.LANTERN) && rested(control.at()) && reachable(control.at())) {
                me.say(Call.DARK);
                work(control, Call.LIGHTS, 0);
                return true;
            }
        if (random.nextInt(4) == 0 && me.level().getGameTime() - reported > REPORTS) return report(false);
        return false;
    }

    /** Walks to a computer and writes into its log. An alarm runs a script of that name instead, if the computer has one. */
    boolean report(boolean alarm) {
        for (ComputerMachine computer : Controls.computers(level(), me.position(), COMPUTERS)) {
            if (!reachable(computer.getBlockPos())) continue;
            reported = me.level().getGameTime();
            if (alarm) Alarms.raise(me, me.mind.lastSeen());
            String log = "log " + me.alias() + ": " + (alarm ? "contact, sending everyone" : me.mind.mood() == Mind.Mood.CALM ? "all quiet" : "intruder, still searching");
            start(new Job(computer.getBlockPos(), () -> computer.order(alarm ? "if [ -e /usr/bin/alarm ]; then alarm; else " + log + "; fi" : log), alarm ? Call.ALARM : Call.REPORT, alarm, 0, REACH));
            return true;
        }
        return false;
    }

    /** Opens what blocks a path, if there is a switch, a button or a lever for it near its end. */
    boolean open(Path blocked) {
        if (blocked.getEndNode() == null) return false;
        Vec3 end = blocked.getEndNode().asVec3().add(0.5, 1, 0.5);
        for (Controls.Control control : Controls.near(level(), end, DOORS)) if (control.kind() == Controls.Kind.DOOR && rested(control.at()) && reachable(control.at())) {
            work(control, Call.DOOR, OPENS);
            return true;
        }
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(end).offset(-4, -2, -4), BlockPos.containing(end).offset(4, 2, 4))) {
            BlockState state = me.level().getBlockState(pos);
            if (!(state.getBlock() instanceof ButtonBlock || state.getBlock() instanceof LeverBlock) || !rested(pos) || !door(pos)) continue;
            BlockPos at = pos.immutable();
            if (!reachable(at)) continue;
            start(new Job(at, () -> press(at), Call.DOOR, false, SHORTLY, CLOSE));
            return true;
        }
        return false;
    }

    private static final int SHORTLY = 4;

    private void press(BlockPos at) {
        BlockState state = me.level().getBlockState(at);
        if (state.getBlock() instanceof ButtonBlock button) button.press(state, me.level(), at, null);
        else if (state.getBlock() instanceof LeverBlock lever) lever.pull(state, me.level(), at, null);
    }

    /** Whether there is a door next to a button that hands cannot open. */
    private boolean door(BlockPos button) {
        for (BlockPos pos : BlockPos.betweenClosed(button.offset(-3, -2, -3), button.offset(3, 2, 3))) if (me.level().getBlockState(pos).getBlock() instanceof DoorBlock door && !door.type().canOpenByHand()) return true;
        return false;
    }
}
