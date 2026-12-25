package subvoid.sim.land;

/**
 * The shape of the overworld as a map of heights: wide lowlands, long mountain ranges with foothills, terraced highlands, a few rivers and lakes, and no oceans.
 * Everything is a formula of the place, so any piece of the world can be made on its own. Sizes are in blocks.
 */
public final class Land {
    /** The height of the water in rivers and lakes. It is far below the usual 63, which leaves more room for mountains. */
    public static final int WATER = 0;
    /** Nothing but water is lower than this. */
    private static final double LOWEST_LAND = 3;
    private static final double HIGHEST = 304;

    private static final double RANGE_EVERY = 3600, RANGE_WIDTH = 620, FOOTHILLS_WIDTH = 1250, RANGE_HEIGHT = 226;
    private static final double RIVER_EVERY = 3000, RIVER_WIDTH = 10, VALLEY_WIDTH = 190, RIVER_DEPTH = 5;
    private static final double LAKE_SIZE = 560, LAKE_DEPTH = 16;
    private static final double TERRACE = 17;

    /** Each kind of hill has a number of its own, so that none repeats another. */
    private static final int WARP_X = 1, WARP_Z = 2, PLAIN = 3, UPLAND = 7, RANGE = 8, RANGE_ENDS = 9, PEAKS = 10, RIDGES = 11, HILLS = 20, RIVER = 23, RIVER_ENDS = 24, LAKE = 25, LAKE_PLACES = 26, TERRACES = 27, UNEVEN = 30;

    private final Noise noise;

    public Land(long seed) { noise = new Noise(seed); }

    /** The height of the ground, and how broken it is, from 0 for smooth ground to 1 for cliffs. */
    public record Ground(double height, double rough) {}

    public Ground at(double blockX, double blockZ) {
        // Everything is bent a little, so that nothing runs straight
        double x = blockX + 260 * noise.value(WARP_X, 1100, blockX, blockZ) + 45 * noise.value(WARP_X, 240, blockX, blockZ);
        double z = blockZ + 260 * noise.value(WARP_Z, 1100, blockX, blockZ) + 45 * noise.value(WARP_Z, 240, blockX, blockZ);

        double height = 15 + 9 * noise.value(PLAIN, 800, x, z) + 5 * noise.value(PLAIN + 1, 270, x, z) + 1.6 * noise.value(PLAIN + 2, 75, blockX, blockZ);
        double upland = smooth(0.0, 0.55, noise.value(UPLAND, 4600, x, z));
        height += upland * (30 + 14 * noise.value(HILLS, 520, x, z));

        // A range follows the line where the noise is 0. Its value divided by its slope is about the distance to that line
        double crest = distance(noise.at(RANGE, RANGE_EVERY, x, z));
        double here = smooth(-0.25, 0.25, noise.value(RANGE_ENDS, 4200, x, z));
        double foothills = here * smooth(FOOTHILLS_WIDTH, 0, crest), mountain = here * smooth(RANGE_WIDTH, 0, crest);
        double hills = 0.5 + 0.35 * noise.value(HILLS + 1, 330, x, z) + 0.25 * noise.value(HILLS + 2, 130, x, z);
        height += foothills * 58 * hills;
        if (mountain > 0) height += mountain * (0.35 + 0.65 * mountain) * RANGE_HEIGHT * (0.78 + 0.42 * noise.value(PEAKS, 1000, x, z)) * (0.12 + 1.12 * ridges(x, z));

        // Flat steps with cliffs between them, in dry highlands
        double terraced = smooth(0.18, 0.4, noise.value(TERRACES, 3300, x, z)) * (1 - smooth(0.1, 0.45, mountain));
        if (terraced > 0) {
            double raised = height + terraced * (24 + 34 * noise.value(TERRACES + 1, 620, x, z) + 9 * noise.value(TERRACES + 2, 170, x, z));
            double step = Math.floor(raised / TERRACE), part = raised / TERRACE - step;
            height = mix(height, (step + 0.15 * part + 0.85 * smooth(0.80, 0.95, part)) * TERRACE + 4, terraced);
        }

        // Hummocks and hollows, more of them on slopes, so that no slope is as even as stairs
        double uneven = 0.5 + 0.5 * noise.value(UNEVEN, 380, x, z), wild = Math.max(foothills, terraced);
        height += (0.9 + 1.3 * uneven + 2.5 * wild) * noise.value(UNEVEN + 1, 34, blockX, blockZ) + (0.6 + 1.8 * wild) * noise.value(UNEVEN + 2, 13, blockX, blockZ);

        height = above(height, LOWEST_LAND, 12);
        double low = 1 - smooth(0.12, 0.4, mountain);

        double flows = low * smooth(-0.12, 0.12, noise.value(RIVER_ENDS, 4400, x, z));
        if (flows > 0) {
            double off = distance(noise.at(RIVER, RIVER_EVERY, x, z)), wide = RIVER_WIDTH * flows * (1 + 0.35 * noise.value(RIVER_ENDS + 10, 300, x, z));
            double floor = LOWEST_LAND - 0.5 + 0.035 * off;
            height = mix(height, Math.min(height, floor), flows * smooth(wide + VALLEY_WIDTH * (0.75 + 0.4 * noise.value(RIVER_ENDS + 11, 500, x, z)), wide, off));
            if (flows > 0.5) height = mix(height, WATER - RIVER_DEPTH * flows, smooth(wide + 7, wide * 0.45, off));
        }

        double lake = low * smooth(0.0, 0.3, noise.value(LAKE_PLACES, 2300, x, z)) * smooth(0.30, 0.62, noise.value(LAKE, LAKE_SIZE, x, z) + 0.06 * noise.value(HILLS + 2, 130, x, z));
        if (lake > 0) height = mix(height, WATER - LAKE_DEPTH, lake * (1 - smooth(45, 80, height)));

        height = HIGHEST - above(HIGHEST - height, 0, 45);
        double rough = Math.max(smooth(0.08, 0.6, mountain), 0.7 * terraced) * smooth(6, 20, height);
        return new Ground(height, rough);
    }

    /** Ridges and gullies from 0 to 1. Small ones fade on steep sides of large ones, the way water smooths a slope. */
    private double ridges(double x, double z) {
        double sum = 0, share = 0.5, size = 620, steep = 0;
        for (int i = 0; i < 6; i++) {
            Noise.Point p = noise.at(RIDGES + i, size, x, z);
            double ridge = 1 - Math.min(Math.abs(p.value()) * 1.25, 1), slope = p.slope() * share * 420;
            sum += share * ridge * Math.sqrt(ridge) / (1 + steep);
            steep += 0.45 * slope * slope;
            share *= 0.5;
            size *= 0.47;
        }
        return sum;
    }

    /** About how many blocks it is to the line where a noise is 0. */
    private static double distance(Noise.Point p) { return Math.abs(p.value()) / Math.max(p.slope(), 1e-4); }

    private static double mix(double a, double b, double part) { return a + (b - a) * part; }

    /** From 0 at {@code from} to 1 at {@code to}, which may be the smaller one. */
    private static double smooth(double from, double to, double value) {
        double t = Math.clamp((value - from) / (to - from), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** The value, bent so that it never falls below a limit. The bend starts {@code soft} blocks before it. */
    private static double above(double value, double limit, double soft) {
        double over = value - limit;
        return over > soft ? value : over < -soft ? limit : limit + (over + soft) * (over + soft) / (4 * soft);
    }
}
