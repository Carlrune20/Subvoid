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

/** Finds wire paths that hug surfaces, prefer corners between two surfaces, and turn as little as possible. */
public final class WireRouter {
    /** What the router needs to know about the world. */
    public interface Space {
        /** True if a block fills this cell. */
        boolean solid(Cell cell);

        /** True if another wire already uses this cell. */
        boolean taken(Cell cell);

        /** True if wires must keep out of this cell although nothing fills it. */
        default boolean closed(Cell cell) { return false; }
    }

    /** Longest wire, in cells. */
    public static final int MAX_LENGTH = 32 * Cell.PER_BLOCK;
    private static final int CORNER = 2, SURFACE = 3, EDGE = 6, TURN = 8, CROSSING = 12;
    private static final int SEARCH_LIMIT = 120_000;
    /** How far from the old path a mended wire may go, in cells. */
    private static final int DETOUR = 6 * Cell.PER_BLOCK;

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
        CellBox near = CellBox.between(cells.get(first - 1), cells.get(last + 1)).grow(DETOUR);
        Space here = new Space() {
            @Override public boolean solid(Cell cell) { return space.solid(cell); }
            @Override public boolean taken(Cell cell) { return space.taken(cell); }
            @Override public boolean closed(Cell cell) { return near.clip(CellBox.between(cell, cell)).isEmpty() || space.closed(cell); }
        };
        List<Cell> way = leg(here, cells.get(first - 1), cells.get(last + 1), MAX_LENGTH, SEARCH_LIMIT);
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
                int step = costs.computeIfAbsent(cell, c -> space.solid(c) || space.closed(c) ? 0 : cost(space, c) + (space.taken(c) ? CROSSING : 0));
                if (cell.equals(to)) step = CORNER;
                else if (step == 0 || step == CROSSING) continue;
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
