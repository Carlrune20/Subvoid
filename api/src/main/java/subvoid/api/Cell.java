package subvoid.api;

/** A world position on the wire grid. There are {@value #PER_BLOCK} cells along each block edge, so a cell is 2x2x2 pixels. */
public record Cell(int x, int y, int z) {
    public static final int PER_BLOCK = 8;

    public Cell next(Side side) { return new Cell(x + side.dx, y + side.dy, z + side.dz); }

    public BlockKey block() {
        return new BlockKey(Math.floorDiv(x, PER_BLOCK), Math.floorDiv(y, PER_BLOCK), Math.floorDiv(z, PER_BLOCK));
    }

    /** Turns along with its block. See {@link BlockKey#turned}. */
    public Cell turned(int quarters) { return about(Side.UP, quarters); }

    /** Tips along with the block at 0, 0, 0. See {@link Side#tipped}. */
    public Cell tipped(int quarters) { return about(Side.EAST, quarters); }

    /** Turns along with the block at 0, 0, 0. See {@link Side#about}. */
    public Cell about(Side axis, int quarters) {
        // Counted in half cells from the middle of the block, so that the middle stays where it is.
        int middle = PER_BLOCK - 1;
        BlockKey at = new BlockKey(2 * x - middle, 2 * y - middle, 2 * z - middle).about(axis, quarters);
        return new Cell((at.x() + middle) / 2, (at.y() + middle) / 2, (at.z() + middle) / 2);
    }

    /** The same cell, a number of whole blocks away. */
    public Cell plus(BlockKey blocks) { return new Cell(x + blocks.x() * PER_BLOCK, y + blocks.y() * PER_BLOCK, z + blocks.z() * PER_BLOCK); }

    /** Distance along the grid axes. */
    public int distance(Cell other) { return Math.abs(x - other.x) + Math.abs(y - other.y) + Math.abs(z - other.z); }
}
