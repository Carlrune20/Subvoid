package subvoid.api;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A part of a wire that hangs in the air between two cells which hold it.
 *
 * @param sag how far below a straight line its middle hangs, in cells
 */
public record Span(Cell from, Cell to, int sag) {
    /** Longest way through the air, in cells. */
    public static final int REACH = 16 * Cell.PER_BLOCK;
    private static final double SLACK = 0.08;

    /** Hangs as a wire of this length does. One that goes straight up or down has no slack. */
    public static Span loose(Cell from, Cell to) { return new Span(from, to, (int) Math.round(SLACK * Math.hypot(to.x() - from.x(), to.z() - from.z()))); }

    /** The same way, but tighter. */
    public Span tighter() { return new Span(from, to, sag / 2); }

    public double length() { return Math.hypot(Math.hypot(to.x() - from.x(), to.y() - from.y()), to.z() - from.z()); }

    public boolean fits() { return length() <= REACH; }

    /** Where it is after a part of the way from 0 to 1: x, y and z in cells. */
    public double[] at(double part) {
        return new double[] {from.x() + 0.5 + part * (to.x() - from.x()), from.y() + 0.5 + part * (to.y() - from.y()) - 4 * sag * part * (1 - part), from.z() + 0.5 + part * (to.z() - from.z())};
    }

    /** Everything it can touch. */
    public CellBox bounds() {
        CellBox box = CellBox.between(from, to);
        return new CellBox(box.x0(), box.y0() - sag, box.z0(), box.x1(), box.y1(), box.z1());
    }

    /** Every cell that it passes, with both ends. Each touches the next. */
    public List<Cell> cells() {
        List<Cell> cells = new ArrayList<>(List.of(from));
        Set<Cell> on = new HashSet<>(cells);
        int steps = 4 * (from.distance(to) + 2 * sag) + 1;
        for (int i = 1; i <= steps; i++) {
            double[] at = at((double) i / steps);
            Cell goal = new Cell((int) Math.floor(at[0]), (int) Math.floor(at[1]), (int) Math.floor(at[2]));
            while (!cells.getLast().equals(goal)) {
                Cell last = cells.getLast();
                Cell next = last.y() != goal.y() ? new Cell(last.x(), last.y() + Integer.signum(goal.y() - last.y()), last.z())
                        : last.x() != goal.x() ? new Cell(last.x() + Integer.signum(goal.x() - last.x()), last.y(), last.z())
                        : new Cell(last.x(), last.y(), last.z() + Integer.signum(goal.z() - last.z()));
                if (on.add(next)) cells.add(next);
                // A steep one can come back to where it was.
                else while (!cells.getLast().equals(next)) on.remove(cells.removeLast());
            }
        }
        return cells;
    }
}
