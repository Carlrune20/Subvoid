package subvoid.api;

/** Two ports connected inside one machine. For rotation, port {@code b} turns {@code ratio} times as fast as port {@code a}. */
public record Join(String a, String b, double ratio) {
    public Join {
        if (ratio == 0 || !Double.isFinite(ratio)) throw new IllegalArgumentException("Bad gear ratio " + ratio);
    }

    public static Join direct(String a, String b) { return new Join(a, b, 1); }
}
