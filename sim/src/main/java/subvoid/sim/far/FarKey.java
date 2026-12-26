package subvoid.sim.far;

/**
 * One square of the far land. Every level has squares twice as wide as the one before, with as many cells, so land further away is rougher.
 *
 * @param x how many squares of this level it is from the middle of the world
 */
public record FarKey(int level, int x, int z) {
    /** The roughest level there is. */
    public static final int ROUGHEST = 5;
    /** Blocks in a cell of the finest level. */
    public static final int FINEST = 2;

    /** Blocks along the side of a cell. */
    public int cell() { return FINEST << level; }

    /** Blocks along the side of the square. */
    public int wide() { return cell() * FarTile.SIDE; }

    public int blockX() { return x * wide(); }

    public int blockZ() { return z * wide(); }

    /** The square of the next rougher level that this one is a quarter of. */
    public FarKey parent() { return new FarKey(level + 1, x >> 1, z >> 1); }

    /** One of the four squares of the next finer level in this one. */
    public FarKey child(int i) { return new FarKey(level - 1, 2 * x + (i & 1), 2 * z + (i >> 1)); }

    /** The square of a level that a block is in. */
    public static FarKey of(int level, int blockX, int blockZ) {
        int wide = (FINEST << level) * FarTile.SIDE;
        return new FarKey(level, Math.floorDiv(blockX, wide), Math.floorDiv(blockZ, wide));
    }

    /** Blocks from a place to the closest part of the square, or 0 inside it. */
    public double away(double blockX, double blockZ) {
        double left = blockX(), back = blockZ();
        return Math.hypot(Math.max(0, Math.max(left - blockX, blockX - left - wide())), Math.max(0, Math.max(back - blockZ, blockZ - back - wide())));
    }
}
