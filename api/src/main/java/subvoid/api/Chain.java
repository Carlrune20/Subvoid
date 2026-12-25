package subvoid.api;

/** The rules for a chain between two bare shafts. It turns both at the same speed and the same way. */
public final class Chain {
    /** Longest distance between two shafts, in blocks. */
    public static final int REACH = 16;
    /** How far the chain runs from the middle of each shaft, in blocks. */
    public static final double RADIUS = 5 / 16.0;

    private Chain() {}

    /** Whether a chain can go this way from a shaft with one end on this side to another that is parallel to it. */
    public static boolean fits(Side shaft, BlockKey way) {
        long square = (long) way.x() * way.x() + (long) way.y() * way.y() + (long) way.z() * way.z();
        return shaft.dx * way.x() + shaft.dy * way.y() + shaft.dz * way.z() == 0 && square > 0 && square <= REACH * REACH;
    }

    /**
     * Reads the way to the other shaft, such as {@code 0 4 0} for four blocks up.
     *
     * @throws IllegalArgumentException if it is something else
     */
    public static BlockKey parse(String text) {
        String[] parts = text.strip().split("[ ,]+");
        try {
            if (parts.length == 3) return new BlockKey(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        } catch (NumberFormatException e) {
            // Falls through to the same message.
        }
        throw new IllegalArgumentException("A chain needs the way to the other shaft, such as 0 4 0");
    }
}
