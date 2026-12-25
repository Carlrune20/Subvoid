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
 */
public record Wire(UUID id, String type, Bus bus, PortKey a, PortKey b, long capacity, List<Cell> corners) {
    public Wire {
        corners = List.copyOf(corners);
        if (corners.isEmpty()) throw new IllegalArgumentException("A wire needs at least one cell");
        for (int i = 1; i < corners.size(); i++) {
            Cell p = corners.get(i - 1), q = corners.get(i);
            int axes = (p.x() != q.x() ? 1 : 0) + (p.y() != q.y() ? 1 : 0) + (p.z() != q.z() ? 1 : 0);
            if (axes != 1) throw new IllegalArgumentException("Wires run along one axis at a time");
        }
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
