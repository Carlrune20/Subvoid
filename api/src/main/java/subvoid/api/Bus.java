package subvoid.api;

/** What a port or link carries. */
public enum Bus {
    POWER, ROTATION, DATA,
    /** Disk drives that stand next to a computer. */
    USB,
    /** What pipes carry, in milliliters a tick. Steam counts as the water that it was. */
    WATER, STEAM;

    /** Whether its ports connect by touching each other, and not with wires. */
    public boolean touches() { return this == ROTATION || fluid(); }

    public boolean fluid() { return this == WATER || this == STEAM; }
}
