package subvoid.blueprint;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Chain;
import subvoid.api.CornerShafts;
import subvoid.api.Flow;
import subvoid.api.Gear;
import subvoid.api.GearTrain;
import subvoid.api.Join;
import subvoid.api.NineShafts;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.Side;

/**
 * Works out which machines will run when the game loads a site. It follows connections only. It does not add up watts, so a
 * machine it calls running can still be short of power.
 */
public final class Circuit {
    /** Settings of gearboxes that people fill, and of a shaft. */
    static final String GEARS = "gears", GEAR = "gear", CHAIN = "chain";

    private record Terminal(BlockKey at, Catalog.State state, Port port) {}

    private final Map<PortKey, PortKey> parents = new HashMap<>();
    private final Map<BlockKey, Catalog.State> machines = new LinkedHashMap<>();
    private final Set<BlockKey> running = new HashSet<>(), switchedOff = new HashSet<>();
    /** Groups of connected ports that something could feed, even if it is off. */
    private final Set<PortKey> fed = new HashSet<>();

    public Circuit(Site site, Catalog catalog) {
        Area.of(site.size()).each(at -> {
            BlockRef ref = site.get(at);
            Catalog.State state = ref == null ? null : catalog.state(ref);
            if (state != null && !state.ports().isEmpty()) machines.put(at, state);
        });
        Map<List<Object>, PortKey> shafts = new HashMap<>();
        machines.forEach((at, state) -> {
            for (Port port : state.ports()) {
                PortKey key = new PortKey(at, port.name());
                parents.put(key, key);
                if (port.bus() == Bus.ROTATION) shafts.put(List.of(at, port.side()), key);
            }
            for (Join join : joins(state, site.settings(at))) unite(new PortKey(at, join.a()), new PortKey(at, join.b()));
        });
        machines.forEach((at, state) -> {
            for (Port port : state.ports()) {
                PortKey other = port.bus() == Bus.ROTATION ? shafts.get(List.of(at.next(port.side()), port.side().opposite())) : null;
                if (other != null) unite(new PortKey(at, port.name()), other);
            }
            for (BlockKey way : Gear.REACH) if (mesh(site, at, way) == Gear.between(way)) unite(new PortKey(at, "a"), new PortKey(at.plus(way), "a"));
            if (site.settings(at).containsKey(CHAIN) && chainFault(site, at).isEmpty()) unite(new PortKey(at, "a"), new PortKey(at.plus(Chain.parse(site.settings(at).get(CHAIN))), "a"));
        });
        SiteSpace space = new SiteSpace(site, catalog, List.of());
        for (SiteWire wire : site.wires()) if (space.fault(wire) == null) unite(wire.a(), wire.b());

        Set<PortKey> off = new HashSet<>(), live = new HashSet<>();
        Set<List<Object>> aimed = new HashSet<>();
        each((t, group) -> {
            if (!feeds(site, t)) return;
            fed.add(group);
            if (t.port.bus() == Bus.DATA && "false".equals(t.state.ref().get(BlockRef.ACTIVE))) {
                // A switch works every machine it reaches, unless it is aimed at one by name.
                String target = site.settings(t.at).get("target");
                if (target == null) off.add(group);
                else aimed.add(List.of(group, target));
            }
        });
        each((t, group) -> { if (t.port.bus() == Bus.DATA && t.port.flow() == Flow.IN
                && (off.contains(group) || aimed.contains(List.of(group, site.settings(t.at).getOrDefault("name", ""))))) switchedOff.add(t.at); });
        for (int before = -1; before != running.size(); ) {
            before = running.size();
            machines.forEach((at, state) -> { if (runs(at, state, live)) running.add(at); });
            each((t, group) -> { if (t.port.bus() != Bus.DATA && feeds(site, t) && running.contains(t.at)) live.add(group); });
        }
    }

    /** The gears in a gearbox decide what its shafts do. */
    private static List<Join> joins(Catalog.State state, Map<String, String> settings) {
        if (!settings.containsKey(GEARS)) return state.joins();
        try {
            Gear[] gears = layout(state.ref(), settings.get(GEARS)).gears();
            return (corner(state.ref()) ? CornerShafts.train(gears, CornerShafts.SIDES.stream().map(side -> state.port(side).side()).toList()) : NineShafts.train(gears)).joins();
        } catch (IllegalArgumentException e) {
            return state.joins();
        }
    }

    private static boolean corner(BlockRef ref) { return ref.id().equals("subvoid:corner_gearbox"); }

    /**
     * What is in a gearbox.
     *
     * @throws IllegalArgumentException if a gear does not exist or does not fit
     */
    static GearTrain.Layout layout(BlockRef ref, String gears) { return corner(ref) ? CornerShafts.parse(gears) : NineShafts.parse(gears); }

    /** Teeth of the cogwheels on this shaft and on the parallel one over there, together. 0 if there are no two such cogwheels. */
    static int mesh(Site site, BlockKey at, BlockKey way) {
        BlockKey other = at.plus(way);
        BlockRef here = site.get(at), there = site.contains(other) ? site.get(other) : null;
        String a = site.settings(at).get(GEAR), b = site.settings(other).get(GEAR);
        if (a == null || b == null || here == null || there == null || here.get("axis") == null || !here.get("axis").equals(there.get("axis"))) return 0;
        if ((switch (here.get("axis")) {
            case "x" -> way.x();
            case "y" -> way.y();
            default -> way.z();
        }) != 0) return 0;
        try {
            return Gear.cogwheel(a).size().teeth + Gear.cogwheel(b).size().teeth;
        } catch (IllegalArgumentException e) {
            return 0;
        }
    }

    /** What keeps the chain on this shaft from reaching another one, or nothing. */
    static String chainFault(Site site, BlockKey at) {
        try {
            BlockKey way = Chain.parse(site.settings(at).get(CHAIN)), other = at.plus(way);
            BlockRef here = site.get(at), there = site.contains(other) ? site.get(other) : null;
            if (there == null || !there.id().equals(here.id()) || !here.get("axis").equals(there.get("axis"))) return "There is no parallel shaft at " + SiteEditor.text(other);
            if (site.settings(at).containsKey(GEAR) || site.settings(other).containsKey(GEAR)) return "A shaft holds a cogwheel or a chain, not both";
            return Chain.fits(switch (here.get("axis")) {
                case "x" -> Side.EAST;
                case "y" -> Side.UP;
                default -> Side.SOUTH;
            }, way) ? "" : "The shafts have to be side by side, at most " + Chain.REACH + " blocks apart";
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    /** Whether something comes out of this port. A battery takes and gives, but only gives if it starts with a charge. */
    private static boolean feeds(Site site, Terminal t) { return t.port.flow() == Flow.OUT || t.port.bus() == Bus.POWER && !site.settings(t.at).getOrDefault("charge", "0").equals("0"); }

    /** Whether this machine will be working. */
    public boolean running(BlockKey at) { return running.contains(at); }

    /** Whether a switch that is off controls this machine. */
    public boolean switchedOff(BlockKey at) { return switchedOff.contains(at); }

    /** Whether anything that is on or off could feed this port. */
    public boolean fed(PortKey port) { return fed.contains(root(port)); }

    private boolean runs(BlockKey at, Catalog.State state, Set<PortKey> live) {
        if (switchedOff.contains(at)) return false;
        boolean needs = false;
        for (Port port : state.ports()) {
            if (port.bus() == Bus.DATA || port.flow() != Flow.IN) continue;
            needs = true;
            if (!live.contains(root(new PortKey(at, port.name())))) return false;
        }
        return needs || !"false".equals(state.ref().get(BlockRef.ACTIVE));
    }

    private interface Visit {
        void at(Terminal terminal, PortKey group);
    }

    private void each(Visit visit) {
        machines.forEach((at, state) -> { for (Port port : state.ports()) visit.at(new Terminal(at, state, port), root(new PortKey(at, port.name()))); });
    }

    private void unite(PortKey a, PortKey b) { parents.put(root(a), root(b)); }

    private PortKey root(PortKey key) {
        while (!parents.get(key).equals(key)) key = parents.get(key);
        return key;
    }
}
