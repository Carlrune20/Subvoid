package subvoid.api;

import java.util.List;

/**
 * Anything with ports. Each tick runs data, then control, then power, then rotation, so a machine that turns power into
 * rotation and back again always works from the previous tick.
 */
public interface Machine {
    /** Whether it works right now. A network stands still while all of its machines sleep. */
    default boolean awake() { return true; }

    /** Must stay the same until the machine is added again. */
    List<Port> ports();

    /** Must stay the same until the machine is added again. */
    default List<Join> joins() { return List.of(); }

    /** This machine's name on a data network. */
    default String address() { return ""; }

    /** Links this machine's first data port by radio, or null. Must stay the same until the machine is added again. */
    default Radio radio() { return null; }

    /** Whether it passes on frames to a machine with this address, which is not on these wires. */
    default boolean reaches(String address) { return false; }

    /** Data has arrived. */
    default void receive(String port, Frame frame) {}

    /** A frame for someone else went past, on a wire that this machine is on too. */
    default void overhear(String port, Frame frame) {}

    /** Decide what to do this tick, and send any data. Sent frames travel next tick. */
    default void control(Outbox outbox) {}

    default PowerSpec power(String port) { return PowerSpec.NONE; }

    default void powered(String port, PowerResult result) {}

    /** What a port for water or steam does this tick, in milliliters. */
    default PowerSpec flow(String port) { return PowerSpec.NONE; }

    default void flowed(String port, PowerResult result) {}

    /** How its ports for water or steam are one, or null if each is for itself. Must stay the same until the machine is added again. */
    default Pipe pipe(Bus bus) { return null; }

    /** Ticks that passed while this machine was unloaded and still have to be made up for. */
    default int owed() { return 0; }

    /** This many owed ticks have now been run through {@link #power} and {@link #powered}. */
    default void repaid(int ticks) {}

    /** A join carried all it can this tick, and something beyond it still wants more. */
    default void overloaded(Join join) {}

    default RotationSpec rotation(String port) { return RotationSpec.NONE; }

    default void rotated(String port, RotationResult result) {}

    /**
     * How a port stands after this tick, right after {@link #rotated}. Shafts that touch and wheels that mesh stand so that they fit together.
     *
     * @param angle in degrees, by the right hand about the positive axis. It counts on past a full turn
     */
    default void turned(String port, double rpm, double angle) {}

    /** Teeth of a cogwheel on the shaft of its first rotation port, or 0. Must stay the same until the machine is added again. */
    default int teeth() { return 0; }

    /** Shafts inside this machine that nothing outside touches, but chains and joins reach. They work like rotation ports. Must stay the same until the machine is added again. */
    default List<Port> inner() { return List.of(); }

    /** The chains on its wheels. Must stay the same until the machine is added again. */
    default List<Chain.Link> links() { return List.of(); }

    /** The most torque that the shaft of this port trades with one cogwheel or chain near it, this tick. */
    default void meshed(String port, double torque) {}

    /** Sends frames from one of the machine's data ports. */
    interface Outbox {
        void send(String port, Frame frame);
    }
}
