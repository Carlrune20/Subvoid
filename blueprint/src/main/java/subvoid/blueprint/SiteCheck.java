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
import subvoid.api.Gear;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.Side;
import subvoid.api.Wire;

/** Looks for mistakes in a site. Errors stop an export. Warnings may be intended. */
public final class SiteCheck {
    private static final String PULLEY = "subvoid:rope_pulley", DOOR_DRIVE = "subvoid:door_drive", BEARING = "subvoid:bearing";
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
        checkMovers(site, moving, doors, issues);
        checkWires(site, catalog, moving, issues);
        checkMachines(site, catalog, issues);
        checkGears(site, issues);
        checkMarkers(site, catalog, issues);
        checkRooms(site, catalog, moving, doors, issues);
        return issues;
    }

    /** Collects every block that a pulley, door drive or bearing moves, and those among them that are part of a door. */
    private static void checkMovers(Site site, Set<BlockKey> moving, Set<BlockKey> doors, List<Issue> issues) {
        Area.of(site.size()).each(at -> {
            BlockRef ref = site.get(at);
            boolean pulley = ref != null && ref.id().equals(PULLEY), bearing = ref != null && ref.id().equals(BEARING);
            if (!pulley && !bearing && (ref == null || !ref.id().equals(DOOR_DRIVE))) return;
            Side way = bearing ? front(ref) : Side.DOWN;
            BlockKey next = at.next(way);
            while (pulley && site.contains(next) && (site.get(next) == null || site.get(next).air())) next = next.next(Side.DOWN);
            BlockKey first = next;
            String there = bearing ? "in front of it" : "below it";
            Set<BlockKey> load = site.welded(first).blocks();
            String name = "The " + SiteEditor.name(ref) + " at " + SiteEditor.text(at);
            if (load.isEmpty()) issues.add(new Issue(false, name + " has nothing " + there + " to move", at));
            else if (load.contains(at)) issues.add(new Issue(false, name + " is welded to its own load", at));
            else if (load.size() > Welded.MAX_BLOCKS) issues.add(new Issue(false, name + " can move at most " + Welded.MAX_BLOCKS + " blocks", at));
            else {
                if (site.welds().stream().noneMatch(weld -> weld.contains(first))) issues.add(new Issue(false, name + " has nothing welded " + there + ", so it moves a single block", at));
                moving.addAll(load);
                boolean door = bearing || !pulley || "door".equals(site.settings(at).get("mode"));
                if (!door) return;
                doors.addAll(load);
                BlockKey blocked = bearing ? swept(site, load, at, way, site.settings(at)) : blocked(site, load, pulley ? Side.UP : slide(ref, site.settings(at)));
                if (blocked != null) issues.add(new Issue(false, name + (bearing ? " cannot turn its load" : " cannot open its door") + ", because of the block at " + SiteEditor.text(blocked), at));
            }
        });
    }

    /** The way that the front of a block on a floor, wall or ceiling points. */
    private static Side front(BlockRef ref) {
        if ("floor".equals(ref.get("face"))) return Side.UP;
        return "ceiling".equals(ref.get("face")) ? Side.DOWN : Side.valueOf(ref.get("facing").toUpperCase(java.util.Locale.ROOT));
    }

    /** The first block in the way of something that a bearing opens, or null. */
    private static BlockKey swept(Site site, Set<BlockKey> load, BlockKey bearing, Side front, Map<String, String> settings) {
        int open;
        try {
            open = Integer.parseInt(settings.getOrDefault("open", "90"));
        } catch (NumberFormatException e) {
            open = 90;
        }
        // Two directions at right angles to the axis. A turn clockwise leads from the first to the second.
        Side a = front.dy != 0 ? Side.EAST : Side.UP, b = a.about(front, 1);
        for (int degrees = 0; degrees <= Math.abs(open); degrees += 5) {
            double angle = Math.toRadians(Math.copySign(degrees, open)), cos = Math.cos(angle), sin = Math.sin(angle);
            for (BlockKey block : load) {
                BlockKey from = block.minus(bearing);
                int along = from.x() * front.dx + from.y() * front.dy + from.z() * front.dz;
                // The middle of each quarter of the block. Its corners may clip a door frame.
                for (int corner = 0; corner < 4; corner++) {
                    double u = from.x() * a.dx + from.y() * a.dy + from.z() * a.dz + (corner % 2 - 0.5) / 2, v = from.x() * b.dx + from.y() * b.dy + from.z() * b.dz + (corner / 2 - 0.5) / 2;
                    int x = (int) Math.round(u * cos - v * sin), y = (int) Math.round(u * sin + v * cos);
                    BlockKey at = bearing.plus(new BlockKey(x * a.dx + y * b.dx + along * front.dx, x * a.dy + y * b.dy + along * front.dy, x * a.dz + y * b.dz + along * front.dz));
                    if (site.contains(at) && !load.contains(at) && site.get(at) != null && !site.get(at).air()) return at;
                }
            }
        }
        return null;
    }

    /** The way a door drive opens, for someone who looks at its front. */
    private static Side slide(BlockRef drive, Map<String, String> settings) {
        Side front = Side.valueOf(drive.get("facing").toUpperCase(java.util.Locale.ROOT)), left = front.turned(1);
        return "right".equals(settings.get("slide")) ? left.opposite() : left;
    }

    /** The first block in the way of a door that opens by its own length, or null. */
    private static BlockKey blocked(Site site, Set<BlockKey> door, Side way) {
        java.util.IntSummaryStatistics reach = door.stream().mapToInt(b -> b.x() * way.dx + b.y() * way.dy + b.z() * way.dz).summaryStatistics();
        for (BlockKey block : door) {
            BlockKey at = block;
            for (int i = reach.getMin(); i <= reach.getMax(); i++) {
                at = at.next(way);
                if (!site.contains(at)) break;
                if (!door.contains(at) && site.get(at) != null && !site.get(at).air()) return at;
            }
        }
        return null;
    }

    /** How a wire gets in the way of something that moves, or null if it does not. */
    private static String caught(SiteWire wire, SiteSpace space, Set<BlockKey> moving) {
        boolean a = moving.contains(wire.a().block()), b = moving.contains(wire.b().block());
        if (a && b) return null;
        if (a || b) return "ties a door or elevator to its surroundings, so it will not move";
        WireRouter.Space without = new WireRouter.Space() {
            @Override public boolean solid(Cell cell) { return !moving.contains(cell.block()) && space.solid(cell); }
            @Override public boolean taken(Cell cell) { return false; }
            @Override public boolean closed(Cell cell) { return space.closed(cell); }
        };
        return Wire.cells(wire.path()).stream().allMatch(cell -> WireRouter.supported(without, cell)) ? null : "is held up by a door or elevator, which cuts it by moving";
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

    private static void checkGears(Site site, List<Issue> issues) {
        Area.of(site.size()).each(at -> {
            Map<String, String> settings = site.settings(at);
            try {
                if (settings.containsKey(Circuit.GEARS)) Circuit.layout(site.get(at), settings.get(Circuit.GEARS));
                if (settings.containsKey(Circuit.GEAR)) Gear.cogwheel(settings.get(Circuit.GEAR));
            } catch (IllegalArgumentException e) {
                issues.add(new Issue(false, "The gears at " + SiteEditor.text(at) + " are left out. " + e.getMessage(), at));
            }
            String fault = settings.containsKey(Circuit.CHAIN) ? Circuit.chainFault(site, at) : "";
            if (!fault.isEmpty()) issues.add(new Issue(false, "The chain at " + SiteEditor.text(at) + " is left out. " + fault, at));
            for (BlockKey way : Gear.REACH)
                if (Circuit.mesh(site, at, way) > Gear.between(way)) issues.add(new Issue(false, "The cogwheels at " + SiteEditor.text(at) + " and " + SiteEditor.text(at.plus(way)) + " are too big to sit so close", at));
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
