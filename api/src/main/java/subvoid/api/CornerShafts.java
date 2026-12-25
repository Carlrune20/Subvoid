package subvoid.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A gearbox that takes turning around corners. It has room for one shaft on each of four sides, in a ring as seen from the front. The
 * gear at the end of each shaft turns those on the two sides next to it, and reaches neither the one across nor another layer.
 */
public final class CornerShafts {
    /** Clockwise from the top, as seen from the front. */
    public static final List<String> SIDES = List.of("up", "right", "down", "left");
    public static final int PLACES = SIDES.size();

    private CornerShafts() {}

    /**
     * @param gears by side. Null where there is none, or one without teeth
     * @param ways where each side of the gearbox really is
     */
    public static GearTrain train(Gear[] gears, List<Side> ways) {
        Map<String, Integer> ends = new LinkedHashMap<>();
        List<GearTrain.Mesh> meshes = new ArrayList<>();
        for (int i = 0; i < PLACES; i++) {
            ends.put(SIDES.get(i), i);
            int next = (i + 1) % PLACES;
            if (gears[i] == null || gears[next] == null) continue;
            // Seen from outside, neighbors turn opposite ways. Speeds count around the axes of the world, which come out on one side and go in on the other.
            int sign = out(ways.get(i)) == out(ways.get(next)) ? -1 : 1;
            meshes.add(new GearTrain.Mesh(i, next, i, next, sign * (double) gears[i].size().teeth / gears[next].size().teeth));
        }
        return new GearTrain(PLACES, PLACES, ends, meshes);
    }

    private static boolean out(Side side) { return side.dx + side.dy + side.dz > 0; }

    /** Whether a new gear fits here. The one across has to be as big, because both touch the same neighbors. */
    public static boolean room(Gear[] gears, int at, Gear.Size size) {
        Gear across = gears[(at + 2) % PLACES];
        return gears[at] == null && (across == null || across.size() == size);
    }

    /**
     * What a site puts in, such as "left:basic_large down:basic_large right:shaft". Every gear brings its shaft.
     *
     * @throws IllegalArgumentException if a gear does not exist or does not fit
     */
    public static GearTrain.Layout parse(String text) {
        Gear[] gears = new Gear[PLACES];
        boolean[] shafts = new boolean[PLACES];
        for (String word : text.strip().split("[\\s,]+")) {
            if (word.isEmpty()) continue;
            int colon = word.indexOf(':'), side = SIDES.indexOf(word.substring(0, Math.max(0, colon)));
            if (side < 0) throw new IllegalArgumentException("Write gears as left:basic_large, not " + word);
            shafts[side] = true;
            if (word.endsWith(":shaft")) continue;
            Gear gear = Gear.small(word.substring(colon + 1));
            if (!room(gears, side, gear.size())) throw new IllegalArgumentException("There is no room for " + word);
            gears[side] = gear;
        }
        return new GearTrain.Layout(shafts, gears);
    }
}
