package subvoid.sim.steam;

/** Units for water and steam. One milliliter is always the same water, whether it is steam or not. */
public final class Steam {
    public static final int TICKS = 20;
    /** Heat that turns one liter into steam, in joules, which is also what a turbine can get out of it. */
    public static final double HEAT = 1000;
    /** Stress units in one watt that turns something. */
    public static final double STRESS = 10;

    private Steam() {}

    /** Milliliters that this much heat boils in a tick. */
    public static double boiled(double watts) { return watts / HEAT * 1000 / TICKS; }

    public static double watts(double milliliters) { return milliliters * TICKS / 1000 * HEAT; }

    public static double liters(double milliliters) { return milliliters * TICKS / 1000; }
}
