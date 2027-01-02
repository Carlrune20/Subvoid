package subvoid.mod.content;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Machine;
import subvoid.api.PortKey;
import subvoid.mod.Convert;
import subvoid.mod.wiring.LevelNetwork;
import subvoid.mod.wiring.Welds;

/** Doors and elevators made of whole blocks, as people without a player see them: what is in the way, and what moves it. */
public final class Ways {
    /** How long a list of them is good for, in ticks, and how close to a door its gearshift is. */
    private static final int KNOWN = 100, LOOKED = 10, MOVES = 200;
    private static final double GEAR = 7;

    /**
     * A sliding door or a blast door.
     *
     * @param mover the drive or the pulley over it
     * @param blocks where its blocks are when it is shut. Empty while it is open or on the move
     * @param switches what opens and shuts it
     * @param automatic whether it opens for everyone who comes close
     */
    public record Gate(BlockPos mover, Set<BlockPos> blocks, boolean shut, boolean moving, List<BlockPos> switches, boolean automatic) {
        /** The middle of the doorway, a little over the floor. */
        public Vec3 middle() {
            if (blocks.isEmpty()) return mover.getCenter();
            AABB all = blocks.stream().map(AABB::new).reduce(AABB::minmax).orElseThrow();
            return new Vec3(all.getCenter().x, all.minY + 1, all.getCenter().z);
        }
    }

    /**
     * An elevator.
     *
     * @param car what its car fills now
     * @param floors the panel of each floor, by the height of the floor
     */
    public record Lift(BlockPos mover, AABB car, boolean moving, Map<Integer, BlockPos> floors) {
        /** The floor its car stands at, or null. */
        public @Nullable Integer floor() {
            int at = (int) Math.floor(car.minY + 0.01);
            return !moving && floors.containsKey(at) ? at : null;
        }
    }

    /** What belongs to a door. This only changes when someone rebuilds it. */
    private record Plan(MachineBlockEntity mover, List<BlockPos> switches, boolean automatic) {}

    private static final class Known {
        private long until = Long.MIN_VALUE;
        private List<Plan> doors = List.of();
        private List<Pulleys.Elevator> lifts = List.of();
        private final Map<BlockPos, Gate> gates = new HashMap<>();
        private final Map<BlockPos, Long> looked = new HashMap<>(), worked = new HashMap<>();
    }

    private static final Map<ServerLevel, Known> ALL = new WeakHashMap<>();

    private Ways() {}

    private static Known known(ServerLevel level) {
        Known known = ALL.computeIfAbsent(level, l -> new Known());
        long now = level.getGameTime();
        if (now < known.until) return known;
        known.until = now + KNOWN;
        LevelNetwork network = LevelNetwork.of(level);
        List<MachineBlockEntity> movers = new ArrayList<>();
        List<Shifting.Gearshift> shifts = new ArrayList<>();
        List<Pulleys.Elevator> lifts = new ArrayList<>();
        for (Machine machine : network.bus.machines()) switch (machine) {
            case Doors.Drive drive -> movers.add(drive);
            case Pulleys.Rope rope -> movers.add(rope);
            case Pulleys.Elevator lift -> lifts.add(lift);
            case Shifting.Gearshift shift -> shifts.add(shift);
            default -> {}
        }
        List<Plan> doors = new ArrayList<>();
        for (MachineBlockEntity mover : movers) {
            List<BlockPos> switches = new ArrayList<>();
            boolean automatic = false;
            for (Shifting.Gearshift shift : shifts) {
                if (!shift.getBlockPos().closerThan(mover.getBlockPos(), GEAR) || movers.stream().anyMatch(other -> other != mover && other.getBlockPos().distSqr(shift.getBlockPos()) < mover.getBlockPos().distSqr(shift.getBlockPos()))) continue;
                for (var key : network.bus.connected(new PortKey(Convert.key(shift.getBlockPos()), "data"))) switch (network.bus.machine(key)) {
                    case Machines.Switch wall -> switches.add(wall.getBlockPos());
                    case Devices.Sensor eye -> automatic |= eye.getBlockPos().closerThan(mover.getBlockPos(), GEAR);
                    case null, default -> {}
                }
            }
            if (automatic || !switches.isEmpty()) doors.add(new Plan(mover, List.copyOf(switches), automatic));
        }
        known.doors = doors;
        known.lifts = lifts;
        known.gates.keySet().retainAll(doors.stream().map(plan -> plan.mover.getBlockPos()).toList());
        known.worked.values().removeIf(at -> now - at > MOVES);
        return known;
    }

    /** Forgets what it knows, for places that have just been built. */
    public static void look(ServerLevel level) { ALL.remove(level); }

    /** All doors within reach, the closest first. */
    public static List<Gate> gates(ServerLevel level, Vec3 center, double reach) {
        Known known = known(level);
        List<Gate> found = new ArrayList<>();
        for (Plan plan : known.doors) {
            BlockPos at = plan.mover.getBlockPos();
            if (plan.mover.isRemoved() || at.distToCenterSqr(center) > reach * reach) continue;
            if (level.getGameTime() - known.looked.getOrDefault(at, Long.MIN_VALUE / 2) >= LOOKED) {
                known.looked.put(at, level.getGameTime());
                Gate gate = look(level, plan);
                if (gate == null) known.gates.remove(at);
                else known.gates.put(at, gate);
            }
            Gate gate = known.gates.get(at);
            if (gate != null) found.add(gate);
        }
        found.sort((a, b) -> Double.compare(a.mover.distToCenterSqr(center), b.mover.distToCenterSqr(center)));
        return found;
    }

    private static @Nullable Gate look(ServerLevel level, Plan plan) {
        BlockPos at = plan.mover.getBlockPos();
        boolean moving, shut;
        BlockPos first;
        if (plan.mover instanceof Doors.Drive drive) {
            moving = drive.moves();
            shut = !moving && drive.state().equals("0");
            first = at.below();
        } else {
            Pulleys.Pulley pulley = (Pulleys.Pulley) plan.mover;
            if (!pulley.hangsOn()) return null;
            moving = pulley.moving();
            first = at.atY(pulley.height() + pulley.rope());
            shut = !moving;
        }
        if (!shut) return new Gate(at, Set.of(), false, moving, plan.switches, plan.automatic);
        Set<BlockPos> blocks = new HashSet<>(Welds.welded(level, first).blocks().stream().map(Convert::pos).toList());
        if (blocks.isEmpty()) return null;
        int wide = span(blocks, Direction.Axis.X), high = span(blocks, Direction.Axis.Y), deep = span(blocks, Direction.Axis.Z);
        // A platform or a cask on a rope is no door.
        if (high < 2 || Math.min(wide, deep) != 1) return null;
        int low = blocks.stream().mapToInt(BlockPos::getY).min().orElseThrow();
        if (plan.mover instanceof Pulleys.Pulley && blocks.stream().noneMatch(block -> block.getY() == low && level.getBlockState(block.below()).isFaceSturdy(level, block.below(), Direction.UP))) return new Gate(at, Set.of(), false, false, plan.switches, plan.automatic);
        return new Gate(at, blocks, true, false, plan.switches, plan.automatic);
    }

    private static int span(Set<BlockPos> blocks, Direction.Axis axis) {
        var all = blocks.stream().mapToInt(block -> block.get(axis)).summaryStatistics();
        return all.getMax() - all.getMin() + 1;
    }

    /**
     * Turns a switch of a door. Two people who come at once do not turn it twice, which would leave it as it was.
     *
     * @param by the switch, or null for whichever it has
     * @return whether it is on its way now
     */
    public static boolean work(ServerLevel level, Gate gate, @Nullable BlockPos by) {
        Known known = known(level);
        long now = level.getGameTime();
        if (now - known.worked.getOrDefault(gate.mover, Long.MIN_VALUE / 2) < MOVES / 2) return true;
        BlockPos at = by != null ? by : gate.switches.stream().findFirst().orElse(null);
        if (at == null || !(level.getBlockEntity(at) instanceof Machines.Switch wall)) return false;
        known.worked.put(gate.mover, now);
        wall.use();
        return true;
    }

    /** All elevators with at least two floors whose shafts are within reach, the closest first. Only those with a turning shaft count. */
    public static List<Lift> lifts(ServerLevel level, Vec3 center, double reach) {
        List<Lift> found = new ArrayList<>();
        for (Pulleys.Elevator lift : known(level).lifts) {
            Vec3 shaft = lift.getBlockPos().getCenter();
            if (lift.isRemoved() || !lift.hangsOn() || Math.hypot(shaft.x - center.x, shaft.z - center.z) > reach || Math.abs(shaft.y - center.y) > Pulleys.MAX_DEPTH || lift.turning().rpm() == 0) continue;
            Map<Integer, BlockPos> floors = new HashMap<>();
            LevelNetwork network = LevelNetwork.of(level);
            for (var key : network.bus.connected(new PortKey(Convert.key(lift.getBlockPos()), "data")))
                if (network.bus.machine(key) instanceof Devices.CallPanel panel && panel.floor() != null) floors.put(panel.floor(), panel.getBlockPos());
            AABB car = lift.car(level);
            if (floors.size() > 1 && car != null) found.add(new Lift(lift.getBlockPos(), car, lift.moving(), floors));
        }
        found.sort((a, b) -> Double.compare(a.mover.distToCenterSqr(center), b.mover.distToCenterSqr(center)));
        return found;
    }

    /** Presses a call panel. */
    public static void call(ServerLevel level, BlockPos panel) { if (level.getBlockEntity(panel) instanceof Devices.CallPanel found) found.use(); }
}
