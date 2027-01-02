package subvoid.mod.guard;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.Subvoid;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Controls;
import subvoid.mod.content.Ways;
import subvoid.sim.faction.Rank;

/**
 * The guard at the desk. One in each part of a site sits at a computer, listens to the radio, and opens and shuts doors for the others. They know only what
 * they are told, and can do nothing when they are dead, busy, or without power.
 */
final class Control {
    /** What people can sit on. */
    static final TagKey<Block> SEATS = BlockTags.create(Subvoid.id("seats"));
    private static final int LOOKS = 100, WAITS = 300, HEARS = 25, WORKS = 30, LATE = 300, LOGS = 900, TRIES = 60;
    private static final double DESKS = 10, PART = 56, LEVEL = 9, THERE = 0.7, CLOSE = 12, FAR = 26, MATES = 5;

    private record Order(Ways.Gate gate, boolean open, Guard from, long at) {}

    private final Guard me;
    private @Nullable BlockPos desk, place;
    private final Deque<Order> orders = new ArrayDeque<>();
    /** The doors that they shut in this alarm. */
    private final Set<BlockPos> shut = new HashSet<>();
    private long works, logs;
    private int lost;

    Control(Guard me) { this.me = me; }

    boolean duty() { return desk != null; }

    private ServerLevel level() { return (ServerLevel) me.level(); }

    private long now() { return me.level().getGameTime(); }

    private @Nullable ComputerMachine computer() { return desk != null && level().getBlockEntity(desk) instanceof ComputerMachine computer && computer.waits() ? computer : null; }

    private boolean there() { return place != null && me.position().distanceTo(place.getBottomCenter()) < THERE + 0.8; }

    /** Takes a desk if this part of the site has none at work. */
    void look() {
        if (desk != null || me.tickCount % LOOKS != me.getId() % LOOKS || me.tickCount < (me.rank() == Rank.OPERATOR || me.outfit() == Outfit.COMMS ? LOOKS : WAITS) || me.leader() || !me.route().isEmpty() || me.mind.mood() != Mind.Mood.CALM) return;
        Vec3 home = me.home().getCenter();
        List<Guard> site = me.comrades();
        if (site.size() < 2 || site.stream().anyMatch(other -> other.mind.control().duty() && Math.abs(other.getY() - me.getY()) < LEVEL && other.position().distanceTo(me.position()) < PART)) return;
        for (ComputerMachine computer : Controls.computers(level(), home, DESKS)) {
            // Nobody works at a laptop that is closed.
            var state = computer.getBlockState();
            if (state.hasProperty(BlockStateProperties.OPEN) && !state.getValue(BlockStateProperties.OPEN)) continue;
            BlockPos at = before(computer.getBlockPos());
            if (at == null) continue;
            desk = computer.getBlockPos();
            place = at;
            return;
        }
    }

    /** Where someone is who works at a computer: on a seat if there is one, or else next to it. */
    private @Nullable BlockPos before(BlockPos computer) {
        BlockPos best = null;
        double least = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(computer.offset(-2, -1, -2), computer.offset(2, 0, 2))) {
            boolean seat = me.level().getBlockState(pos).is(SEATS);
            if (!seat && !Cover.free(me.level(), pos) || !Cover.clear(me.level(), pos.getBottomCenter().add(0, 1.5, 0), front(computer))) continue;
            double cost = front(computer).distanceTo(pos.getBottomCenter().add(0, 1.2, 0)) - (seat ? 3 : 0);
            if (cost >= least) continue;
            var path = me.getNavigation().createPath(pos, seat ? 1 : 0);
            if (path == null || !path.canReach()) continue;
            least = cost;
            best = pos.immutable();
        }
        return best;
    }

    /** A point right before the screen. */
    private Vec3 front(BlockPos computer) {
        var state = me.level().getBlockState(computer);
        var facing = BlockStateProperties.HORIZONTAL_FACING;
        return state.hasProperty(facing) ? computer.getCenter().relative(state.getValue(facing), 0.75) : computer.getCenter().add(0, 0.75, 0);
    }

    /** Sits at the desk and does what the radio says. Returns whether they have nothing else to do. */
    boolean tick() {
        if (desk == null || place == null) return false;
        if (!(level().getBlockEntity(desk) instanceof ComputerMachine)) {
            leave();
            desk = null;
            return false;
        }
        boolean seat = me.level().getBlockState(place).is(SEATS);
        if (!there()) {
            me.sit(false);
            if (me.getNavigation().isDone()) {
                if (!me.mind.go(place.getBottomCenter(), orders.isEmpty() ? Mind.WALK : Mind.RUN) && lost++ > TRIES) desk = null;
            }
            return true;
        }
        lost = 0;
        me.getNavigation().stop();
        if (seat) {
            me.sit(true);
            Vec3 on = place.getBottomCenter().add(0, 0.5, 0);
            me.setPos(on.x, on.y, on.z);
        }
        Vec3 screen = desk.getCenter();
        me.getLookControl().setLookAt(screen.x, screen.y, screen.z, 20, 20);
        me.mind.face(screen);
        work();
        return true;
    }

    /** Gets up. */
    void leave() { me.sit(false); }

    private void work() {
        ComputerMachine computer = computer();
        if (computer == null) return;
        if (orders.isEmpty()) {
            if (now() > logs) {
                if (logs != 0 && me.mind.mood() == Mind.Mood.CALM) computer.order("log " + me.alias() + ": doors checked, all quiet");
                logs = now() + LOGS + me.getRandom().nextInt(LOGS);
            }
            return;
        }
        Order order = orders.peek();
        if (now() - order.at > LATE) {
            orders.poll();
            return;
        }
        if (now() < works) return;
        orders.poll();
        works = now() + WORKS;
        me.swing(InteractionHand.MAIN_HAND);
        if (!Ways.work(level(), order.gate, null)) return;
        if (order.open) shut.remove(order.gate.mover());
        else shut.add(order.gate.mover());
        computer.order("log " + me.alias() + ": " + String.format(Locale.ROOT, "door %d/%d %s", order.gate.mover().getX(), order.gate.mover().getZ(), order.open ? "opened" : "shut") + " for " + order.from.alias());
        me.radio(order.open ? Call.CONTROL_OPENS : Call.CONTROL_SHUTS);
    }

    /** Whether this one can work doors now. */
    private boolean works() { return me.isAlive() && there() && computer() != null && !me.mind.sees(); }

    private static @Nullable Guard of(Guard from) {
        return from.comrades().stream().filter(other -> other.mind.control().works()).min(Comparator.comparingDouble(other -> other.distanceToSqr(from))).orElse(null);
    }

    /** Asks the one at the desk over the radio to open or shut a door. Returns false if nobody answers. */
    boolean ask(Ways.Gate gate, boolean open) {
        if (!me.radio() || gate.switches().isEmpty()) return false;
        Guard operator = of(me);
        if (operator == null || operator == me) return false;
        me.radio(open ? Call.ASK_OPEN : Call.ASK_SHUT);
        operator.mind.control().order(gate, open, me);
        return true;
    }

    private void order(Ways.Gate gate, boolean open, Guard from) {
        if (orders.stream().anyMatch(order -> order.gate.mover().equals(gate.mover()) && order.open == open)) return;
        orders.add(new Order(gate, open, from, now()));
        works = Math.max(works, now() + HEARS + WORKS);
        me.reply(Call.CONTROL_COPY);
    }

    /** Someone called in an intruder. The one at the desk shuts the door behind them, if none of their own people are there. */
    void intruder(Guard from, Vec3 where) {
        if (!works()) return;
        computer().order("if [ -e /usr/bin/alarm ]; then alarm; else log " + me.alias() + ": " + from.alias() + " reports contact; fi");
        if (!shut.isEmpty()) return;
        Ways.gates(level(), where, FAR).stream().filter(gate -> !gate.shut() && !gate.moving() && !gate.switches().isEmpty()).filter(gate -> {
            Vec3 at = gate.middle();
            if (Math.abs(at.y - where.y) > LEVEL || at.distanceTo(where) < 3 || at.distanceTo(from.position()) < where.distanceTo(from.position()) + 2) return false;
            return me.comrades().stream().noneMatch(other -> other.position().distanceTo(at) < MATES);
        }).findFirst().ifPresent(gate -> order(gate, false, from));
    }

    /** It is over, and what was shut opens again. */
    void over() {
        if (shut.isEmpty()) return;
        for (Ways.Gate gate : Ways.gates(level(), me.position(), 2 * PART)) if (gate.shut() && shut.contains(gate.mover())) order(gate, true, me);
        shut.clear();
    }

    /** Whether they stay at the desk although there is a fight, because it is not here. */
    boolean stays(Vec3 enemy) { return works() && enemy.distanceTo(me.position()) > CLOSE; }
}
