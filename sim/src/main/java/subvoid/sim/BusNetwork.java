package subvoid.sim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Frame;
import subvoid.api.Join;
import subvoid.api.Machine;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;
import subvoid.api.Side;
import subvoid.api.Wire;

/**
 * Every loaded machine and wire in one world. A wire whose machine is missing or unloaded does nothing until it returns.
 *
 * <p>Machines may change the network while it ticks. The change takes effect on the next tick, and frames still waiting on
 * a data network are lost.
 */
public final class BusNetwork {
    private record Terminal(Machine machine, Port port) {}

    private record Edge(int a, int b, long capacity, double ratio) {}

    /** Ports that are connected to each other, and how. */
    private static final class Group {
        final Bus bus;
        final List<Terminal> terminals = new ArrayList<>();
        final List<Edge> edges = new ArrayList<>();
        PowerSpec[] lastPower;
        PowerResult[] power;
        RotationSpec[] lastRotation;
        RotationResult[] rotation;
        DataRouter data;

        Group(Bus bus) { this.bus = bus; }
    }

    private final Map<BlockKey, Machine> machines = new LinkedHashMap<>();
    private final Map<UUID, Wire> wires = new LinkedHashMap<>();
    private final Map<UUID, Integer> wireUses = new HashMap<>();
    private List<Machine> ticking = List.of();
    private List<Group> groups = List.of();
    private Map<PortKey, int[]> places = Map.of();
    private Map<Machine, BlockKey> positions = Map.of();
    private boolean changed;

    public void add(BlockKey at, Machine machine) {
        machines.put(at, machine);
        changed = true;
    }

    /** Removes a machine, unless another has already replaced it. */
    public void remove(BlockKey at, Machine machine) { changed |= machines.remove(at, machine); }

    public Machine machine(BlockKey at) { return machines.get(at); }

    /** Adds a wire. Each chunk that holds part of a wire adds it once, and it stays until each has removed it. */
    public void add(Wire wire) {
        changed |= wires.putIfAbsent(wire.id(), wire) == null;
        wireUses.merge(wire.id(), 1, Integer::sum);
    }

    public void remove(UUID wire) {
        Integer uses = wireUses.computeIfPresent(wire, (id, count) -> count > 1 ? count - 1 : null);
        if (uses == null) changed |= wires.remove(wire) != null;
    }

    public Collection<Wire> wires() { return List.copyOf(wires.values()); }

    public void tick() {
        if (changed) rebuild();
        List<Group> current = groups;
        for (Group g : current) if (g.bus == Bus.DATA) g.data.tick((node, frame) -> {
            Terminal t = g.terminals.get(node);
            t.machine.receive(t.port.name(), frame);
        });
        for (Machine machine : ticking) {
            BlockKey at = positions.get(machine);
            machine.control((port, frame) -> send(new PortKey(at, port), frame));
        }
        for (Group g : current) if (g.bus == Bus.POWER) tickPower(g);
        for (Group g : current) if (g.bus == Bus.ROTATION) tickRotation(g);
    }

    private void send(PortKey from, Frame frame) {
        int[] place = places.get(from);
        if (place != null && groups.get(place[0]).bus == Bus.DATA) groups.get(place[0]).data.send(place[1], frame);
    }

    private static void tickPower(Group g) {
        PowerSpec[] specs = g.terminals.stream().map(t -> t.machine.power(t.port.name())).toArray(PowerSpec[]::new);
        if (!Arrays.equals(specs, g.lastPower)) {
            g.power = PowerSolver.solve(specs, g.edges.stream().map(e -> new PowerSolver.Link(e.a, e.b, e.capacity)).toList());
            g.lastPower = specs;
        }
        for (int i = 0; i < specs.length; i++) g.terminals.get(i).machine.powered(g.terminals.get(i).port.name(), g.power[i]);
    }

    private static void tickRotation(Group g) {
        RotationSpec[] specs = g.terminals.stream().map(t -> t.machine.rotation(t.port.name())).toArray(RotationSpec[]::new);
        if (!Arrays.equals(specs, g.lastRotation)) {
            g.rotation = RotationSolver.solve(specs, g.edges.stream().map(e -> new RotationSolver.Link(e.a, e.b, e.ratio)).toList());
            g.lastRotation = specs;
        }
        for (int i = 0; i < specs.length; i++) g.terminals.get(i).machine.rotated(g.terminals.get(i).port.name(), g.rotation[i]);
    }

    private void rebuild() {
        changed = false;
        List<PortKey> keys = new ArrayList<>();
        List<Terminal> terminals = new ArrayList<>();
        Map<PortKey, Integer> index = new HashMap<>();
        positions = new IdentityHashMap<>();
        machines.forEach((at, machine) -> {
            positions.put(machine, at);
            for (Port port : machine.ports()) {
                PortKey key = new PortKey(at, port.name());
                index.put(key, keys.size());
                keys.add(key);
                terminals.add(new Terminal(machine, port));
            }
        });
        ticking = List.copyOf(machines.values());

        List<Edge> edges = new ArrayList<>();
        machines.forEach((at, machine) -> {
            for (Join join : machine.joins())
                edges.add(new Edge(index.get(new PortKey(at, join.a())), index.get(new PortKey(at, join.b())), Long.MAX_VALUE / 4, join.ratio()));
        });
        for (Wire wire : wires.values()) {
            Integer a = index.get(wire.a()), b = index.get(wire.b());
            if (a != null && b != null && terminals.get(a).port.fits(terminals.get(b).port)) edges.add(new Edge(a, b, wire.capacity(), 1));
        }
        addContacts(keys, terminals, edges);

        int[] parent = new int[keys.size()];
        Arrays.setAll(parent, i -> i);
        for (Edge edge : edges) parent[root(parent, edge.a)] = root(parent, edge.b);
        Map<Integer, Integer> numbers = new HashMap<>();
        List<Group> built = new ArrayList<>();
        Map<PortKey, int[]> placed = new HashMap<>();
        for (int i = 0; i < parent.length; i++) {
            Bus bus = terminals.get(i).port.bus();
            int number = numbers.computeIfAbsent(root(parent, i), r -> {
                built.add(new Group(bus));
                return built.size() - 1;
            });
            Group group = built.get(number);
            placed.put(keys.get(i), new int[] {number, group.terminals.size()});
            group.terminals.add(terminals.get(i));
        }
        for (Edge edge : edges) {
            int[] a = placed.get(keys.get(edge.a)), b = placed.get(keys.get(edge.b));
            built.get(a[0]).edges.add(new Edge(a[1], b[1], edge.capacity, edge.ratio));
        }
        for (Group group : built) if (group.bus == Bus.DATA) group.data = new DataRouter(
                group.terminals.stream().map(t -> t.machine.address()).toArray(String[]::new),
                group.edges.stream().map(e -> new DataRouter.Link(e.a, e.b, e.capacity)).toList());
        groups = built;
        places = placed;
    }

    private static int root(int[] parent, int i) {
        while (parent[i] != i) i = parent[i] = parent[parent[i]];
        return i;
    }

    private record Face(BlockKey block, Side side) {}

    /** Joins shafts that touch: rotation ports on two faces that meet. A face holds one shaft, at its centre. */
    private static void addContacts(List<PortKey> keys, List<Terminal> terminals, List<Edge> edges) {
        Map<Face, Integer> shafts = new HashMap<>();
        for (int i = 0; i < keys.size(); i++) {
            Port port = terminals.get(i).port;
            if (port.bus() != Bus.ROTATION) continue;
            BlockKey block = keys.get(i).block();
            Integer other = shafts.get(new Face(block.next(port.side()), port.side().opposite()));
            if (other != null) edges.add(new Edge(other, i, 0, 1));
            shafts.put(new Face(block, port.side()), i);
        }
    }
}
