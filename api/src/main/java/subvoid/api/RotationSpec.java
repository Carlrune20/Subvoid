package subvoid.api;

/**
 * What a rotation port does this tick.
 *
 * @param rpm speed a source wants to turn at. The sign gives the direction.
 * @param torque most torque the source can give, in stress units for each turn a minute
 * @param load torque this port needs to keep turning
 * @param hand whether a person turns it. That only counts while no machine turns the same shafts
 */
public record RotationSpec(double rpm, double torque, double load, boolean hand) {
    public static final RotationSpec NONE = new RotationSpec(0, 0, 0);

    public RotationSpec(double rpm, double torque, double load) { this(rpm, torque, load, false); }

    public static RotationSpec byHand(double rpm, double torque) { return new RotationSpec(rpm, torque, 0, true); }
}
