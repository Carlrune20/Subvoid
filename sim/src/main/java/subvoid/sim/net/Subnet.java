package subvoid.sim.net;

/**
 * Addresses that start with the same bits.
 *
 * @param first the lowest of them
 * @param length how many bits are the same
 */
public record Subnet(Ip first, int length) {
    static final int WIDEST = 8, NARROWEST = 30, SINGLE = 32;

    public Subnet { first = new Ip(first.bits() & mask(length)); }

    /** The subnet that a text such as 10.37.1.0/24 says, or null. Any address in it will do. */
    public static Subnet parse(String text) {
        String[] parts = text.split("/", -1);
        Ip ip = Ip.parse(parts[0]);
        if (parts.length != 2 || ip == null || !parts[1].matches("[1-9][0-9]?")) return null;
        int length = Integer.parseInt(parts[1]);
        return length < WIDEST || length > NARROWEST ? null : new Subnet(ip, length);
    }

    private static int mask(int length) { return -1 << 32 - length; }

    public boolean contains(Ip ip) { return (ip.bits() & mask(length)) == first.bits(); }

    /** How many addresses it has. */
    int size() { return 1 << SINGLE - length; }

    /** The address that reaches everyone in it. */
    public Ip everyone() { return first.plus(size() - 1); }

    /** Whether a computer can have this address. */
    public boolean usable(Ip ip) { return contains(ip) && !ip.equals(first) && !ip.equals(everyone()); }

    @Override public String toString() { return first + "/" + length; }
}
