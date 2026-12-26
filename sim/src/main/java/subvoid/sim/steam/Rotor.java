package subvoid.sim.steam;

/**
 * The turning part of a turbine. It is heavy, so its speed changes slowly. Steam pushes it hardest while it stands still and not at all at twice its
 * best speed. In between, it does the most work at its best speed.
 */
public final class Rotor {
    /** In turns a minute. */
    public static final double BEST = 240;
    /** Most steam that one row takes, in milliliters a tick, which is 25 liters a second. */
    public static final double INTAKE = 1250;
    public static final int STAGES = 4;
    /** Share of the work in its steam that each stage takes out of what the one before left. */
    private static final double SHARE = 0.4;
    /** How much of the work is left if steam blows out into the open instead of going to a condenser. */
    private static final double CHOKED = 0.7;
    /** The governor takes steam away from this speed on, and all of it at the second one, compared to the best speed. */
    private static final double HELD = 1.15, SHUT = 1.5;
    /** Torque that speeds it up by one turn a minute in a tick, and torque of its bearings for each stage. */
    private static final double WEIGHT = 160, FRICTION = 0.5;
    /** What its weight can hold for a moment, in stress units for each turn a minute. */
    public static final double GRIP = 400;
    /** Clients hear of every new speed, so it changes in steps. */
    private static final double STEP = 4;

    private double speed, shown;

    /** Share of the work that a row of this many stages gets out of steam. */
    public static double efficiency(int stages) { return 1 - Math.pow(1 - SHARE, Math.min(stages, STAGES)); }

    /** In turns a minute, in steps. */
    public double speed() { return shown; }

    public double exact() { return speed; }

    public void speed(double exact) {
        speed = Double.isFinite(exact) ? Math.clamp(exact, 0, 2 * BEST) : 0;
        shown = Math.round(speed / STEP) * STEP;
    }

    /** What it wants to take in, in milliliters a tick, with its valve open by this share. */
    public double wants(double valve) { return INTAKE * valve * Math.clamp((SHUT - speed / BEST) / (SHUT - HELD), 0, 1); }

    /**
     * One tick.
     *
     * @param steam that came in
     * @param condensed share of it that a condenser takes
     * @param load torque that the shaft takes from it
     * @return the work that the steam did, in watts
     */
    public double tick(double steam, int stages, double condensed, double load) {
        double most = Steam.watts(steam) * efficiency(stages) * (CHOKED + (1 - CHOKED) * condensed);
        double torque = most * Steam.STRESS / BEST * Math.max(0, 2 - speed / BEST), drag = speed > 0 ? FRICTION * stages : 0;
        speed = Math.max(0, speed + (torque - load - drag) / WEIGHT);
        // Clearly past a step, so that it does not go back and forth
        if (Math.abs(speed - shown) > 0.75 * STEP) shown = Math.round(speed / STEP) * STEP;
        return torque * speed / Steam.STRESS;
    }
}
