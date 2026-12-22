package subvoid.api;

/** @param effort share of the available torque in use, 0 to 1. A stalled group reports 1. */
public record RotationResult(double rpm, double effort, State state) {
    /** STALLED means too much load. JAMMED means the gears or sources fight each other. */
    public enum State { IDLE, TURNING, STALLED, JAMMED }

    public static final RotationResult IDLE = new RotationResult(0, 0, State.IDLE);
}
