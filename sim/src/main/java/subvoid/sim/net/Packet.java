package subvoid.sim.net;

/**
 * A message that can cross routers. On its way over a wire it is the body of a frame.
 *
 * @param left how many more routers it can cross
 * @param topic what the frame would have if both ends were on one network
 */
public record Packet(Ip from, Ip to, int left, String topic, String body) {
    /** The topic of frames that carry one. */
    public static final String TOPIC = "ip";
    public static final int MOST = 9;

    /** What a frame carries, or null if that is damaged. */
    public static Packet parse(String text) {
        String[] parts = text.split(" ", 5);
        if (parts.length != 5 || !parts[2].matches("[0-9]")) return null;
        Ip from = Ip.parse(parts[0]), to = Ip.parse(parts[1]);
        return from == null || to == null ? null : new Packet(from, to, Integer.parseInt(parts[2]), parts[3], parts[4]);
    }

    Packet passed() { return new Packet(from, to, left - 1, topic, body); }

    public Packet answer(Ip self, String topic, String body) { return new Packet(self, from, MOST, topic, body); }

    @Override public String toString() { return from + " " + to + " " + left + " " + topic + " " + body; }
}
