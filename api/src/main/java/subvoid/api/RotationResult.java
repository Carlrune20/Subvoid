package subvoid.api;

/**
 * How a rotation port turns.
 *
 * @param effort share of the available torque in use, 0 to 1. A stalled group reports 1.
 * @param torque what comes in from the shafts and gears that this one touches. Negative if it goes out to them.
 * @param hand whether people turn it, and not a machine
 * @param stress what everything on these shafts takes together, in stress units: torque times speed, which gears do not change
 * @param capacity the most that the sources can give at this speed, in stress units
 */
public record RotationResult(double rpm, double effort, State state, double torque, boolean hand, double stress, double capacity) {
    /** STALLED means too much load. JAMMED means the gears or sources fight each other. */
    public enum State { IDLE, TURNING, STALLED, JAMMED }

    public static final RotationResult IDLE = new RotationResult(0, 0, State.IDLE, 0, false, 0, 0);
}
