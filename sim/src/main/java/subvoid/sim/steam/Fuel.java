package subvoid.sim.steam;

/**
 * Four fuel rods that stand in a pool of water. Neutrons only make other fuel react after water has slowed them down, so fuel reacts with fuel that
 * stands on the other side of one block of water. A control rod in that water catches them.
 *
 * <p>The hotter fuel is, the more it gives to the water around it. Above {@link #DRY_OUT} a skin of steam forms on it, which keeps the water away. Then it
 * gives less instead of more, and gets hotter until someone lowers the control rods.
 */
public final class Fuel {
    /** Heat of full fuel that reacts with one other, in watts. It gives 3 times as much with two of them, 6 with three and 10 with four. */
    public static final double HEAT = 600;
    /** Degrees. */
    public static final double COLD = 20, DRY_OUT = 600, ALARM = 750, MELTS = 1200;
    /** Watts for each degree that go through each side that is in water, and which part of it goes through steam. */
    private static final double SIDE = 3.2, STEAM = 0.35;
    /** What is lost without water, in watts for each degree. */
    private static final double AIR = 0.3;
    /** Joules that warm it by one degree. */
    private static final double MASS = 500;
    /** How much of the usual heat goes on without a reaction, and how fast that fades, in ticks. */
    private static final double DECAY = 0.06;
    private static final int FADES = 1200;
    /** A rod lasts this many ticks with three others around it: two hours. */
    public static final int LIFE = 144_000;

    private double temperature = COLD, decay;

    public double temperature() { return temperature; }

    public double decay() { return decay; }

    public void set(double temperature, double decay) {
        this.temperature = Double.isFinite(temperature) ? Math.clamp(temperature, COLD, 2 * MELTS) : COLD;
        this.decay = Double.isFinite(decay) ? Math.max(0, decay) : 0;
    }

    /**
     * Heat of the reaction, in watts.
     *
     * @param rods share of its places that have a rod
     * @param links how much other fuel its neutrons reach, from 0 to 4
     */
    public static double heat(double rods, double links) { return rods * HEAT * links * (links + 1) / 2; }

    /**
     * One tick.
     *
     * @param heat of the reaction, in watts
     * @param sides how many of them are in water
     * @param water its temperature
     * @return what goes into the water, in watts
     */
    public double tick(double heat, int sides, double water) {
        decay += (DECAY * heat - decay) / FADES;
        double given = SIDE * sides * (temperature - water) * (temperature > DRY_OUT ? STEAM : 1);
        temperature = Math.max(COLD, temperature + (heat + decay - given - AIR * (temperature - COLD)) / Steam.TICKS / MASS);
        return given;
    }
}
