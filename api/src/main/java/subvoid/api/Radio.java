package subvoid.api;

/** A wireless data link. Machines on the same channel hear each other within the shorter of their two ranges, in blocks. */
public record Radio(int channel, int range) {
    /** Most data one radio link carries each tick. */
    public static final long BANDWIDTH = 128;
}
