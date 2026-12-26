package subvoid.sim.sky;

/** Where the sun stands, and how much of its light falls on a table of solar panels. X is east and z is south, as in the game. */
public final class Sun {
    /** The sun never climbs higher than this, in radians. It stays low, so it is in view and shadows are long all day. */
    public static final double HIGHEST = Math.toRadians(52);
    /** How far a table of panels leans from lying flat, in radians. */
    public static final double LEAN = Math.toRadians(45);
    /** What falls on a panel from all over the sky, even if the sun does not reach it. */
    private static final double SCATTERED = 0.15;
    /** Closer to the horizon than this the air takes away some of the light. */
    private static final double LOW = 0.2;

    private Sun() {}

    /** A direction, one long. */
    public record Way(double x, double y, double z) {
        double dot(Way other) { return x * other.x + y * other.y + z * other.z; }

        /** Its compass bearing in degrees: 0 is north, 90 east, 180 south and 270 west. */
        public double bearing() { return (Math.toDegrees(Math.atan2(x, -z)) + 360) % 360; }
    }

    /** @param angle how far the sun has gone since noon, in radians */
    public static Way at(double angle) { return new Way(-Math.sin(angle), Math.cos(angle) * Math.sin(HIGHEST), Math.cos(angle) * Math.cos(HIGHEST)); }

    /** The way that a table looks which is turned to a bearing. */
    public static Way facing(double bearing) {
        double turned = Math.toRadians(bearing);
        return new Way(Math.sin(turned) * Math.sin(LEAN), Math.cos(LEAN), -Math.cos(turned) * Math.sin(LEAN));
    }

    /**
     * Light on a table, from 0 to 1.
     *
     * @param lit share of its panels that see the sun
     */
    public static double light(Way sun, double bearing, double lit) {
        if (sun.y <= 0) return 0;
        return Math.min(1, sun.y / LOW) * (SCATTERED + (1 - SCATTERED) * lit * Math.max(0, sun.dot(facing(bearing))));
    }

    /** The shortest way to turn from one bearing to another, in degrees. */
    public static double turn(double from, double to) { return Math.IEEEremainder(to - from, 360); }
}
