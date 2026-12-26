package subvoid.api;

/**
 * What a power port offers and wants this tick, in milliwatts, or a port for water or steam, in milliliters.
 *
 * @param supply most it can generate
 * @param demand most it can use
 * @param priority higher numbers are served first when power is short
 * @param discharge most a battery can give
 * @param charge most a battery can take
 * @param pressed for water, whether it is under pressure. If something on the same pipes wants it under pressure, only what comes under pressure flows there
 */
public record PowerSpec(long supply, long demand, int priority, long discharge, long charge, boolean pressed) {
    public PowerSpec(long supply, long demand, int priority, long discharge, long charge) { this(supply, demand, priority, discharge, charge, false); }

    public static final PowerSpec NONE = new PowerSpec(0, 0, 0, 0, 0);

    public static PowerSpec source(long supply) { return new PowerSpec(supply, 0, 0, 0, 0); }

    public static PowerSpec load(long demand, int priority) { return new PowerSpec(0, demand, priority, 0, 0); }

    public PowerSpec underPressure() { return new PowerSpec(supply, demand, priority, discharge, charge, true); }

    public static PowerSpec battery(long discharge, long charge) { return new PowerSpec(0, 0, 0, discharge, charge); }
}
