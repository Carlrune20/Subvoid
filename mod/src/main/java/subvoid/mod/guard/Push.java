package subvoid.mod.guard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.content.Ways;
import subvoid.sim.guard.Danger;

/**
 * A few guards who go for one place together. They gather where the enemy cannot see them, and go in all at once. If people have died on the way there,
 * they look for another way, or wait and make the enemy come to them.
 */
final class Push {
    enum Step { GATHER, HOLD, GO, OVER }

    private static final int GATHERS = 220, HOLDS = 560, HOLDS_LONG = 1100, GOES = 200, OPENS = 140, AGAIN = 15, AROUND = 4, CROWD = 3, MANY = 4;
    private static final double THERE = 1.3, SPREAD = 3, TRAP = 0.6, DOORS = 14;

    final Guard chief;
    final Vec3 goal;
    private final List<Guard> members;
    private final Map<Guard, BlockPos> slots = new HashMap<>();
    /** The last place on the way where the enemy does not see them. */
    private BlockPos edge;
    private Step step = Step.GATHER;
    private long since, ticked = -1, opens;
    private Ways.@Nullable Gate gate;

    private Push(Guard chief, Vec3 goal, List<Guard> members, BlockPos edge) {
        this.chief = chief;
        this.goal = goal;
        this.members = new ArrayList<>(members);
        this.edge = edge;
        since = chief.level().getGameTime();
    }

    /** Makes a plan for the chief and others, and tells them. Returns null if nobody can get there. */
    static @Nullable Push plan(Guard chief, Vec3 goal, List<Guard> others) {
        Path path = chief.getNavigation().createPath(BlockPos.containing(goal), 1);
        if (path == null || path.getNodeCount() == 0) return null;
        List<Guard> all = new ArrayList<>(others);
        all.addFirst(chief);
        Push push = new Push(chief, goal, all, edge(chief, path, goal));
        push.place();
        return push;
    }

    Step step() { return step; }

    BlockPos edge() { return edge; }

    List<Guard> members() { return members; }

    private static Vec3 eyes(Vec3 at) { return at.add(0, 1.62, 0); }

    private static BlockPos edge(Guard chief, Path path, Vec3 goal) {
        int last = path.getNodeCount() - 1;
        long now = chief.level().getGameTime();
        for (int i = 0; i <= last; i++) {
            BlockPos at = path.getNodePos(i);
            // They cannot start anywhere else than here.
            if (at.closerToCenterThan(chief.position(), 2)) continue;
            if (Cover.clear(chief.level(), eyes(goal), at.getBottomCenter().add(0, 1.2, 0)) || chief.mind.danger.at(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, now) >= TRAP) return path.getNodePos(Math.max(0, i - 2));
        }
        return path.getNodePos(last);
    }

    /** Gives everyone a place of their own near the edge, out of sight. */
    private void place() {
        slots.clear();
        var level = chief.level();
        long now = level.getGameTime();
        List<BlockPos> free = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(edge.offset(-AROUND, -1, -AROUND), edge.offset(AROUND, 1, AROUND))) {
            if (!Cover.free(level, pos) || Cover.clear(level, eyes(goal), pos.getBottomCenter().add(0, 1.2, 0)) || chief.mind.danger.at(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, now) >= Danger.RISKY) continue;
            // Not in the next room
            if (Cover.clear(level, eyes(edge.getBottomCenter()), eyes(pos.getBottomCenter()))) free.add(pos.immutable());
        }
        free.sort(Comparator.comparingDouble(pos -> pos.distSqr(edge)));
        for (Guard member : members) {
            BlockPos slot = free.stream().filter(pos -> slots.values().stream().noneMatch(other -> other.closerThan(pos, 1.3))).findFirst().orElse(edge);
            slots.put(member, slot);
        }
    }

    private void step(Step next) {
        step = next;
        since = chief.level().getGameTime();
    }

    private int lasts() { return (int) (chief.level().getGameTime() - since); }

    /** How dangerous the worst place on the way in is, as far as the chief knows. */
    private double risk(Guard from) {
        Path path = from.getNavigation().createPath(BlockPos.containing(goal), 1);
        // A way that ends before the goal says nothing about the rest of it
        return path == null || !path.canReach() && !from.mind.danger.none(from.level().getGameTime()) ? Danger.DEADLY : from.mind.risk(path);
    }

    /** Where the one who stays behind and keeps the enemy down is. */
    private boolean covers(Guard member) { return members.size() >= CROWD && member == members.getLast(); }

    private void think() {
        long now = chief.level().getGameTime();
        if (ticked == now) return;
        ticked = now;
        members.removeIf(member -> !member.isAlive() || member.mind.push() != this);
        if (members.isEmpty()) {
            step = Step.OVER;
            return;
        }
        Guard speaker = members.contains(chief) ? chief : members.getFirst();
        switch (step) {
            case GATHER -> {
                if (lasts() == AGAIN && members.size() > 1) speaker.say(Call.STACK);
                boolean ready = members.stream().allMatch(member -> member.position().distanceTo(slots.get(member).getBottomCenter()) < THERE);
                if (lasts() > 2 * AGAIN && ready || lasts() > GATHERS) decide(speaker);
            }
            case HOLD -> {
                if (lasts() % (8 * AGAIN) == 0) speaker.say(Call.HOLD);
                if (lasts() < HOLDS || lasts() % (2 * AGAIN) != 0) return;
                double risk = risk(speaker);
                if (risk < (members.size() == 1 ? Danger.RISKY : Danger.DEADLY) || members.size() >= MANY && lasts() > HOLDS_LONG) enter(speaker);
                else if (lasts() > 2 * HOLDS_LONG) step(Step.OVER);
            }
            case GO -> {
                // They go back when it turns out to be a trap.
                if (lasts() > AGAIN && lasts() % AGAIN == 0 && members.stream().anyMatch(member -> member.mind.danger.at(edge.getX() + 0.5, edge.getY(), edge.getZ() + 0.5, now) >= Danger.DEADLY)) back(speaker);
                else if (lasts() > GOES) step(Step.OVER);
            }
            case OVER -> {}
        }
    }

    private void decide(Guard speaker) {
        double risk = risk(speaker);
        if (risk < (members.size() == 1 ? Danger.RISKY : Danger.DEADLY)) {
            // The way may have changed since someone died on the first one.
            Path path = speaker.getNavigation().createPath(BlockPos.containing(goal), 1);
            BlockPos now = path == null || path.getNodeCount() == 0 ? edge : edge(speaker, path, goal);
            if (!now.closerThan(edge, 2 * AROUND)) {
                edge = now;
                place();
                step(Step.GATHER);
                speaker.say(Call.OTHER_WAY);
            } else enter(speaker);
            return;
        }
        step(Step.HOLD);
        speaker.say(Call.FUNNEL);
        // What is shut keeps the enemy where they are until everyone is ready.
        gate = Ways.gates((ServerLevel) speaker.level(), edge.getCenter(), DOORS).stream().filter(door -> !door.shut() && !door.moving() && !door.switches().isEmpty()).findFirst().orElse(null);
        if (gate != null && !asker(speaker).mind.control().ask(gate, false)) gate = null;
    }

    /** The one with a radio, if anyone has one. */
    private Guard asker(Guard speaker) { return members.stream().filter(Guard::radio).findFirst().orElse(speaker); }

    private void enter(Guard speaker) {
        if (gate != null && opens == 0) {
            opens = speaker.level().getGameTime();
            asker(speaker).mind.control().ask(gate, true);
            return;
        }
        if (gate != null && speaker.level().getGameTime() - opens < OPENS && Ways.gates((ServerLevel) speaker.level(), edge.getCenter(), 2 * DOORS).stream().anyMatch(door -> door.mover().equals(gate.mover()) && (door.shut() || door.moving()))) return;
        gate = null;
        step(Step.GO);
        speaker.say(members.size() > 1 ? Call.GO : Call.CHECKING);
        for (Guard member : members) if (covers(member)) {
            member.mind.order(false);
            member.reply(Call.COVERING);
        }
    }

    private void back(Guard speaker) {
        speaker.say(Call.PULL_BACK);
        place();
        step(Step.HOLD);
    }

    /** Lets one of them do their part. Returns false when it is over for them. */
    boolean tick(Guard member) {
        think();
        if (step == Step.OVER || !members.contains(member)) return false;
        Mind mind = member.mind;
        BlockPos slot = slots.getOrDefault(member, edge);
        if (step != Step.GO || covers(member)) {
            BlockPos to = step == Step.GO ? edge : slot;
            if (member.position().distanceTo(to.getBottomCenter()) > THERE) {
                if (member.getNavigation().isDone()) member.getNavigation().moveTo(member.getNavigation().createPath(to, 0), step == Step.HOLD ? Mind.CAREFUL : Mind.RUN);
            } else mind.stare(step == Step.GO ? eyes(goal) : eyes(edge.getBottomCenter().lerp(goal, 0.15)));
            return true;
        }
        Vec3 to = place(member);
        if (member.position().distanceTo(to) < 2 * THERE) return false;
        if (member.getNavigation().isDone() && !mind.go(to, Mind.RUN)) return false;
        return true;
    }

    /** Where someone goes in the end, so that not all of them run to the same block. */
    Vec3 place(Guard member) {
        int number = Math.max(0, members.indexOf(member));
        if (number == 0) return goal;
        double turn = 2.4 * number;
        BlockPos at = BlockPos.containing(goal.add(Math.cos(turn) * SPREAD, 0, Math.sin(turn) * SPREAD));
        return Cover.free(member.level(), at) ? at.getBottomCenter() : goal;
    }
}
