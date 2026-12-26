package subvoid.sim.net;

/** An IPv4 address. */
public record Ip(int bits) {
    /** The address that a text says, or null if it is something else. */
    public static Ip parse(String text) {
        String[] parts = text.split("\\.", -1);
        if (parts.length != 4) return null;
        int bits = 0;
        for (String part : parts) {
            if (!part.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(part) > 255) return null;
            bits = bits << 8 | Integer.parseInt(part);
        }
        return new Ip(bits);
    }

    public Ip plus(int more) { return new Ip(bits + more); }

    @Override public String toString() { return (bits >>> 24) + "." + (bits >> 16 & 255) + "." + (bits >> 8 & 255) + "." + (bits & 255); }
}
