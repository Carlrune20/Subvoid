package subvoid.sim.faction;

import java.util.List;
import java.util.Random;

/** Luck that is the same whenever the same thing is asked for. */
final class Seeds {
    private Seeds() {}

    static Random random(long seed, long... what) {
        long h = seed;
        for (long each : what) h = mix(h ^ mix(each + 0x9E3779B97F4A7C15L));
        return new Random(mix(h));
    }

    static long mix(long h) {
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return h ^ h >>> 31;
    }

    static <T> T pick(List<T> from, Random random) { return from.get(random.nextInt(from.size())); }
}
