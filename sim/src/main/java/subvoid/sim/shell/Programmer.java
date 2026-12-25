package subvoid.sim.shell;

import subvoid.sim.hardware.Chip;

/** A place where a computer can change the firmware of a microcontroller. */
public interface Programmer {
    /** The microcontroller in it, or null. */
    Chip chip();

    Firmware firmware();

    /** Only while there is a chip. */
    void flash(Firmware firmware);
}
