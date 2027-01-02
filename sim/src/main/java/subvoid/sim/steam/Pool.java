package subvoid.sim.steam;

/** The water that fuel stands in. A pump keeps it from boiling, by sending it around through a steam generator. */
public final class Pool {
    /** Degrees. It gives hot water from the first one on, and as much as its pipes carry from the second one on. */
    public static final double COLD = 20, WARM = 100, HOT = 200, BOILS = 300;
    /** Joules that warm one block of water by one degree, and that boil it away. */
    private static final double MASS = 100, AWAY = 100_000;
    /** Watts that each block loses for each degree. */
    private static final double LOSS = 0.05;

    private double temperature = COLD, boiled;

    public double temperature() { return temperature; }

    public void set(double temperature) { this.temperature = Double.isFinite(temperature) ? Math.clamp(temperature, COLD, BOILS) : COLD; }

    /** The share of what its pipes could carry that is hot enough to go. */
    public double gives() { return Math.clamp((temperature - WARM) / (HOT - WARM), 0, 1); }

    /**
     * One tick.
     *
     * @param heat from the fuel, in watts
     * @param hot water that goes out and comes back cold, in milliliters
     * @return how many blocks of water boil away
     */
    public int tick(double heat, double hot, int blocks) {
        if (blocks == 0) return 0;
        double left = heat / Steam.TICKS - hot / 1000 * Steam.HEAT - LOSS * blocks * (temperature - COLD) / Steam.TICKS;
        temperature = Math.max(COLD, temperature + left / (MASS * blocks));
        if (temperature <= BOILS) return 0;
        boiled += (temperature - BOILS) * MASS * blocks;
        temperature = BOILS;
        int away = (int) (boiled / AWAY);
        boiled -= away * AWAY;
        return Math.min(away, blocks);
    }
}
