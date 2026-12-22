package subvoid.api;

/** A world position on the wire grid. There are {@value #PER_BLOCK} cells along each block edge, so a cell is 2x2x2 pixels. */
public record Cell(int x, int y, int z) {
    public static final int PER_BLOCK = 8;

    public Cell next(Side side) { return new Cell(x + side.dx, y + side.dy, z + side.dz); }

    public BlockKey block() {
        return new BlockKey(Math.floorDiv(x, PER_BLOCK), Math.floorDiv(y, PER_BLOCK), Math.floorDiv(z, PER_BLOCK));
    }

    /** Distance along the grid axes. */
    public int distance(Cell other) { return Math.abs(x - other.x) + Math.abs(y - other.y) + Math.abs(z - other.z); }
}
