package subvoid.blueprint;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Cell;
import subvoid.api.Flow;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.Side;
import subvoid.api.Wire;

/** Looks for mistakes in a site. Errors stop an export. Warnings may be intended. */
public final class SiteCheck {
    private static final String PULLEY = "subvoid:rope_pulley";
    /** How far a person can climb up and drop down in one step. */
    private static final int CLIMB = 1, DROP = 3;

    public record Issue(boolean error, String message, BlockKey at) {}

    private SiteCheck() {}

    public static List<Issue> check(Site site, Catalog catalog) {
        List<Issue> issues = new ArrayList<>();
        Set<BlockRef> unknown = new HashSet<>();
        Area.of(site.size()).each(at -> {
            BlockRef ref = site.get(at);
            if (ref != null && catalog.state(ref) == null && unknown.add(ref)) issues.add(new Issue(true, "The mod has no block " + ref, at));
        });
        Set<BlockKey> moving = new HashSet<>(), doors = new HashSet<>();
        checkPulleys(site, moving, doors, issues);
        checkWires(site, catalog, moving, issues);
        checkMachines(site, catalog, issues);
        checkMarkers(site, catalog, issues);
        checkRooms(site, catalog, moving, doors, issues);
        return issues;
    }

    /** Collects every block that hangs on a pulley, and those among them that are part of a door. */
    private static void checkPulleys(Site site, Set<BlockKey> moving, Set<BlockKey> doors, List<Issue> issues) {
        Area.of(site.size()).each(at -> {
            if (site.get(at) == null || !site.get(at).id().equals(PULLEY)) return;
            BlockKey hook = at.next(Side.DOWN);
            while (site.contains(hook) && (site.get(hook) == null || site.get(hook).air())) hook = hook.next(Side.DOWN);
            Set<BlockKey> load = site.glued(hook).blocks();
            String name = "The rope pulley at " + SiteEditor.text(at);
            if (load.isEmpty()) issues.add(new Issue(false, name + " has nothing glued below it to lift", at));
            else if (load.contains(at)) issues.add(new Issue(false, name + " is glued to its own load", at));
            else if (load.size() > Glued.MAX_BLOCKS) issues.add(new Issue(false, name + " can lift at most " + Glued.MAX_BLOCKS + " blocks", at));
            else {
                moving.addAll(load);
                if ("door".equals(site.settings(at).get("mode"))) doors.addAll(load);
            }
        });
    }

    /** How a wire gets in the way of something that moves, or null if it does not. */
    private static String caught(SiteWire wire, SiteSpace space, Set<BlockKey> moving) {
        boolean a = moving.contains(wire.a().block()), b = moving.contains(wire.b().block());
        if (a && b) return null;
        if (a || b) return "ties what hangs on a rope pulley to its surroundings, so it will not move";
        WireRouter.Space without = new WireRouter.Space() {
            @Override public boolean solid(Cell cell) { return !moving.contains(cell.block()) && space.solid(cell); }
            @Override public boolean taken(Cell cell) { return false; }
            @Override public boolean closed(Cell cell) { return space.closed(cell); }
        };
        return Wire.cells(wire.path()).stream().allMatch(cell -> WireRouter.supported(without, cell)) ? null : "is held up by blocks on a rope pulley, which cut it by moving";
    }

    private static void checkWires(Site site, Catalog catalog, Set<BlockKey> moving, List<Issue> issues) {
        SiteSpace space = new SiteSpace(site, catalog, List.of());
        Map<Cell, SiteWire> used = new HashMap<>();
        Set<Set<SiteWire>> crossed = new HashSet<>();
        for (SiteWire wire : site.wires()) {
            String fault = space.fault(wire);
            if (fault != null) issues.add(new Issue(true, "The wire from " + SiteEditor.text(wire.a()) + " to " + SiteEditor.text(wire.b()) + " " + fault, wire.a().block()));
            String caught = fault != null || moving.isEmpty() ? null : caught(wire, space, moving);
            if (caught != null) issues.add(new Issue(false, "The wire from " + SiteEditor.text(wire.a()) + " to " + SiteEditor.text(wire.b()) + " " + caught, wire.a().block()));
            for (Cell cell : Wire.cells(wire.path())) {
                SiteWire other = used.putIfAbsent(cell, wire);
                // Wires on the same port always meet there.
                if (other == null || other == wire || cell.equals(wire.path().getFirst()) || cell.equals(wire.path().getLast())) continue;
                if (cell.equals(other.path().getFirst()) || cell.equals(other.path().getLast())) continue;
                // Wires from one port may run side by side for a while. They carry the same thing.
                if (other.type().equals(wire.type()) && (shares(other, wire.a()) || shares(other, wire.b()))) continue;
                if (crossed.add(Set.of(other, wire))) issues.add(new Issue(false, "Two wires pass through each other at " + SiteEditor.text(cell.block()), cell.block()));
            }
        }
    }

    private static boolean shares(SiteWire wire, PortKey port) { return wire.a().equals(port) || wire.b().equals(port); }

    private static void checkMachines(Site site, Catalog catalog, List<Issue> issues) {
        Circuit circuit = new Circuit(site, catalog);
        Area.of(site.size()).each(at -> {
            BlockRef ref = site.get(at);
            Catalog.State state = ref == null ? null : catalog.state(ref);
            if (state == null || circuit.running(at)) return;
            String name = SiteEditor.name(ref) + " at " + SiteEditor.text(at);
            for (Port port : state.ports()) {
                if (port.bus() == Bus.DATA || port.flow() != Flow.IN || circuit.fed(new PortKey(at, port.name()))) continue;
                issues.add(new Issue(false, "Nothing " + (port.bus() == Bus.POWER ? "powers" : "turns") + " the " + name, at));
                return;
            }
            boolean source = state.ports().stream().anyMatch(p -> p.bus() == Bus.POWER && p.flow() == Flow.OUT);
            if (circuit.switchedOff(at)) issues.add(new Issue(false, "The " + name + " starts switched off", at));
            else if (source) issues.add(new Issue(false, "The " + name + " starts off, so what it feeds does too", at));
        });
    }

    private static void checkMarkers(Site site, Catalog catalog, List<Issue> issues) {
        for (Marker marker : site.markers().values()) {
            BlockRef ref = site.get(marker.at());
            Catalog.State state = ref == null ? null : catalog.state(ref);
            // A network node may sit in its terminal, and loot in its container.
            if (marker.kind() == Marker.Kind.SPAWN && state != null && state.solid(0.5, 0.5, 0.5))
                issues.add(new Issue(true, "Spawn marker " + marker.name() + " is inside a block", marker.at()));
        }
    }

    /** Finds places to stand that nobody can walk to from the edge of the site. */
    private static void checkRooms(Site site, Catalog catalog, Set<BlockKey> moving, Set<BlockKey> doors, List<Issue> issues) {
        Map<BlockRef, Boolean> passable = new HashMap<>();
        java.util.function.Predicate<BlockKey> open = at -> {
            BlockRef ref = site.get(at);
            if (ref == null || ref.air() || doors.contains(at)) return true;
            return passable.computeIfAbsent(ref, r -> catalog.type(r.id()) != null && catalog.type(r.id()).passable());
        };
        Set<BlockKey> spots = new LinkedHashSet<>();
        Area.of(site.size()).each(at -> { if (open.test(at) && open.test(at.next(Side.UP)) && at.y() > 0 && !open.test(at.next(Side.DOWN))) spots.add(at); });

        Map<BlockKey, List<BlockKey>> steps = new HashMap<>();
        for (BlockKey at : spots)
            for (Side side : Side.values()) {
                if (side.dy != 0) continue;
                BlockKey next = at.next(side);
                for (int dy = CLIMB; dy >= -DROP; dy--) {
                    BlockKey to = new BlockKey(next.x(), next.y() + dy, next.z());
                    if (!spots.contains(to)) continue;
                    // Both columns have to be clear up to head height at the higher of the two.
                    if (dy > 0 && !open.test(new BlockKey(at.x(), at.y() + 2, at.z()))) continue;
                    if (dy < 0 && !clear(open, to, -dy)) continue;
                    steps.computeIfAbsent(at, k -> new ArrayList<>()).add(to);
                    steps.computeIfAbsent(to, k -> new ArrayList<>()).add(at);
                }
            }

        // An elevator goes to every place beside its shaft.
        for (BlockKey at : spots) {
            if (!moving.contains(at.next(Side.DOWN))) continue;
            for (BlockKey up = at.next(Side.UP); site.contains(up) && (open.test(up) || moving.contains(up)); up = up.next(Side.UP))
                for (Side side : Side.values()) {
                    BlockKey to = up.next(side);
                    if (side.dy != 0 || !spots.contains(to)) continue;
                    steps.computeIfAbsent(at, k -> new ArrayList<>()).add(to);
                    steps.computeIfAbsent(to, k -> new ArrayList<>()).add(at);
                }
        }

        Set<BlockKey> seen = new HashSet<>();
        for (BlockKey first : spots) {
            if (!seen.add(first)) continue;
            Deque<BlockKey> queue = new ArrayDeque<>(List.of(first));
            int count = 0;
            boolean reached = false;
            while (!queue.isEmpty()) {
                BlockKey at = queue.poll();
                count++;
                for (Side side : Side.values()) reached |= side.dy == 0 && site.get(at.next(side)) == null;
                for (BlockKey to : steps.getOrDefault(at, List.of())) if (seen.add(to)) queue.add(to);
            }
            if (!reached) issues.add(new Issue(false, "Nobody can walk into the space around " + SiteEditor.text(first) + " (" + count + " blocks of floor)", first));
        }
    }

    private static boolean clear(java.util.function.Predicate<BlockKey> open, BlockKey from, int blocks) {
        for (int i = 2; i < 2 + blocks; i++) if (!open.test(new BlockKey(from.x(), from.y() + i, from.z()))) return false;
        return true;
    }
}
