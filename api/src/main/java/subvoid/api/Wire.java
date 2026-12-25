package subvoid.api;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A wire between two ports.
 *
 * @param type id of the item it was made from, which decides its look
 * @param capacity milliwatts for power, bytes per tick for data
 * @param corners the first cell, every cell where the wire turns, and the last cell
 * @param spans the parts that hang in the air, in order. Both ends of each are on the wire
 */
public record Wire(UUID id, String type, Bus bus, PortKey a, PortKey b, long capacity, List<Cell> corners, List<Span> spans) {
    public Wire {
        corners = List.copyOf(corners);
        spans = List.copyOf(spans);
        if (corners.isEmpty()) throw new IllegalArgumentException("A wire needs at least one cell");
        for (int i = 1; i < corners.size(); i++) {
            Cell p = corners.get(i - 1), q = corners.get(i);
            int axes = (p.x() != q.x() ? 1 : 0) + (p.y() != q.y() ? 1 : 0) + (p.z() != q.z() ? 1 : 0);
            if (axes != 1) throw new IllegalArgumentException("Wires run along one axis at a time");
        }
    }

    /** One that lies on surfaces all the way. */
    public Wire(UUID id, String type, Bus bus, PortKey a, PortKey b, long capacity, List<Cell> corners) { this(id, type, bus, a, b, capacity, corners, List.of()); }

    /** The parts that lie on surfaces, one box per straight run. */
    public List<CellBox> lying() { return spans.isEmpty() ? boxes() : lying(corners, spans); }

    public static List<CellBox> lying(List<Cell> corners, List<Span> spans) {
        List<Cell> cells = cells(corners);
        List<CellBox> boxes = new ArrayList<>();
        int start = 0;
        for (Span span : spans) {
            int end = find(cells, span.from(), start);
            boxes.addAll(boxes(corners(cells.subList(start, end + 1))));
            start = find(cells, span.to(), end);
        }
        boxes.addAll(boxes(corners(cells.subList(start, cells.size()))));
        return boxes;
    }

    /** One box per straight run. Runs share no cells, apart from where a wire crosses itself. */
    public List<CellBox> boxes() { return boxes(corners); }

    public static List<CellBox> boxes(List<Cell> corners) {
        List<CellBox> boxes = new ArrayList<>();
        Cell from = corners.getFirst();
        if (corners.size() == 1) boxes.add(CellBox.between(from, from));
        for (int i = 1; i < corners.size(); i++) {
            Cell to = corners.get(i);
            boxes.add(CellBox.between(from, to));
            from = step(to, i + 1 < corners.size() ? corners.get(i + 1) : to);
        }
        return boxes;
    }

    /** The corners of a wire after its spans have changed the way they hang, but not their ends. */
    public static List<Cell> hung(List<Cell> corners, List<Span> spans) {
        List<Cell> cells = cells(corners), all = new ArrayList<>();
        int start = 0;
        for (Span span : spans) {
            int end = find(cells, span.from(), start);
            all.addAll(cells.subList(start, end));
            List<Cell> way = span.cells();
            all.addAll(way.subList(0, way.size() - 1));
            start = find(cells, span.to(), end);
        }
        all.addAll(cells.subList(start, cells.size()));
        return corners(all);
    }

    /** Where a cell is on a wire, at this place or after it. A wire can cross itself. */
    public static int find(List<Cell> cells, Cell cell, int start) {
        int at = cells.subList(start, cells.size()).indexOf(cell);
        if (at < 0) throw new IllegalArgumentException("A span ends beside its wire");
        return start + at;
    }

    /** Every cell from one end to the other. */
    public List<Cell> cells() { return cells(corners); }

    public static List<Cell> cells(List<Cell> corners) {
        List<Cell> cells = new ArrayList<>();
        cells.add(corners.getFirst());
        for (int i = 1; i < corners.size(); i++)
            while (!cells.getLast().equals(corners.get(i))) cells.add(step(cells.getLast(), corners.get(i)));
        return cells;
    }

    /** The first cell, every turn and the last cell of a path. Each cell must touch the next. */
    public static List<Cell> corners(List<Cell> cells) {
        List<Cell> corners = new ArrayList<>(List.of(cells.getFirst()));
        for (int i = 1; i < cells.size() - 1; i++) {
            Cell p = cells.get(i - 1), at = cells.get(i), n = cells.get(i + 1);
            if (at.x() - p.x() != n.x() - at.x() || at.y() - p.y() != n.y() - at.y() || at.z() - p.z() != n.z() - at.z()) corners.add(at);
        }
        if (cells.size() > 1) corners.add(cells.getLast());
        return corners;
    }

    private static Cell step(Cell from, Cell to) {
        return new Cell(from.x() + Integer.signum(to.x() - from.x()), from.y() + Integer.signum(to.y() - from.y()),
                from.z() + Integer.signum(to.z() - from.z()));
    }
}
