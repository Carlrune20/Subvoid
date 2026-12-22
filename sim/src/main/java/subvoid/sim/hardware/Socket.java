package subvoid.sim.hardware;

/** What kind of part fits somewhere. */
public enum Socket {
    BOARD, PROCESSOR, MEMORY, CARD, SUPPLY, COOLER,
    /** Hard disks and solid state disks. */
    SATA,
    /** NVMe drives. */
    M2,
    /** Drives for floppies, discs and tapes. */
    BAY,
    /** What is in the drive of the bay with the same number. */
    MEDIA,
    /** Flash drives, in the front of the case. */
    USB
}
