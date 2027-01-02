package subvoid.sim.land;

/** Smooth random hills on a flat map. One size of hill per call, and the same seed always gives the same hills. */
public final class Noise {
    /** Brings the highest hills close to 1. */
    private static final double STRETCH = 1.45;

    private static final double TURN = 2.4;

    private final long seed;

    public Noise(long seed) { this.seed = seed; }

    /** Height between about -1 and 1, and how it changes per block along x and z. */
    record Point(double value, double x, double z) {
        double slope() { return Math.sqrt(x * x + z * z); }
    }

    /** The hills of one layer, where {@code size} is the distance in blocks from one hill to the next. */
    Point at(int layer, double size, double blockX, double blockZ) {
        // Each layer is turned another way, because the hills line up a little with the squares they are made in
        double turnX = Math.cos(layer * TURN), turnZ = Math.sin(layer * TURN), x = (blockX * turnX - blockZ * turnZ) / size, z = (blockX * turnZ + blockZ * turnX) / size;
        long left = (long) Math.floor(x), back = (long) Math.floor(z);
        double u = x - left, v = z - back;
        double a = angle(layer, left, back), b = angle(layer, left + 1, back), c = angle(layer, left, back + 1), d = angle(layer, left + 1, back + 1);
        double ax = Math.cos(a), az = Math.sin(a), bx = Math.cos(b), bz = Math.sin(b), cx = Math.cos(c), cz = Math.sin(c), dx = Math.cos(d), dz = Math.sin(d);
        double na = ax * u + az * v, nb = bx * (u - 1) + bz * v, nc = cx * u + cz * (v - 1), nd = dx * (u - 1) + dz * (v - 1);
        double su = fade(u), sv = fade(v), tu = steep(u), tv = steep(v), all = na - nb - nc + nd;
        double value = na + su * (nb - na) + sv * (nc - na) + su * sv * all;
        double toX = ax + su * (bx - ax) + sv * (cx - ax) + su * sv * (ax - bx - cx + dx) + tu * (nb - na + sv * all);
        double toZ = az + su * (bz - az) + sv * (cz - az) + su * sv * (az - bz - cz + dz) + tv * (nc - na + su * all);
        return new Point(value * STRETCH, (toX * turnX + toZ * turnZ) * STRETCH / size, (toZ * turnX - toX * turnZ) * STRETCH / size);
    }

    public double value(int layer, double size, double x, double z) { return at(layer, size, x, z).value; }

    private static double fade(double t) { return t * t * t * (t * (t * 6 - 15) + 10); }

    private static double steep(double t) { return 30 * t * t * (t * (t - 2) + 1); }

    private double angle(int layer, long x, long z) {
        long h = seed + layer * 0x9E3779B97F4A7C15L;
        h = (h ^ x * 0xC2B2AE3D27D4EB4FL) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 29 ^ z * 0x165667B19E3779F9L) * 0x94D049BB133111EBL;
        return (h ^ h >>> 32) * (2 * Math.PI / 0x1p64);
    }
}
