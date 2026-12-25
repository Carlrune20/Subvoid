package subvoid.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * A gearbox with room for nine parallel shafts, in rows of three, counted from the top left as seen from the front. Each has room for
 * two gears, one behind the other, which turn together. Only the middle is different. It always has two short shafts, one in from the
 * back and one out to the front, which do not touch each other.
 */
public final class NineShafts {
    public static final int ROW = 3, PLACES = ROW * ROW, LAYERS = 2, GEARS = PLACES * LAYERS, MIDDLE = 4;
    /** Shafts that can turn on their own. The last is the one at the front in the middle. */
    public static final int SHAFTS = PLACES + 1;
    private static final Map<String, Integer> ENDS;
    static {
        Map<String, Integer> ends = new LinkedHashMap<>();
        ends.put("back", MIDDLE);
        ends.put("front", PLACES);
        ENDS = Collections.unmodifiableMap(ends);
    }

    private NineShafts() {}

    /** Where a gear is among all of them. Layer 0 is at the back and 1 in front. */
    public static int gear(int place, int layer) { return place * LAYERS + layer; }

    /** The shaft that a gear turns with. */
    public static int shaft(int gear) { return gear == gear(MIDDLE, 1) ? PLACES : gear / LAYERS; }

    /** What the shaft of a gear is called: the port that it leads to, or a name of its own such as "shaft1". */
    public static String port(int gear) {
        int shaft = shaft(gear);
        return shaft == MIDDLE ? "back" : shaft == PLACES ? "front" : "shaft" + (shaft + 1);
    }

    /** Which gear a site means by a name such as "5b", or -1. */
    public static int named(String name) { return name.matches("[1-9][bf]") ? gear(name.charAt(0) - '1', name.charAt(1) == 'b' ? 0 : 1) : -1; }

    public static GearTrain train(Gear[] gears) { return train(gears, gear -> false); }

    /**
     * @param gears null where there is none, or one without teeth
     * @param chained which gears carry a chain, so that something reaches their shafts from outside
     */
    public static GearTrain train(Gear[] gears, IntPredicate chained) {
        Map<String, Integer> ends = new LinkedHashMap<>(ENDS);
        for (int gear = 0; gear < GEARS; gear++) if (chained.test(gear)) ends.put(port(gear), shaft(gear));
        List<GearTrain.Mesh> meshes = new ArrayList<>();
        for (int gear = 0; gear < GEARS; gear++) for (int next : beside(gear)) {
            Gear a = gears[gear], b = gears[next];
            if (next > gear && a != null && b != null && a.size().teeth + b.size().teeth == Gear.BESIDE)
                meshes.add(new GearTrain.Mesh(shaft(gear), shaft(next), gear, next, -(double) a.size().teeth / b.size().teeth));
        }
        return new GearTrain(SHAFTS, GEARS, ends, meshes);
    }

    private static List<Integer> beside(int gear) {
        int place = gear / LAYERS, layer = gear % LAYERS;
        List<Integer> found = new ArrayList<>();
        if (place % ROW > 0) found.add(gear(place - 1, layer));
        if (place % ROW < ROW - 1) found.add(gear(place + 1, layer));
        if (place >= ROW) found.add(gear(place - ROW, layer));
        if (place < PLACES - ROW) found.add(gear(place + ROW, layer));
        return found;
    }

    /** Whether a new gear fits here, beside those that are there. */
    public static boolean room(Gear[] gears, int at, Gear.Size size) {
        return gears[at] == null && beside(at).stream().allMatch(next -> gears[next] == null || gears[next].size().teeth + size.teeth <= Gear.BESIDE);
    }

    /**
     * What a site puts in, such as "5b:basic_small 2:shaft 2b:basic_large". Places count from 1. A gear with a b goes to the back, one
     * with an f to the front, and others go to the back if there is room. Every gear brings its shaft.
     *
     * @throws IllegalArgumentException if a gear does not exist or does not fit
     */
    public static GearTrain.Layout parse(String text) {
        Gear[] gears = new Gear[GEARS];
        boolean[] shafts = new boolean[PLACES];
        shafts[MIDDLE] = true;
        for (String word : text.strip().split("[\\s,]+")) {
            if (word.isEmpty()) continue;
            if (!word.matches("[1-9][bf]?:\\w+")) throw new IllegalArgumentException("Write gears as 5b:basic_large, not " + word);
            int place = word.charAt(0) - '1';
            String name = word.substring(word.indexOf(':') + 1);
            shafts[place] = true;
            if (name.equals("shaft")) continue;
            Gear gear = Gear.small(name);
            int at = -1;
            for (int layer = 0; layer < LAYERS && at < 0; layer++)
                if (word.charAt(1) != (layer == 0 ? 'f' : 'b') && room(gears, gear(place, layer), gear.size())) at = gear(place, layer);
            if (at < 0) throw new IllegalArgumentException("There is no room for " + word);
            gears[at] = gear;
        }
        return new GearTrain.Layout(shafts, gears);
    }
}
