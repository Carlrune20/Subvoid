package subvoid.api;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/**
 * The gears on the pins of one gear case. The nine pins stand in rows of three, counted from the top left as seen from the
 * front. Each has room for two gears, one behind the other, which turn together.
 */
public final class GearTrain {
    public static final int ROW = 3, PINS = ROW * ROW, LAYERS = 2;
    /** Which pin each shaft of the case turns. Left and right are as seen from the front. */
    public static final Map<String, Integer> SHAFTS;
    static {
        Map<String, Integer> shafts = new LinkedHashMap<>();
        shafts.put("front", 4);
        shafts.put("back", 4);
        shafts.put("up", 1);
        shafts.put("down", 7);
        shafts.put("left", 3);
        shafts.put("right", 5);
        SHAFTS = Collections.unmodifiableMap(shafts);
    }

    /** Two gears that mesh. */
    private record Mesh(int from, int to, int layer) {}

    private final Gear[][] gears;
    /** For each pin, the first pin of those it turns with, and how fast it turns compared to that one. */
    private final int[] first = new int[PINS];
    private final double[] ratios = new double[PINS];
    /** Whether gears fight each other, by first pin. */
    private final boolean[] jammed = new boolean[PINS];
    /** A tree through each group of pins, from the first pin outward. */
    private final List<Mesh> tree = new ArrayList<>();

    /** @param gears by pin and layer. Null where there is none, or one without teeth */
    public GearTrain(Gear[][] gears) {
        this.gears = gears;
        Arrays.fill(first, -1);
        for (int start = 0; start < PINS; start++) {
            if (first[start] >= 0) continue;
            first[start] = start;
            ratios[start] = 1;
            Deque<Integer> open = new ArrayDeque<>(List.of(start));
            while (!open.isEmpty()) {
                int pin = open.poll();
                for (int next : beside(pin)) for (int layer = 0; layer < LAYERS; layer++) {
                    Gear a = gears[pin][layer], b = gears[next][layer];
                    if (a == null || b == null || a.size().teeth + b.size().teeth != Gear.BESIDE) continue;
                    double ratio = -ratios[pin] * a.size().teeth / b.size().teeth;
                    if (first[next] < 0) {
                        first[next] = start;
                        ratios[next] = ratio;
                        tree.add(new Mesh(pin, next, layer));
                        open.add(next);
                    } else if (Math.abs(ratios[next] - ratio) > 1e-6 * Math.abs(ratio)) jammed[start] = true;
                }
            }
        }
    }

    private static List<Integer> beside(int pin) {
        List<Integer> found = new ArrayList<>();
        if (pin % ROW > 0) found.add(pin - 1);
        if (pin % ROW < ROW - 1) found.add(pin + 1);
        if (pin >= ROW) found.add(pin - ROW);
        if (pin < PINS - ROW) found.add(pin + ROW);
        return found;
    }

    /**
     * Where a new gear goes on a pin: at the back if there is room, and else in front.
     *
     * @param sizes what is there, by pin and layer. Null where there is none
     * @return the layer, or -1 if it fits in neither
     */
    public static int layer(Gear.Size[][] sizes, int pin, Gear.Size size) {
        for (int layer = 0; layer < LAYERS; layer++) {
            int l = layer;
            if (sizes[pin][l] == null && beside(pin).stream().allMatch(next -> sizes[next][l] == null || sizes[next][l].teeth + size.teeth <= Gear.BESIDE)) return l;
        }
        return -1;
    }

    /**
     * Gears from a site, such as "4:basic_large 5:basic_small". Pins count from 1.
     *
     * @throws IllegalArgumentException if a gear does not exist or does not fit
     */
    public static Gear[][] parse(String text) {
        Gear[][] gears = new Gear[PINS][LAYERS];
        Gear.Size[][] sizes = new Gear.Size[PINS][LAYERS];
        for (String word : text.strip().split("[\\s,]+")) {
            if (word.isEmpty()) continue;
            if (!word.matches("[1-9]:\\w+")) throw new IllegalArgumentException("Write gears as 5:basic_large, not " + word);
            int pin = word.charAt(0) - '1';
            Gear gear = Gear.of(word.substring(2));
            int layer = layer(sizes, pin, gear.size());
            if (layer < 0) throw new IllegalArgumentException("There is no room for " + word);
            gears[pin][layer] = gear;
            sizes[pin][layer] = gear.size();
        }
        return gears;
    }

    /** The shafts that turn together, and how fast. A group of gears that fights itself gives a join that jams whatever turns it. */
    public List<Join> joins() {
        List<Join> joins = new ArrayList<>();
        Map<Integer, String> starts = new LinkedHashMap<>();
        SHAFTS.forEach((shaft, pin) -> {
            String start = starts.putIfAbsent(first[pin], shaft);
            if (start != null) joins.add(Join.gear(start, shaft, ratios[pin] / ratios[SHAFTS.get(start)]));
            else if (jammed[first[pin]]) joins.add(Join.gear(shaft, shaft, 2));
        });
        return joins;
    }

    /** How fast a pin turns compared to another, or 0 if they are not connected. */
    public double ratio(int from, int to) { return first[from] == first[to] ? ratios[to] / ratios[from] : 0; }

    /**
     * Torque on the shaft of each gear, by pin and layer.
     *
     * @param entering torque that comes in through each shaft of the case. Negative if it goes out
     */
    public double[][] torques(ToDoubleFunction<String> entering) {
        // Compares everything as if it sat on the first pin of its group. What goes into a branch of the tree passes the mesh that it hangs on.
        double[] sums = new double[PINS];
        SHAFTS.forEach((shaft, pin) -> sums[pin] += entering.applyAsDouble(shaft) * Math.abs(ratios[pin]));
        double[][] torques = new double[PINS][LAYERS];
        for (Mesh mesh : tree.reversed()) {
            double passed = Math.abs(sums[mesh.to]);
            sums[mesh.from] += sums[mesh.to];
            for (int pin : new int[] {mesh.from, mesh.to}) torques[pin][mesh.layer] = Math.max(torques[pin][mesh.layer], passed / Math.abs(ratios[pin]));
        }
        return torques;
    }
}
