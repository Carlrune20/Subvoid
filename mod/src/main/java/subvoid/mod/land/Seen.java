package subvoid.mod.land;

import subvoid.sim.land.Land;

/** The places looked at last. The game asks for height, dampness and slope of the same places one after another, and working them out takes a while. */
final class Seen {
    private static final int SIDE = 64;
    /** Each thread that makes land has its own. */
    private static final ThreadLocal<Seen> SEEN = ThreadLocal.withInitial(Seen::new);

    private final Land[] lands = new Land[SIDE * SIDE];
    private final int[] xs = new int[SIDE * SIDE], zs = new int[SIDE * SIDE];
    private final Land.Ground[] grounds = new Land.Ground[SIDE * SIDE];

    private Seen() {}

    static Land.Ground at(Land land, int x, int z) {
        Seen seen = SEEN.get();
        // Most places are four blocks apart
        int i = Math.floorMod((x >> 2) + (x & 3) * 17, SIDE) * SIDE + Math.floorMod((z >> 2) + (z & 3) * 17, SIDE);
        if (seen.xs[i] != x || seen.zs[i] != z || !land.equals(seen.lands[i])) {
            seen.grounds[i] = land.at(x, z);
            seen.lands[i] = land;
            seen.xs[i] = x;
            seen.zs[i] = z;
        }
        return seen.grounds[i];
    }
}
