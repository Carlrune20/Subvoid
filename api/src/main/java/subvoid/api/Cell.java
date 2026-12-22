package subvoid.api;

/** A world position on the wire grid. There are {@value #PER_BLOCK} cells along each block edge, so a cell is 2x2x2 pixels. */
public record Cell(int x, int y, int z) {
    public static final int PER_BLOCK = 8;

    public Cell next(Side side) { return new Cell(x + side.dx, y + side.dy, z + side.dz); }

    public BlockKey block() {
        return new BlockKey(Math.floorDiv(x, PER_BLOCK), Math.floorDiv(y, PER_BLOCK), Math.floorDiv(z, PER_BLOCK));
    }

    /** Turns along with its block. See {@link BlockKey#turned}. */
    public Cell turned(int quarters) {
        Cell at = this;
        for (int i = Math.floorMod(quarters, 4); i > 0; i--) at = new Cell(PER_BLOCK - 1 - at.z, at.y, at.x);
        return at;
    }

    /** Tips along with the block at 0, 0, 0. See {@link Side#tipped}. */
    public Cell tipped(int quarters) {
        Cell at = this;
        for (int i = Math.floorMod(quarters, 4); i > 0; i--) at = new Cell(at.x, at.z, PER_BLOCK - 1 - at.y);
        return at;
    }

    /** The same cell, a number of whole blocks away. */
    public Cell plus(BlockKey blocks) { return new Cell(x + blocks.x() * PER_BLOCK, y + blocks.y() * PER_BLOCK, z + blocks.z() * PER_BLOCK); }

    /** Distance along the grid axes. */
    public int distance(Cell other) { return Math.abs(x - other.x) + Math.abs(y - other.y) + Math.abs(z - other.z); }
}
