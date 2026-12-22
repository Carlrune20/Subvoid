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
    public Side turned(int quarters) {
        Side side = this;
        for (int i = Math.floorMod(quarters, 4); i > 0; i--) side = switch (side) {
            case NORTH -> EAST;
            case EAST -> SOUTH;
            case SOUTH -> WEST;
            case WEST -> NORTH;
            default -> side;
        };
        return side;
    }

    /** This side after its block tips the way a block state file's x does: the front goes down, in quarters. */
    public Side tipped(int quarters) {
        Side side = this;
        for (int i = Math.floorMod(quarters, 4); i > 0; i--) side = switch (side) {
            case NORTH -> DOWN;
            case DOWN -> SOUTH;
            case SOUTH -> UP;
            case UP -> NORTH;
            default -> side;
        };
        return side;
    }

    public static Side of(int ordinal) { return ALL[ordinal]; }
}
