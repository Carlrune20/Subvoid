package subvoid.mod.land;

import java.util.Arrays;
import subvoid.sim.land.Land;

/** How steep the ground is around one place after another. Heights are taken every few blocks and kept, because neighbours need the same ones. */
final class Slopes {
    static final int CHUNK = 16;
    private static final int STEP = 4, SIDE = CHUNK / STEP + 3;

    private final Land land;
    private final double[] heights = new double[SIDE * SIDE];
    private int chunkX, chunkZ;

    Slopes(Land land, int chunkX, int chunkZ) {
        this.land = land;
        start(chunkX, chunkZ);
    }

    private void start(int x, int z) {
        chunkX = x;
        chunkZ = z;
        Arrays.fill(heights, Double.NaN);
    }

    /** Blocks up for each block to the side. */
    double at(int blockX, int blockZ) {
        if ((blockX & -CHUNK) != chunkX || (blockZ & -CHUNK) != chunkZ) start(blockX & -CHUNK, blockZ & -CHUNK);
        double x = (blockX - chunkX) / (double) STEP, z = (blockZ - chunkZ) / (double) STEP;
        int i = (int) x, j = (int) z;
        double u = x - i, v = z - j;
        return (1 - v) * ((1 - u) * corner(i, j) + u * corner(i + 1, j)) + v * ((1 - u) * corner(i, j + 1) + u * corner(i + 1, j + 1));
    }

    private double corner(int i, int j) { return Math.hypot(height(i + 1, j) - height(i - 1, j), height(i, j + 1) - height(i, j - 1)) / (2 * STEP); }

    private double height(int i, int j) {
        int at = (i + 1) * SIDE + j + 1;
        if (Double.isNaN(heights[at])) heights[at] = Seen.at(land, chunkX + i * STEP, chunkZ + j * STEP).height();
        return heights[at];
    }
}
