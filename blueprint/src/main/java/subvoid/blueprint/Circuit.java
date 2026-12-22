package subvoid.blueprint;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Flow;
import subvoid.api.Join;
import subvoid.api.Port;
import subvoid.api.PortKey;

/**
 * Works out which machines will run when the game loads a site. It follows connections only. It does not add up watts, so a
 * machine it calls running can still be short of power.
 */
public final class Circuit {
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
            for (Join join : state.joins()) unite(new PortKey(at, join.a()), new PortKey(at, join.b()));
        });
        machines.forEach((at, state) -> {
            for (Port port : state.ports()) {
                PortKey other = port.bus() == Bus.ROTATION ? shafts.get(List.of(at.next(port.side()), port.side().opposite())) : null;
                if (other != null) unite(new PortKey(at, port.name()), other);
            }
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
