package subvoid.sim.guard;

/** How fast a guard becomes aware of someone. Awareness goes from 0 to 1, and from 1 on they know. */
public final class Notice {
    /** How far guards see, in blocks, and how far to each side, in degrees. Those who expect trouble see more. */
    private static final double FAR = 40, FARTHER = 60, SIDE = 70, WIDER = 100;
    /** Closer than this they notice anyone, wherever they look. */
    private static final double TOUCH = 2;
    private static final double SLOWEST = 0.012, FASTEST = 0.22, DARK = 0.2, STILL = 0.55, EDGE = 0.35;
    /** Awareness that goes away with each tick out of sight. */
    public static final double FORGETS = 0.004;
    /** Aware enough to stop and wonder. */
    public static final double WONDERS = 0.4;

    private Notice() {}

    /**
     * What one tick of having someone in the line of sight adds.
     *
     * @param distance in blocks
     * @param angle between where the guard looks and where the other is, in degrees
     * @param light around the other, from 0 to 15
     * @param visible how much there is to see of them. 1 is someone who stands in the open
     * @param moves whether they move
     * @param alert whether the guard expects trouble
     */
    public static double seen(double distance, double angle, double light, double visible, boolean moves, boolean alert) {
        double far = alert ? FARTHER : FAR, side = alert ? WIDER : SIDE;
        if (distance < TOUCH) return FASTEST;
        if (distance > far || Math.abs(angle) > side) return 0;
        double near = 1 - distance / far, middle = 1 - (1 - EDGE) * Math.abs(angle) / side, lit = DARK + (1 - DARK) * Math.clamp(light / 15, 0, 1);
        return Math.min(FASTEST, (SLOWEST + (FASTEST - SLOWEST) * near * near) * middle * lit * Math.max(0, visible) * (moves ? 1 : STILL) * (alert ? 2 : 1));
    }

    /** How clearly a sound is heard, from 0 to 1. @param reach how far it carries, in blocks */
    public static double heard(double distance, double reach) { return Math.clamp(1 - distance / reach, 0, 1); }
}
