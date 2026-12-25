package subvoid.api;

import java.util.List;

/**
 * Anything with ports. Each tick runs data, then control, then power, then rotation, so a machine that turns power into
 * rotation and back again always works from the previous tick.
 */
public interface Machine {
    /** Must stay the same until the machine is added again. */
    List<Port> ports();

    /** Must stay the same until the machine is added again. */
    default List<Join> joins() { return List.of(); }

    /** This machine's name on a data network. */
    default String address() { return ""; }

    /** Links this machine's first data port by radio, or null. Must stay the same until the machine is added again. */
    default Radio radio() { return null; }

    /** Data has arrived. */
    default void receive(String port, Frame frame) {}

    /** Decide what to do this tick, and send any data. Sent frames travel next tick. */
    default void control(Outbox outbox) {}

    default PowerSpec power(String port) { return PowerSpec.NONE; }

    default void powered(String port, PowerResult result) {}

    /** Ticks that passed while this machine was unloaded and still have to be made up for. */
    default int owed() { return 0; }

    /** This many owed ticks have now been run through {@link #power} and {@link #powered}. */
    default void repaid(int ticks) {}

    /** A join carried all it can this tick, and something beyond it still wants more. */
    default void overloaded(Join join) {}

    default RotationSpec rotation(String port) { return RotationSpec.NONE; }

    default void rotated(String port, RotationResult result) {}

    /** Teeth of a cogwheel on the shaft of its first rotation port, or 0. Must stay the same until the machine is added again. */
    default int teeth() { return 0; }

    /** The way to the block whose first rotation port a chain ties to this one's, or null. The other has to agree. Must stay the same until the machine is added again. */
    default BlockKey chained() { return null; }

    /** The most torque that its shaft trades with one cogwheel near it, this tick. */
    default void meshed(double torque) {}

    /** Sends frames from one of the machine's data ports. */
    interface Outbox {
        void send(String port, Frame frame);
    }
}
