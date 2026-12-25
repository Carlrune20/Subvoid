package subvoid.api;

/**
 * Two ports connected inside one machine.
 *
 * @param ratio for rotation, how many times as fast port {@code b} turns as port {@code a}
 * @param capacity for power, the most it passes on, in milliwatts
 * @param loose for rotation, whether the angle between the two can change, as in a machine that shifts
 */
public record Join(String a, String b, double ratio, long capacity, boolean loose) {
    public static final long UNLIMITED = Long.MAX_VALUE / 4;

    public Join {
        if (ratio == 0 || !Double.isFinite(ratio)) throw new IllegalArgumentException("Bad gear ratio " + ratio);
        if (capacity <= 0) throw new IllegalArgumentException("Bad capacity " + capacity);
    }

    public Join(String a, String b, double ratio, long capacity) { this(a, b, ratio, capacity, false); }

    public static Join direct(String a, String b) { return new Join(a, b, 1, UNLIMITED); }

    public static Join gear(String a, String b, double ratio) { return new Join(a, b, ratio, UNLIMITED); }

    public static Join loose(String a, String b, double ratio) { return new Join(a, b, ratio, UNLIMITED, true); }

    public static Join limited(String a, String b, long capacity) { return new Join(a, b, 1, capacity); }
}
