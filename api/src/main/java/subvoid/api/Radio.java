package subvoid.api;

/**
 * A wireless data link. Two machines hear each other within the shorter of their two ranges, in blocks, if they are on the same channel,
 * or if one of them is the access point of a network and the other knows its name and key.
 *
 * @param channel its channel, or 0 if it belongs to a network with a name
 * @param network the name of that network
 * @param point whether it is an access point of it
 */
public record Radio(int channel, int range, String network, String key, boolean point) {
    /** One that everyone on its channel hears. */
    public Radio(int channel, int range) { this(channel, range, "", "", false); }

    public boolean fits(Radio other) { return channel == other.channel && network.equals(other.network) && key.equals(other.key) && (network.isEmpty() || point || other.point); }

    /** Most data one radio link carries each tick. */
    public static final long BANDWIDTH = 256;
}
