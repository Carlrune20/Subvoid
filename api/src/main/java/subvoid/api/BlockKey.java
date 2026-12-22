package subvoid.api;

/** A block position. */
public record BlockKey(int x, int y, int z) {
    public BlockKey next(Side side) { return new BlockKey(x + side.dx, y + side.dy, z + side.dz); }

    /** This position after the block at 0, 0 turns in place, in quarters clockwise seen from above. */
    public BlockKey turned(int quarters) {
        BlockKey at = this;
        for (int i = Math.floorMod(quarters, 4); i > 0; i--) at = new BlockKey(-at.z, at.y, at.x);
        return at;
    }

    public BlockKey plus(BlockKey other) { return new BlockKey(x + other.x, y + other.y, z + other.z); }

    public BlockKey minus(BlockKey other) { return new BlockKey(x - other.x, y - other.y, z - other.z); }
}
