package subvoid.api;

/** A block face. The order matches Minecraft's own directions, so the two convert by ordinal. */
public enum Side {
    DOWN(0, -1, 0), UP(0, 1, 0), NORTH(0, 0, -1), SOUTH(0, 0, 1), WEST(-1, 0, 0), EAST(1, 0, 0);

    private static final Side[] ALL = values();
    public final int dx, dy, dz;

    Side(int dx, int dy, int dz) {
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
    }

    public Side opposite() { return ALL[ordinal() ^ 1]; }

    /** This side after a turn about the vertical axis, in quarters clockwise seen from above. */
    public Side turned(int quarters) { return about(UP, quarters); }

    /** This side after its block tips the way a block state file's x does: the front goes down, in quarters. */
    public Side tipped(int quarters) { return about(EAST, quarters); }

    /** This side after its block turns about any axis, in quarters clockwise for someone who looks at the front of the axis. */
    public Side about(Side axis, int quarters) {
        BlockKey at = new BlockKey(dx, dy, dz).about(axis, quarters);
        for (Side side : ALL) if (side.dx == at.x() && side.dy == at.y() && side.dz == at.z()) return side;
        throw new AssertionError();
    }

    public static Side of(int ordinal) { return ALL[ordinal]; }
}
