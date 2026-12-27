package subvoid.sim.light;

/** When a cracked light goes dark for a moment. It mostly shines, and stutters now and then. */
public final class Flicker {
    /** The shortest time that it stays on or off, in ticks, so that many of them do not slow the game down. */
    private static final int STEP = 4;
    /** Steps in a stretch of time that is either calm or not, one in how many is not, and how often it is dark in those. */
    private static final int STRETCH = 8, CALM = 4;
    private static final double DARK = 0.45;

    private Flicker() {}

    /** @param light a number that sets this light apart, so that they do not all flicker together */
    public static boolean dark(long light, long tick) {
        long step = Math.floorDiv(tick, STEP);
        return chance(light, Math.floorDiv(step, STRETCH) * 2) < 1.0 / CALM && chance(light, step * 2 + 1) < DARK;
    }

    /** The same number between 0 and 1 for the same light and moment. */
    private static double chance(long light, long moment) {
        long x = light * 0x9E3779B97F4A7C15L ^ moment * 0xC2B2AE3D27D4EB4FL;
        x = (x ^ x >>> 30) * 0xBF58476D1CE4E5B9L;
        x = (x ^ x >>> 27) * 0x94D049BB133111EBL;
        return ((x ^ x >>> 31) >>> 11) * 0x1p-53;
    }
}
