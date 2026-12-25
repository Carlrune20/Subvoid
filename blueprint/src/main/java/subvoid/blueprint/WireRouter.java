package subvoid.blueprint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import subvoid.api.Cell;
import subvoid.api.CellBox;
import subvoid.api.Side;
import subvoid.api.Span;
import subvoid.api.Wire;

/** Finds wire paths that hug surfaces, prefer corners between two surfaces, and turn as little as possible. */
public final class WireRouter {
    /** What the router needs to know about the world. */
    public interface Space {
        /** True if a block fills this cell. */
        boolean solid(Cell cell);

        /** True if another wire already uses this cell. */
        boolean taken(Cell cell);

        /** True if another wire will want to end in this cell, so that this one should rather go around it. */
        default boolean reserved(Cell cell) { return false; }

        /** True if wires must keep out of this cell although nothing fills it. */
        default boolean closed(Cell cell) { return false; }
    }

    /** Longest wire, in cells. */
    public static final int MAX_LENGTH = 32 * Cell.PER_BLOCK;
    private static final int CORNER = 2, SURFACE = 3, EDGE = 6, TURN = 8, CROSSING = 12, RESERVED = 60;
    private static final int SEARCH_LIMIT = 120_000;
    /** How far from the old path a mended wire may go, in cells. */
    private static final int DETOUR = 6 * Cell.PER_BLOCK;

    /**
     * A place on the way of a wire.
     *
     * @param hang whether the wire hangs in the air on its way there
     */
    public record Stop(Cell cell, boolean hang) {}

    /** @param corners the ends and the turns, ready for a wire */
    public record Way(List<Cell> corners, List<Span> spans) {}

    private WireRouter() {}

    /** Whether a wire may occupy this cell: it is free, and touches a surface or the edge of one. */
    public static boolean supported(Space space, Cell cell) { return !space.solid(cell) && !space.closed(cell) && cost(space, cell) > 0; }

    /**
     * Routes through each stop in order. The result lists the ends and the turns, ready for a wire. It is empty if there is
     * no way through within {@code maxCells}.
     */
    public static Optional<List<Cell>> route(Space space, List<Cell> stops, int maxCells) { return route(space, stops, maxCells, SEARCH_LIMIT); }

    /** Gives up on each part of the way after looking at {@code effort} places. */
    public static Optional<List<Cell>> route(Space space, List<Cell> stops, int maxCells, int effort) {
        List<Cell> path = new ArrayList<>(List.of(stops.getFirst()));
        for (int i = 1; i < stops.size(); i++) {
            List<Cell> leg = leg(space, stops.get(i - 1), stops.get(i), maxCells - path.size(), effort);
            if (leg == null) return Optional.empty();
            path.addAll(leg.subList(1, leg.size()));
        }
        return Optional.of(corners(path));
    }

    /** Like {@link #route}, but some parts can hang in the air. So does a part that finds no way along surfaces. */
    public static Optional<Way> lay(Space space, Cell from, List<Stop> stops, int maxCells, int effort) {
        List<Cell> path = new ArrayList<>(List.of(from));
        List<Span> spans = new ArrayList<>();
        for (Stop stop : stops) {
            List<Cell> leg = stop.hang ? null : leg(space, path.getLast(), stop.cell, maxCells + 1 - path.size(), effort);
            if (leg == null) {
                Span span = hang(space, path.getLast(), stop.cell).orElse(null);
                if (span == null) return Optional.empty();
                spans.add(span);
                leg = span.cells();
            }
            path.addAll(leg.subList(1, leg.size()));
            if (path.size() - 1 > maxCells) return Optional.empty();
        }
        return Optional.of(new Way(corners(path), spans));
    }

    /** Hangs a wire between two cells, as loose as there is room for. */
    public static Optional<Span> hang(Space space, Cell from, Cell to) {
        Span span = Span.loose(from, to);
        if (!span.fits() || from.equals(to) || space.solid(from) || space.solid(to) || space.closed(from) || space.closed(to)) return Optional.empty();
        while (!free(space, span)) {
            if (span.sag() == 0) return Optional.empty();
            span = span.tighter();
        }
        return Optional.of(span);
    }

    private static boolean free(Space space, Span span) { return span.cells().stream().noneMatch(cell -> space.solid(cell) || space.closed(cell)); }

    /** Whether each cell of a wire has what it needs: something to hold it, or only air where it hangs. */
    public static boolean[] sound(Space space, List<Cell> cells, List<Span> spans) {
        boolean[] sound = new boolean[cells.size()];
        for (int i = 0; i < sound.length; i++) sound[i] = supported(space, cells.get(i));
        int start = 0;
        for (Span span : spans) {
            int end = Wire.find(cells, span.to(), start);
            for (int i = Wire.find(cells, span.from(), start) + 1; i < end; i++) sound[i] = !space.solid(cells.get(i)) && !space.closed(cells.get(i));
            start = end;
        }
        return sound;
    }

    /** Like {@link #mend}, for a wire that also hangs in the air. */
    public static Optional<Way> mend(Space space, List<Cell> cells, List<Span> spans) {
        if (spans.isEmpty()) return mend(space, cells).map(corners -> new Way(corners, List.of()));
        boolean[] sound = sound(space, cells, spans);
        int first = 0, last = cells.size() - 1;
        while (first < sound.length && sound[first]) first++;
        if (first == sound.length) return Optional.of(new Way(corners(cells), spans));
        while (sound[last]) last--;
        if (first == 0 || last == sound.length - 1) return Optional.empty();
        first--;
        last++;
        // What hangs is replaced from one end to the other.
        List<Span> before = new ArrayList<>(), after = new ArrayList<>();
        boolean hung = false;
        int start = 0;
        for (Span span : spans) {
            int from = Wire.find(cells, span.from(), start), to = Wire.find(cells, span.to(), from);
            start = to;
            if (to <= first) before.add(span);
            else if (from >= last) after.add(span);
            else {
                hung = true;
                first = Math.min(first, from);
                last = Math.max(last, to);
            }
        }
        if (!sound[first] || !sound[last]) return Optional.empty();
        List<Cell> way = null;
        Span span = hung ? hang(space, cells.get(first), cells.get(last)).orElse(null) : null;
        if (span != null) way = span.cells();
        if (way == null) way = leg(near(space, cells.get(first), cells.get(last)), cells.get(first), cells.get(last), MAX_LENGTH, SEARCH_LIMIT);
        if (way == null) return Optional.empty();
        List<Cell> path = new ArrayList<>(cells.subList(0, first));
        path.addAll(way);
        path.addAll(cells.subList(last + 1, cells.size()));
        if (span != null) before.add(span);
        before.addAll(after);
        return path.size() - 1 > MAX_LENGTH ? Optional.empty() : Optional.of(new Way(corners(path), before));
    }

    /**
     * Leads a wire around what is in its way, and leaves the rest of it as it is. The result is like that of a new route. It is
     * empty if an end is blocked, or if there is no way around nearby.
     */
    public static Optional<List<Cell>> mend(Space space, List<Cell> cells) {
        int first = 0, last = cells.size() - 1;
        while (first < cells.size() && supported(space, cells.get(first))) first++;
        if (first == cells.size()) return Optional.of(corners(cells));
        while (supported(space, cells.get(last))) last--;
        if (first == 0 || last == cells.size() - 1) return Optional.empty();
        List<Cell> way = leg(near(space, cells.get(first - 1), cells.get(last + 1)), cells.get(first - 1), cells.get(last + 1), MAX_LENGTH, SEARCH_LIMIT);
        if (way == null) return Optional.empty();
        List<Cell> path = new ArrayList<>();
        Set<Cell> on = new HashSet<>();
        for (List<Cell> part : List.of(cells.subList(0, first - 1), way, cells.subList(last + 2, cells.size())))
            for (Cell cell : part) {
                // Where the way around comes back to the old path, the loop between is not needed.
                if (!on.add(cell)) while (!path.getLast().equals(cell)) on.remove(path.removeLast());
                else path.add(cell);
            }
        return path.size() - 1 > MAX_LENGTH ? Optional.empty() : Optional.of(corners(path));
    }

    /** The same world, but closed far away from two cells. */
    private static Space near(Space space, Cell from, Cell to) {
        CellBox near = CellBox.between(from, to).grow(DETOUR);
        return new Space() {
            @Override public boolean solid(Cell cell) { return space.solid(cell); }
            @Override public boolean taken(Cell cell) { return space.taken(cell); }
            @Override public boolean closed(Cell cell) { return near.clip(CellBox.between(cell, cell)).isEmpty() || space.closed(cell); }
        };
    }

    private record Step(Cell cell, Side arrived) {}

    private record Entry(Step step, int cost, int estimate) {}

    private static List<Cell> leg(Space space, Cell from, Cell to, int maxCells, int effort) {
        if (space.solid(from) || space.solid(to) || space.closed(from) || space.closed(to) || from.distance(to) > maxCells) return null;
        Map<Step, Integer> best = new HashMap<>();
        Map<Step, Step> before = new HashMap<>();
        Map<Cell, Integer> costs = new HashMap<>();
        PriorityQueue<Entry> open = new PriorityQueue<>((a, b) ->
                a.estimate != b.estimate ? Integer.compare(a.estimate, b.estimate) : Integer.compare(b.cost, a.cost));
        Step start = new Step(from, null);
        best.put(start, 0);
        open.add(new Entry(start, 0, 0));
        while (!open.isEmpty() && best.size() < effort) {
            Entry entry = open.poll();
            Step at = entry.step;
            if (entry.cost > best.get(at)) continue;
            if (at.cell.equals(to)) {
                List<Cell> path = new ArrayList<>();
                for (Step s = at; s != null; s = before.get(s)) path.add(s.cell);
                Collections.reverse(path);
                return path.size() - 1 <= maxCells ? path : null;
            }
            for (int i = 0; i < 6; i++) {
                Side side = Side.of(i);
                if (at.arrived == side.opposite()) continue;
                Cell cell = at.cell.next(side);
                int step = costs.computeIfAbsent(cell, c -> price(space, c));
                if (cell.equals(to)) step = CORNER;
                else if (step == 0) continue;
                int cost = entry.cost + step + (at.arrived == null || at.arrived == side ? 0 : TURN);
                Step next = new Step(cell, side);
                Integer old = best.get(next);
                if (old != null && old <= cost) continue;
                best.put(next, cost);
                before.put(next, at);
                open.add(new Entry(next, cost, cost + CORNER * cell.distance(to)));
            }
        }
        return null;
    }

    /** What a step into a cell costs, or 0 if no wire can go there. */
    private static int price(Space space, Cell c) {
        int cost = space.solid(c) || space.closed(c) ? 0 : cost(space, c);
        return cost == 0 ? 0 : cost + (space.taken(c) ? CROSSING : 0) + (space.reserved(c) ? RESERVED : 0);
    }

    /** Cost of a free cell, or 0 if nothing there can hold a wire. */
    private static int cost(Space space, Cell c) {
        boolean x = space.solid(c.next(Side.WEST)) || space.solid(c.next(Side.EAST));
        boolean y = space.solid(c.next(Side.DOWN)) || space.solid(c.next(Side.UP));
        boolean z = space.solid(c.next(Side.NORTH)) || space.solid(c.next(Side.SOUTH));
        int surfaces = (x ? 1 : 0) + (y ? 1 : 0) + (z ? 1 : 0);
        if (surfaces > 0) return surfaces > 1 ? CORNER : SURFACE;
        // Rounding an outside corner passes through one cell that only touches the edge of the block.
        for (int a = -1; a <= 1; a += 2)
            for (int b = -1; b <= 1; b += 2)
                if (space.solid(new Cell(c.x() + a, c.y() + b, c.z())) || space.solid(new Cell(c.x() + a, c.y(), c.z() + b))
                        || space.solid(new Cell(c.x(), c.y() + a, c.z() + b))) return EDGE;
        return 0;
    }

    private static List<Cell> corners(List<Cell> path) {
        List<Cell> corners = new ArrayList<>();
        for (int i = 0; i < path.size(); i++) {
            if (i > 0 && i < path.size() - 1) {
                Cell p = path.get(i - 1), c = path.get(i), n = path.get(i + 1);
                if (c.x() - p.x() == n.x() - c.x() && c.y() - p.y() == n.y() - c.y() && c.z() - p.z() == n.z() - c.z()) continue;
            }
            corners.add(path.get(i));
        }
        return corners;
    }
}
