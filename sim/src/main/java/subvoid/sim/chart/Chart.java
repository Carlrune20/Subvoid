package subvoid.sim.chart;

import java.util.List;

/**
 * Where a map gets its data. This one is a survey: the shape of the land, what grows there, and the sites that are known. Pictures from satellites could be another one
 * with the same questions, and a receiver for their signal would only have to say where the computer is.
 */
public interface Chart {
    /** Sizes of a square of the map, in blocks. */
    List<Integer> STEPS = List.of(1, 2, 4, 8, 16, 32);

    enum Layer { LAND, HEIGHTS }

    /** A place on the ground, in blocks. */
    record Spot(int x, int z) {
        public double far(Spot other) { return Math.hypot(x - other.x, z - other.z); }
    }

    /** Something with a name. */
    record Mark(String name, int x, int z) {
        public Spot spot() { return new Spot(x, z); }
    }

    /**
     * What a map looks at.
     *
     * @param x the middle, in blocks
     * @param step blocks for each square
     * @param wide squares from west to east
     */
    record View(int x, int z, int step, int wide, int high, Layer layer) {
        public int left() { return Math.floorDiv(x, step) - wide / 2; }

        public int top() { return Math.floorDiv(z, step) - high / 2; }

        /** The square from the left edge that a place is on, which may be outside. */
        public int column(int blockX) { return Math.floorDiv(blockX, step) - left(); }

        public int row(int blockZ) { return Math.floorDiv(blockZ, step) - top(); }
    }

    /**
     * What is known about a view.
     *
     * @param cells its squares, as in a {@link Picture}
     * @param marks known sites on it
     * @param area name of the land in the middle, or nothing
     * @param height of the ground in the middle
     * @param done whether nothing is missing any more
     */
    record Sheet(byte[] cells, List<Mark> marks, String area, int height, boolean done) {}

    /** What is there so far. The rest comes soon after someone asked for it. Never waits. */
    Sheet look(View view);

    /** Where the computer is if it knows that by itself, or null. */
    Spot here();
}
