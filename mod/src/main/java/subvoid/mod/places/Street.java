package subvoid.mod.places;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;

/**
 * A compound with lots on both sides of a street, which can also be a railway or a runway. Every lot faces the street, so a piece looks the same on both sides.
 *
 * <p>From west to east each column has one piece of the street, with a lot north and one south of it. A duct under the street has the wires, and each lot gets them from
 * there. A lot that is two columns wide gets them in its first column, seen from the front.
 *
 * @param roads pieces of the street, each {@link #LOT} long
 * @param depth how wide the street is
 * @param must lots that every compound has
 * @param may what the other lots can be. No lot comes twice if there are enough
 * @param wide those of the lots above that take two columns
 * @param ends the pieces at the west and the east end of the street, drawn like the north wall. They are as deep as the margin
 * @param margin blocks around the lots, for the walls
 * @param walls pieces of the wall, drawn for the north side, or none
 * @param deep what is under it, or null. Then one of the lots is the way down
 */
record Street(String folder, List<String> roads, int depth, List<String> must, List<String> may, List<String> wide, List<String> ends, int margin, List<String> walls, @Nullable Deep deep) {
    Street(String folder, List<String> roads, int depth, List<String> must, List<String> may, List<String> wide, List<String> ends, int margin, List<String> walls) { this(folder, roads, depth, must, may, wide, ends, margin, walls, null); }

    static final int LOT = 16, WALL = 8;
    private static final int HEIGHT = 28, HALF = 2;
    private static final String CORNER = "corner";

    /** How much ground it takes. Without walls only the ends stand out. */
    BlockKey size(int columns) { return new BlockKey(columns * LOT + 2 * margin, HEIGHT, 2 * LOT + depth + 2 * side()); }

    /** Blocks north and south of the lots. */
    private int side() { return walls.isEmpty() ? 0 : margin; }

    Plan plan(int strength, int columns, RandomSource random) {
        Plan.Builder b = new Plan.Builder(folder).gravel();
        List<String> streets = new ArrayList<>();
        while (streets.size() < columns) streets.addAll(Plan.shuffled(roads, random));
        int road = side() + LOT;
        for (int i = 0; i < columns; i++) {
            b.add(streets.get(i), margin + i * LOT, 0, road);
            if (i > 0) b.join(i - 1, i, null);
        }
        BlockKey size = size(columns), down = lots(b, columns, random);
        if (down != null) deep.dig(b, down, size, random);
        // The ends are drawn with the outside to the north
        b.join(0, b.add(ends.get(random.nextInt(ends.size())), new BlockKey(0, 0, road + depth - 1), 3), null);
        b.join(columns - 1, b.add(ends.get(random.nextInt(ends.size())), new BlockKey(size.x() - 1, 0, road), 1), null);
        if (!walls.isEmpty()) walls(b, size, road, random);
        return b.plan(strength, size);
    }

    /** Returns the corner of the lot with the way down, or null. */
    private @Nullable BlockKey lots(Plan.Builder b, int columns, RandomSource random) {
        String[][] rows = new String[HALF][columns];
        BlockKey down = null;
        List<String> all = new ArrayList<>(must);
        if (deep != null) all.add(Deep.DESCENT);
        List<String> others = new ArrayList<>();
        while (length(all) + length(others) < HALF * columns + may.size()) others.addAll(Plan.shuffled(may, random));
        for (String lot : others) if (length(all) + length(List.of(lot)) <= HALF * columns) all.add(lot);
        // Wide ones first, as long as there is room for them
        List<String> order = Plan.shuffled(all, random);
        order.sort(Collections.reverseOrder((x, y) -> Boolean.compare(wide.contains(x), wide.contains(y))));
        List<Integer> places = new ArrayList<>();
        for (int i = 0; i < HALF * columns; i++) places.add(i);
        for (String lot : order) {
            boolean two = wide.contains(lot);
            List<Integer> free = places.stream().filter(place -> rows[place / columns][place % columns] == null && (!two || place % columns < columns - 1 && rows[place / columns][place % columns + 1] == null)).toList();
            if (free.isEmpty()) continue;
            // Pairs start at even columns, so that one never leaves a single gap on both sides
            List<Integer> even = two ? free.stream().filter(place -> place % columns % 2 == 0).toList() : free;
            int place = even.isEmpty() ? free.getFirst() : even.get(random.nextInt(even.size())), row = place / columns, column = place % columns;
            rows[row][column] = lot;
            if (two) rows[row][column + 1] = lot;
            put(b, lot, row, column, two ? 2 : 1);
            if (lot.equals(Deep.DESCENT)) down = new BlockKey(margin + column * LOT, 0, side() + (row == 0 ? 0 : LOT + depth));
        }
        return down;
    }

    private void put(Plan.Builder b, String lot, int row, int column, int width) {
        int west = margin + column * LOT, up = lot.equals(Deep.DESCENT) ? -Deep.LEVEL : 0;
        if (row == 0) b.join(column, b.add(lot, west, up, side()), null);
        // Turned around, the first column is the last one
        else b.join(column + width - 1, b.add(lot, new BlockKey(west + width * LOT - 1, up, side() + 2 * LOT + depth - 1), 2), null);
    }

    private int length(List<String> lots) { return lots.stream().mapToInt(lot -> wide.contains(lot) ? 2 : 1).sum(); }

    private void walls(Plan.Builder b, BlockKey size, int road, RandomSource random) {
        int right = size.x() - 1, bottom = size.z() - 1;
        for (int x = margin; x < size.x() - margin; x += WALL) {
            b.add(Plan.pick(walls, random), x, 0, 0);
            b.add(Plan.pick(walls, random), new BlockKey(x + WALL - 1, 0, bottom), 2);
        }
        for (int z = margin; z < size.z() - margin; z += WALL) {
            if (z >= road && z < road + depth) continue;
            b.add(Plan.pick(walls, random), new BlockKey(0, 0, z + WALL - 1), 3);
            b.add(Plan.pick(walls, random), new BlockKey(right, 0, z), 1);
        }
        b.add(CORNER, 0, 0, 0);
        b.add(CORNER, new BlockKey(right, 0, 0), 1);
        b.add(CORNER, new BlockKey(right, 0, bottom), 2);
        b.add(CORNER, new BlockKey(0, 0, bottom), 3);
    }
}
