package subvoid.sim;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Chain;
import subvoid.api.Frame;
import subvoid.api.Gear;
import subvoid.api.Join;
import subvoid.api.Machine;
import subvoid.api.Pipe;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.Radio;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;
import subvoid.api.Side;
import subvoid.api.Wire;

/**
 * Every loaded machine and wire in one world. A wire whose machine is missing or unloaded does nothing until it returns.
 *
 * <p>Machines may change the network while it ticks. The change takes effect on the next tick. Frames still waiting on a data
 * network that changed go on from the machine that sent them, and are lost only if that machine is gone.
 */
public final class BusNetwork {
    /** How long a wire can be overloaded before it burns through. */
    public static final int BURN_TICKS = 100;

    /** How far a shaft that turns once a minute gets in a tick, in degrees. */
    public static final double DEGREES = 360 / 1200.0;

    /** Square shafts, and wheels whose teeth are a multiple of four, look the same after this many degrees. */
    private static final double SQUARE = 90;

    /** How many missed ticks a group makes up for in one tick. */
    private static final int CATCH_UP = 40;

    private record Terminal(Machine machine, Port port, String address) {}

    /**
     * @param wire the wire it stands for, or null if it is a join, a radio link, a chain, or shafts or gears that touch
     * @param teeth whether loose gears turn each other here, side by side or over a chain
     */
    private record Edge(int a, int b, long capacity, double ratio, Wire wire, Join join, boolean teeth) {
        Edge(int a, int b, long capacity, double ratio, Wire wire, Join join) { this(a, b, capacity, ratio, wire, join, false); }
    }

    /** Ports that are connected to each other, and how. */
    private static final class Group {
        final Bus bus;
        final List<Terminal> terminals = new ArrayList<>();
        final List<Edge> edges = new ArrayList<>();
        PowerSpec[] lastPower;
        PowerResult[] power;
        boolean[] overloaded;
        RotationSpec[] lastRotation;
        RotationResult[] rotation;
        double[] meshed, angles;
        DataRouter data;
        PipeRun pipes;

        Group(Bus bus) { this.bus = bus; }

        boolean same(Group other) { return terminals.equals(other.terminals) && edges.equals(other.edges); }
    }

    private final Map<BlockKey, Machine> machines = new LinkedHashMap<>();
    private final Map<UUID, Wire> wires = new LinkedHashMap<>();
    private final Map<UUID, Integer> wireUses = new HashMap<>();
    private List<Machine> ticking = List.of();
    private List<Group> groups = List.of();
    private Map<PortKey, int[]> places = Map.of();
    private Map<Machine, BlockKey> positions = Map.of();
    private final Map<UUID, Integer> heat = new HashMap<>();
    private final List<Wire> burnt = new ArrayList<>();
    private boolean changed;

    public void add(BlockKey at, Machine machine) {
        machines.put(at, machine);
        changed = true;
    }

    /** Removes a machine, unless another has already replaced it. */
    public void remove(BlockKey at, Machine machine) { changed |= machines.remove(at, machine); }

    public Machine machine(BlockKey at) { return machines.get(at); }

    public Collection<Machine> machines() { return List.copyOf(machines.values()); }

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

    /** Wires that have carried too much for too long since the last call. They keep working until something removes them. */
    public List<Wire> takeBurnt() {
        List<Wire> taken = List.copyOf(burnt);
        burnt.clear();
        return taken;
    }

    /** The machines at the other ends of the wires on this block, by the port that each wire comes from. */
    public Map<String, List<BlockKey>> plugged(BlockKey at) {
        Map<String, List<BlockKey>> found = new HashMap<>();
        for (Wire wire : wires.values()) {
            if (wire.a().block().equals(at)) plug(found, wire.a(), wire.b());
            if (wire.b().block().equals(at)) plug(found, wire.b(), wire.a());
        }
        return found;
    }

    /** A cut wire has an end without a port. */
    private void plug(Map<String, List<BlockKey>> found, PortKey here, PortKey there) { if (!here.port().isEmpty() && !there.port().isEmpty() && machines.containsKey(there.block())) found.computeIfAbsent(here.port(), port -> new ArrayList<>()).add(there.block()); }

    /** Every machine on the same wires as this port, by the last tick. */
    public Set<BlockKey> connected(PortKey port) {
        int[] place = places.get(port);
        Set<BlockKey> found = new LinkedHashSet<>();
        if (place != null) for (Terminal t : groups.get(place[0]).terminals) if (positions.containsKey(t.machine)) found.add(positions.get(t.machine));
        return found;
    }

    public void tick() {
        if (changed) rebuild();
        List<Group> current = groups.stream().filter(g -> g.terminals.stream().anyMatch(t -> t.machine.awake())).toList();
        for (Group g : current) if (g.bus == Bus.DATA) g.data.tick((node, frame) -> {
            Terminal t = g.terminals.get(node);
            t.machine.receive(t.port.name(), frame);
        }, (node, frame) -> {
            Terminal t = g.terminals.get(node);
            t.machine.overhear(t.port.name(), frame);
        }, (node, address) -> g.terminals.get(node).machine.reaches(address));
        for (Machine machine : ticking) {
            if (!machine.awake()) continue;
            BlockKey at = positions.get(machine);
            machine.control((port, frame) -> send(new PortKey(at, port), frame));
        }
        for (Group g : current) if (g.bus.fluid()) tickFluid(g);
        for (Group g : current) if (g.bus == Bus.POWER) tickPower(g);
        for (Group g : current) if (g.bus == Bus.ROTATION) tickRotation(g);
    }

    private void send(PortKey from, Frame frame) {
        int[] place = places.get(from);
        if (place != null && groups.get(place[0]).bus == Bus.DATA) groups.get(place[0]).data.send(place[1], frame);
    }

    /** Runs a group's power, and then again a few times if some of it was unloaded and still has time to make up for. */
    private void tickPower(Group g) {
        solvePower(g);
        for (int i = 0; i < g.overloaded.length; i++) {
            Edge edge = g.edges.get(i);
            if (edge.join != null && g.overloaded[i]) g.terminals.get(edge.a).machine.overloaded(edge.join);
            if (edge.wire != null) warm(edge.wire, g.overloaded[i]);
        }
        int owed = 0;
        for (Terminal t : g.terminals) owed = Math.max(owed, t.machine.owed());
        if (owed == 0) return;
        int steps = Math.min(owed, CATCH_UP);
        for (int i = 0; i < steps; i++) solvePower(g);
        for (Terminal t : g.terminals) if (t.machine.owed() > 0) t.machine.repaid(steps);
    }

    private static void solvePower(Group g) {
        PowerSpec[] specs = g.terminals.stream().map(t -> t.machine.power(t.port.name())).toArray(PowerSpec[]::new);
        if (!Arrays.equals(specs, g.lastPower)) {
            PowerSolver.Solution solution = PowerSolver.solve(specs, g.edges.stream().map(e -> new PowerSolver.Link(e.a, e.b, e.capacity)).toList());
            g.power = solution.results();
            g.overloaded = solution.overloaded();
            g.lastPower = specs;
        }
        for (int i = 0; i < specs.length; i++) g.terminals.get(i).machine.powered(g.terminals.get(i).port.name(), g.power[i]);
    }

    private static void tickFluid(Group g) {
        PowerSpec[] specs = new PowerSpec[g.pipes.places().length];
        boolean pressed = false;
        for (int i = 0; i < specs.length; i++) {
            Terminal t = g.terminals.get(g.pipes.places()[i]);
            Pipe pipe = t.machine.pipe(g.bus);
            specs[i] = pipe != null && !pipe.holds() ? PowerSpec.NONE : t.machine.flow(t.port.name());
            pressed |= specs[i].pressed() && specs[i].demand() > 0;
        }
        if (pressed) for (int i = 0; i < specs.length; i++) if (!specs[i].pressed()) specs[i] = new PowerSpec(0, specs[i].demand(), specs[i].priority(), 0, specs[i].charge());
        if (!Arrays.equals(specs, g.lastPower)) {
            g.power = PowerSolver.solve(specs, g.pipes.links()).results();
            g.lastPower = specs;
        }
        for (int i = 0; i < specs.length; i++) {
            Terminal t = g.terminals.get(g.pipes.places()[i]);
            t.machine.flowed(t.port.name(), g.power[i]);
        }
    }

    private void warm(Wire wire, boolean overloaded) {
        int now = overloaded ? heat.merge(wire.id(), 1, Integer::sum)
                : Optional.ofNullable(heat.computeIfPresent(wire.id(), (id, h) -> h > 1 ? h - 1 : null)).orElse(0);
        if (now < BURN_TICKS) return;
        heat.remove(wire.id());
        burnt.add(wire);
    }

    private static void tickRotation(Group g) {
        RotationSpec[] specs = g.terminals.stream().map(t -> t.machine.rotation(t.port.name())).toArray(RotationSpec[]::new);
        if (!Arrays.equals(specs, g.lastRotation)) {
            RotationSolver.Solution solution = RotationSolver.solve(specs, g.edges.stream().map(e -> new RotationSolver.Link(e.a, e.b, e.ratio)).toList());
            double[] entering = new double[specs.length];
            g.meshed = new double[specs.length];
            for (int i = 0; i < g.edges.size(); i++) {
                Edge edge = g.edges.get(i);
                if (edge.join != null) continue;
                double torque = solution.torques()[i], there = torque / Math.abs(edge.ratio);
                entering[edge.a] -= torque;
                entering[edge.b] += there;
                if (!edge.teeth) continue;
                g.meshed[edge.a] = Math.max(g.meshed[edge.a], Math.abs(torque));
                g.meshed[edge.b] = Math.max(g.meshed[edge.b], Math.abs(there));
            }
            g.rotation = solution.results();
            for (int i = 0; i < specs.length; i++) g.rotation[i] = with(g.rotation[i], entering[i]);
            g.lastRotation = specs;
        }
        for (int i = 0; i < specs.length; i++) {
            Terminal t = g.terminals.get(i);
            t.machine.rotated(t.port.name(), g.rotation[i]);
            g.angles[i] += g.rotation[i].rpm() * DEGREES;
            t.machine.turned(t.port.name(), g.rotation[i].rpm(), g.angles[i]);
            if (g.meshed[i] > 0) t.machine.meshed(t.port.name(), g.meshed[i]);
        }
    }

    private static RotationResult with(RotationResult r, double torque) { return new RotationResult(r.rpm(), r.effort(), r.state(), torque, r.hand(), r.stress(), r.capacity()); }

    /**
     * Makes everything in a new group stand so that shafts and teeth fit together. What was there before turns as little as it can.
     *
     * @param known how each port stood before, or NaN if it is new
     */
    private static void align(Group g, double[] known) {
        g.angles = known;
        List<List<Edge>> at = new ArrayList<>();
        for (int i = 0; i < known.length; i++) at.add(new ArrayList<>());
        for (Edge edge : g.edges) {
            at.get(edge.a).add(edge);
            at.get(edge.b).add(edge);
        }
        int start = 0;
        while (start < known.length - 1 && Double.isNaN(known[start])) start++;
        if (Double.isNaN(known[start])) known[start] = 0;
        boolean[] done = new boolean[known.length];
        done[start] = true;
        ArrayDeque<Integer> open = new ArrayDeque<>(List.of(start));
        while (!open.isEmpty()) {
            int from = open.poll();
            for (Edge edge : at.get(from)) {
                int to = edge.a == from ? edge.b : edge.a;
                if (done[to]) continue;
                done[to] = true;
                open.add(to);
                double fits = edge.a == from ? known[from] * edge.ratio : known[from] / edge.ratio;
                if (Double.isNaN(known[to])) known[to] = fits;
                else if (edge.join == null || !edge.join.loose()) known[to] += Math.IEEEremainder(fits - known[to], SQUARE);
            }
        }
    }

    private void rebuild() {
        changed = false;
        List<PortKey> keys = new ArrayList<>();
        List<Terminal> terminals = new ArrayList<>();
        Set<Integer> inner = new HashSet<>();
        Map<PortKey, Integer> index = new HashMap<>();
        positions = new IdentityHashMap<>();
        machines.forEach((at, machine) -> {
            positions.put(machine, at);
            Set<Bus> piped = EnumSet.noneOf(Bus.class);
            for (Port port : Stream.concat(machine.ports().stream(), machine.inner().stream()).toList()) {
                // All these are one place, which has the name of the first.
                if (port.bus().fluid() && machine.pipe(port.bus()) != null && !piped.add(port.bus())) continue;
                PortKey key = new PortKey(at, port.name());
                index.put(key, keys.size());
                if (machine.inner().contains(port)) inner.add(keys.size());
                keys.add(key);
                terminals.add(new Terminal(machine, port, machine.address()));
            }
        });
        ticking = List.copyOf(machines.values());

        List<Edge> edges = new ArrayList<>();
        machines.forEach((at, machine) -> {
            for (Join join : machine.joins())
                edges.add(new Edge(index.get(new PortKey(at, join.a())), index.get(new PortKey(at, join.b())), join.capacity(), join.ratio(), null, join));
        });
        for (Wire wire : wires.values()) {
            Integer a = index.get(wire.a()), b = index.get(wire.b());
            if (a != null && b != null && terminals.get(a).port.fits(terminals.get(b).port)) edges.add(new Edge(a, b, wire.capacity(), 1, wire, null));
        }
        addContacts(keys, terminals, inner, edges);
        addPipes(index, edges);
        addChains(index, terminals, edges);
        addRadio(keys, terminals, edges);

        int[] parent = new int[keys.size()];
        Arrays.setAll(parent, i -> i);
        for (Edge edge : edges) parent[root(parent, edge.a)] = root(parent, edge.b);
        Map<Integer, Integer> numbers = new HashMap<>();
        List<Group> built = new ArrayList<>();
        List<PortKey> firstKeys = new ArrayList<>();
        Map<PortKey, int[]> placed = new HashMap<>();
        for (int i = 0; i < parent.length; i++) {
            Bus bus = terminals.get(i).port.bus();
            int number = numbers.computeIfAbsent(root(parent, i), r -> {
                built.add(new Group(bus));
                return built.size() - 1;
            });
            Group group = built.get(number);
            if (group.terminals.isEmpty()) firstKeys.add(keys.get(i));
            placed.put(keys.get(i), new int[] {number, group.terminals.size()});
            group.terminals.add(terminals.get(i));
        }
        for (Edge edge : edges) {
            int[] a = placed.get(keys.get(edge.a)), b = placed.get(keys.get(edge.b));
            built.get(a[0]).edges.add(new Edge(a[1], b[1], edge.capacity, edge.ratio, edge.wire, edge.join, edge.teeth));
        }
        // A group that did not change goes on as it was, so one breaker does not lose messages all over the world.
        for (int i = 0; i < built.size(); i++) {
            int[] before = places.get(firstKeys.get(i));
            if (before != null && groups.get(before[0]).same(built.get(i))) built.set(i, groups.get(before[0]));
        }
        for (Group group : built) if (group.bus.fluid() && group.pipes == null) group.pipes = PipeRun.of(group.terminals.stream().map(t -> t.machine.pipe(group.bus) != null && !t.machine.pipe(group.bus).holds()).toList(),
                group.edges.stream().map(e -> new PowerSolver.Link(e.a, e.b, e.capacity)).toList());
        for (Group group : built) if (group.bus == Bus.DATA && group.data == null) group.data = new DataRouter(
                group.terminals.stream().map(Terminal::address).toArray(String[]::new),
                group.edges.stream().map(e -> new DataRouter.Link(e.a, e.b, e.capacity, e.join != null)).toList());
        places.forEach((key, at) -> {
            Group old = groups.get(at[0]);
            int[] now = placed.get(key);
            if (old.bus != Bus.DATA || now == null || built.get(now[0]) == old) return;
            for (Frame frame : old.data.takeFrom(at[1])) built.get(now[0]).data.send(now[1], frame);
        });
        Map<Group, double[]> known = new IdentityHashMap<>();
        for (Group group : built) if (group.bus == Bus.ROTATION && group.angles == null) known.put(group, group.terminals.stream().mapToDouble(t -> Double.NaN).toArray());
        places.forEach((key, at) -> {
            Group old = groups.get(at[0]);
            int[] now = placed.get(key);
            double[] angles = now == null ? null : known.get(built.get(now[0]));
            if (angles != null && old.bus == Bus.ROTATION) angles[now[1]] = old.angles[at[1]];
        });
        known.forEach(BusNetwork::align);
        groups = built;
        places = placed;
    }

    private static int root(int[] parent, int i) {
        while (parent[i] != i) i = parent[i] = parent[parent[i]];
        return i;
    }

    /** Links every pair of radios that can hear each other. A machine's radio belongs to its first data port. */
    private static void addRadio(List<PortKey> keys, List<Terminal> terminals, List<Edge> edges) {
        List<Integer> radios = new ArrayList<>();
        Set<Machine> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i = 0; i < keys.size(); i++) {
            Terminal t = terminals.get(i);
            if (t.port.bus() != Bus.DATA || t.machine.radio() == null || !seen.add(t.machine)) continue;
            Radio mine = t.machine.radio();
            BlockKey at = keys.get(i).block();
            for (int j : radios) {
                Radio other = terminals.get(j).machine.radio();
                BlockKey d = keys.get(j).block().minus(at);
                double range = Math.min(mine.range(), other.range());
                if (mine.fits(other) && (double) d.x() * d.x() + (double) d.y() * d.y() + (double) d.z() * d.z() <= range * range)
                    edges.add(new Edge(j, i, Radio.BANDWIDTH, 1, null, null));
            }
            radios.add(i);
        }
    }

    private record Face(BlockKey block, Side side) {}

    /** Joins shafts that touch: rotation ports on two faces that meet. A face holds one shaft, at its centre. Cogwheels beside each other or at a diagonal mesh if their shafts are parallel. */
    private static void addContacts(List<PortKey> keys, List<Terminal> terminals, Set<Integer> inner, List<Edge> edges) {
        Map<Face, Integer> shafts = new HashMap<>();
        for (int i = 0; i < keys.size(); i++) {
            Port port = terminals.get(i).port;
            if (port.bus() != Bus.ROTATION || inner.contains(i)) continue;
            BlockKey block = keys.get(i).block();
            Integer other = shafts.get(new Face(block.next(port.side()), port.side().opposite()));
            if (other != null) edges.add(new Edge(other, i, 0, 1, null, null));
            shafts.put(new Face(block, port.side()), i);
        }
        Map<BlockKey, Integer> gears = new HashMap<>();
        for (int i = 0; i < keys.size(); i++) if (terminals.get(i).port.bus() == Bus.ROTATION && terminals.get(i).machine.teeth() > 0) gears.putIfAbsent(keys.get(i).block(), i);
        gears.forEach((at, i) -> {
            for (BlockKey way : Gear.REACH) {
                Integer other = gears.get(at.plus(way));
                if (other == null || !across(terminals.get(i).port, way) || !across(terminals.get(other).port, way) || !along(terminals.get(other).port, terminals.get(i).port.side())) continue;
                int mine = terminals.get(i).machine.teeth(), theirs = terminals.get(other).machine.teeth();
                if (mine + theirs == Gear.between(way)) edges.add(new Edge(i, other, 0, -(double) mine / theirs, null, null, true));
            }
        });
    }

    private record Opening(BlockKey block, Side side, Bus bus) {}

    private record Mouth(int terminal, long capacity) {}

    /** Joins ports for water or steam that touch. */
    private void addPipes(Map<PortKey, Integer> index, List<Edge> edges) {
        Map<Opening, Mouth> open = new HashMap<>();
        machines.forEach((at, machine) -> {
            Map<Bus, Integer> places = new EnumMap<>(Bus.class);
            for (Port port : machine.ports()) {
                if (!port.bus().fluid()) continue;
                Pipe pipe = machine.pipe(port.bus());
                int place = pipe == null ? index.get(new PortKey(at, port.name())) : places.computeIfAbsent(port.bus(), bus -> index.get(new PortKey(at, port.name())));
                if (pipe != null && pipe.shut().contains(port.side())) continue;
                Mouth here = new Mouth(place, pipe == null ? Pipe.WIDE : pipe.capacity()), there = open.get(new Opening(at.next(port.side()), port.side().opposite(), port.bus()));
                if (there != null) edges.add(new Edge(there.terminal, here.terminal, Math.min(here.capacity, there.capacity), 1, null, null));
                open.put(new Opening(at, port.side(), port.bus()), here);
            }
        });
    }

    private record Wheel(BlockKey block, int number) {}

    /** Ties wheels together that chains run on, if both ends agree. */
    private void addChains(Map<PortKey, Integer> index, List<Terminal> terminals, List<Edge> edges) {
        Map<Wheel, Chain.Link> links = new HashMap<>();
        machines.forEach((at, machine) -> {
            for (Chain.Link link : machine.links()) {
                BlockKey there = at.plus(link.way());
                Chain.Link other = links.get(new Wheel(there, link.to()));
                links.put(new Wheel(at, link.wheel()), link);
                if (other == null || other.to() != link.wheel() || !there.plus(other.way()).equals(at)) continue;
                int a = index.get(new PortKey(at, link.port())), b = index.get(new PortKey(there, other.port()));
                if (Chain.fits(terminals.get(a).port.side(), link.way()) && along(terminals.get(b).port, terminals.get(a).port.side())) edges.add(new Edge(a, b, 0, (double) link.teeth() / other.teeth(), null, null, true));
            }
        });
    }

    /** Whether this way is square to the shaft of a port. */
    private static boolean across(Port port, BlockKey way) { return port.side().dx * way.x() + port.side().dy * way.y() + port.side().dz * way.z() == 0; }

    private static boolean along(Port port, Side side) { return port.side() == side || port.side() == side.opposite(); }
}
