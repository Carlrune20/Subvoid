package subvoid.mod.places;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Cell;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.Wire;
import subvoid.blueprint.WireRouter;
import subvoid.mod.content.MachineBlock;

/** Runs the wires from one piece of a building to the next. They find their way like those that people lay, along walls and through the gaps that the pieces have for them. */
final class Joiner implements WireRouter.Space {
    private static final Logger LOG = LoggerFactory.getLogger(Joiner.class);
    private static final String POWER_WIRE = "subvoid:red_wire", DATA_WIRE = "subvoid:data_wire";
    /** Places that it looks at for each part of a way. Halls are big, and it looks once for a building, not while someone holds a wire. */
    private static final int EFFORT = 400_000;
    private static final long POWER_CAPACITY = 2_000_000, DATA_CAPACITY = 256;

    private final BlockKey size;
    private final Map<BlockKey, BlockState> blocks = new HashMap<>();
    private final Map<BlockState, List<AABB>> shapes = new HashMap<>();
    private final Set<Cell> taken = new HashSet<>(), ports = new HashSet<>();

    /** There is no world yet that the states could turn in. */
    @SuppressWarnings("deprecation")
    private Joiner(Plan plan) {
        size = plan.size();
        for (Plan.Spot spot : plan.spots()) {
            Part part = Part.get(spot.part());
            Rotation rotation = Rotation.values()[spot.quarters()];
            part.states().forEach((at, state) -> blocks.put(spot.in(at), state.rotate(rotation)));
            for (Wire wire : part.wires()) wire.cells().forEach(cell -> taken.add(cell.turned(spot.quarters()).plus(spot.at())));
        }
    }

    /** The wires between the pieces, in the building before it turns. */
    static List<Wire> join(Plan plan, RandomSource random) {
        Joiner joiner = new Joiner(plan);
        List<Wire> wires = new ArrayList<>();
        for (Plan.Joint joint : plan.joints()) {
            Plan.Spot a = plan.spots().get(joint.a()), b = plan.spots().get(joint.b());
            List<BlockKey> gaps = Part.get(a.part()).gaps().stream().filter(gap -> gap.name().equals(joint.side())).map(gap -> a.in(gap.at())).toList();
            Map<String, BlockKey> from = Part.get(a.part()).links(), to = Part.get(b.part()).links();
            for (String name : from.keySet().stream().filter(to::containsKey).sorted().toList()) {
                Wire wire = joiner.connect(name.equals(Part.POWER) ? Bus.POWER : Bus.DATA, a.in(from.get(name)), b.in(to.get(name)), gaps, random);
                if (wire == null) LOG.warn("No way for the {} wire from {} to {}", name, a.part(), b.part());
                else wires.add(wire);
            }
        }
        return wires;
    }

    private Wire connect(Bus bus, BlockKey a, BlockKey b, List<BlockKey> gaps, RandomSource random) {
        Port from = port(a, bus), to = port(b, bus);
        if (from == null || to == null) return null;
        Cell start = from.cell(a), end = to.cell(b);
        List<List<Cell>> ways = gaps.isEmpty() ? List.of(List.of(start, end))
                : gaps.stream().map(this::through).filter(Objects::nonNull).sorted(Comparator.comparingInt(gap -> start.distance(gap) + gap.distance(end))).map(gap -> List.of(start, gap, end)).toList();
        List<Cell> way = ways.stream().map(stops -> WireRouter.route(this, stops, WireRouter.MAX_LENGTH, EFFORT)).flatMap(Optional::stream).findFirst().orElse(null);
        if (way == null) return null;
        boolean power = bus == Bus.POWER;
        Wire wire = new Wire(new UUID(random.nextLong(), random.nextLong()), power ? POWER_WIRE : DATA_WIRE, bus, new PortKey(a, from.name()), new PortKey(b, to.name()), power ? POWER_CAPACITY : DATA_CAPACITY, way);
        taken.addAll(wire.cells());
        return wire;
    }

    /** A free cell on the ground of a gap, so that wires lie beside each other in it. Null if it is full. */
    private Cell through(BlockKey gap) {
        for (int y = 0; y < Cell.PER_BLOCK; y++) for (int side = 1; side < Cell.PER_BLOCK - 1; side++) {
            // It works for both directions of a gap
            Cell cell = new Cell(side, y, side).plus(gap);
            if (WireRouter.supported(this, cell) && !taken.contains(cell)) return cell;
        }
        return null;
    }

    /** The first port of a machine for this. Its others stay free for their own wires. */
    private Port port(BlockKey at, Bus bus) {
        BlockState state = blocks.get(at);
        if (state == null || !(state.getBlock() instanceof MachineBlock machine)) return null;
        Collection<Port> all = machine.ports(state);
        all.stream().filter(port -> port.bus() != bus).forEach(port -> ports.add(port.cell(at)));
        return all.stream().filter(port -> port.bus() == bus).findFirst().orElse(null);
    }

    @Override
    public boolean solid(Cell cell) {
        BlockState state = blocks.get(cell.block());
        if (state == null || state.isAir()) return false;
        double x = middle(cell.x()), y = middle(cell.y()), z = middle(cell.z());
        return shapes.computeIfAbsent(state, s -> s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs()).stream().anyMatch(box -> box.contains(x, y, z));
    }

    @Override public boolean taken(Cell cell) { return taken.contains(cell); }

    @Override public boolean reserved(Cell cell) { return ports.contains(cell); }

    /** Below and around the building is ground that nobody knows yet. */
    @Override
    public boolean closed(Cell cell) {
        BlockKey at = cell.block();
        return !blocks.containsKey(at) && (at.y() < 1 || at.x() < 0 || at.z() < 0 || at.x() >= size.x() || at.y() >= size.y() || at.z() >= size.z());
    }

    private static double middle(int cell) { return (Math.floorMod(cell, Cell.PER_BLOCK) + 0.5) / Cell.PER_BLOCK; }
}
