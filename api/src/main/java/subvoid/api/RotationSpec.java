package subvoid.api;

/**
 * What a rotation port does this tick.
 *
 * @param rpm speed a source wants to turn at. The sign gives the direction.
 * @param torque most torque the source can give, in newton metres
 * @param load torque this port needs to keep turning
 */
public record RotationSpec(double rpm, double torque, double load) {
    public static final RotationSpec NONE = new RotationSpec(0, 0, 0);
}
