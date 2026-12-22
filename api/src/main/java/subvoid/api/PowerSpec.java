package subvoid.api;

/**
 * What a power port offers and wants this tick, in milliwatts.
 *
 * @param supply most it can generate
 * @param demand most it can use
 * @param priority higher numbers are served first when power is short
 * @param discharge most a battery can give
 * @param charge most a battery can take
 */
public record PowerSpec(long supply, long demand, int priority, long discharge, long charge) {
    public static final PowerSpec NONE = new PowerSpec(0, 0, 0, 0, 0);

    public static PowerSpec source(long supply) { return new PowerSpec(supply, 0, 0, 0, 0); }

    public static PowerSpec load(long demand, int priority) { return new PowerSpec(0, demand, priority, 0, 0); }

    public static PowerSpec battery(long discharge, long charge) { return new PowerSpec(0, 0, 0, discharge, charge); }
}
