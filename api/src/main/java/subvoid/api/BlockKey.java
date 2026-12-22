package subvoid.api;

/** A block position. */
public record BlockKey(int x, int y, int z) {
    public BlockKey next(Side side) { return new BlockKey(x + side.dx, y + side.dy, z + side.dz); }
}
