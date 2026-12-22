package subvoid.sim.hardware;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/** Joins screens that hang side by side into rectangles, each of which works as one display. */
public final class Panels {
    public static final int MAX_WIDE = 8, MAX_HIGH = 6;
    private static final int LIMIT = 256;
    /** Reading order. */
    private static final Comparator<Spot> ORDER = Comparator.comparingInt((Spot s) -> -s.y).thenComparingInt(s -> s.x);

    /** A place on the wall. X goes right and y goes up. */
    public record Spot(int x, int y) {}

    /** @param x its left column. @param y its top row */
    public record Display(int x, int y, int wide, int high) {
        boolean holds(Spot s) { return s.x >= x && s.x < x + wide && s.y <= y && s.y > y - high; }
    }

    private Panels() {}

    /** The display that the screen at 0, 0 belongs to. Every screen of a display gets the same answer. */
    public static Display around(Predicate<Spot> screens) {
        Set<Spot> left = new TreeSet<>(ORDER);
        ArrayDeque<Spot> open = new ArrayDeque<>(List.of(new Spot(0, 0)));
        while (!open.isEmpty() && left.size() < LIMIT) {
            Spot s = open.poll();
            if (!s.equals(new Spot(0, 0)) && !screens.test(s) || !left.add(s)) continue;
            open.addAll(List.of(new Spot(s.x + 1, s.y), new Spot(s.x - 1, s.y), new Spot(s.x, s.y + 1), new Spot(s.x, s.y - 1)));
        }
        while (true) {
            Spot first = left.iterator().next();
            int wide = 1, high = 1;
            while (wide < MAX_WIDE && left.contains(new Spot(first.x + wide, first.y))) wide++;
            while (high < MAX_HIGH && left.containsAll(row(first, wide, high))) high++;
            Display display = new Display(first.x, first.y, wide, high);
            if (display.holds(new Spot(0, 0))) return display;
            left.removeIf(display::holds);
        }
    }

    private static List<Spot> row(Spot first, int wide, int down) {
        List<Spot> row = new ArrayList<>();
        for (int i = 0; i < wide; i++) row.add(new Spot(first.x + i, first.y - down));
        return row;
    }
}
