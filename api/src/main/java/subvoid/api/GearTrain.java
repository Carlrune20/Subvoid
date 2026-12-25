package subvoid.api;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/** Shafts inside one gearbox, and the gears that make them turn each other. */
public final class GearTrain {
    /**
     * Two gears that mesh.
     *
     * @param from a shaft
     * @param to the shaft that it turns
     * @param gear which gear is on the first shaft
     * @param other which is on the second
     * @param ratio how fast the second shaft turns, compared to the first
     */
    record Mesh(int from, int to, int gear, int other, double ratio) {
        Mesh back() { return new Mesh(to, from, other, gear, 1 / ratio); }
    }

    /**
     * What a gearbox starts with.
     *
     * @param shafts which of its places have a shaft
     * @param gears by where they are. Null where there is none
     */
    public record Layout(boolean[] shafts, Gear[] gears) {}

    private final int gears;
    /** Which shaft each port turns. */
    private final Map<String, Integer> ends;
    /** For each shaft, the first of those it turns with, and how fast it turns compared to that one. */
    private final int[] first;
    private final double[] ratios;
    /** Whether gears fight each other, by first shaft. */
    private final boolean[] jammed;
    /** A tree through each group of shafts, from the first outward. */
    private final List<Mesh> tree = new ArrayList<>();

    GearTrain(int shafts, int gears, Map<String, Integer> ends, List<Mesh> meshes) {
        this.gears = gears;
        this.ends = ends;
        first = new int[shafts];
        ratios = new double[shafts];
        jammed = new boolean[shafts];
        List<List<Mesh>> from = new ArrayList<>();
        for (int i = 0; i < shafts; i++) from.add(new ArrayList<>());
        for (Mesh mesh : meshes) {
            from.get(mesh.from).add(mesh);
            from.get(mesh.to).add(mesh.back());
        }
        Arrays.fill(first, -1);
        for (int start = 0; start < shafts; start++) {
            if (first[start] >= 0) continue;
            first[start] = start;
            ratios[start] = 1;
            Deque<Integer> open = new ArrayDeque<>(List.of(start));
            while (!open.isEmpty()) for (Mesh mesh : from.get(open.poll())) {
                double ratio = ratios[mesh.from] * mesh.ratio;
                if (first[mesh.to] < 0) {
                    first[mesh.to] = start;
                    ratios[mesh.to] = ratio;
                    tree.add(mesh);
                    open.add(mesh.to);
                } else if (Math.abs(ratios[mesh.to] - ratio) > 1e-6 * Math.abs(ratio)) jammed[start] = true;
            }
        }
    }

    /** How many shafts can turn on their own. */
    public int shafts() { return first.length; }

    /** The ports that turn together, and how fast. A group of gears that fights itself gives a join that jams whatever turns it. */
    public List<Join> joins() {
        List<Join> joins = new ArrayList<>();
        Map<Integer, String> starts = new LinkedHashMap<>();
        ends.forEach((port, shaft) -> {
            String start = starts.putIfAbsent(first[shaft], port);
            if (start != null) joins.add(Join.gear(start, port, ratios[shaft] / ratios[ends.get(start)]));
            else if (jammed[first[shaft]]) joins.add(Join.gear(port, port, 2));
        });
        return joins;
    }

    /** How fast each shaft turns, if each port turns this fast. */
    public double[] speeds(ToDoubleFunction<String> rpm) {
        double[] speeds = new double[first.length];
        ends.forEach((port, from) -> {
            double turning = rpm.applyAsDouble(port);
            for (int i = 0; i < speeds.length; i++) if (turning != 0 && first[i] == first[from]) speeds[i] = turning * ratios[i] / ratios[from];
        });
        return speeds;
    }

    /**
     * Torque on the shaft of each gear.
     *
     * @param entering torque that comes in through each port. Negative if it goes out
     */
    public double[] torques(ToDoubleFunction<String> entering) {
        // Compares everything as if it sat on the first shaft of its group. What goes into a branch of the tree passes the mesh that it hangs on.
        double[] sums = new double[first.length], torques = new double[gears];
        ends.forEach((port, shaft) -> sums[shaft] += entering.applyAsDouble(port) * Math.abs(ratios[shaft]));
        for (Mesh mesh : tree.reversed()) {
            double passed = Math.abs(sums[mesh.to]);
            sums[mesh.from] += sums[mesh.to];
            torques[mesh.gear] = Math.max(torques[mesh.gear], passed / Math.abs(ratios[mesh.from]));
            torques[mesh.other] = Math.max(torques[mesh.other], passed / Math.abs(ratios[mesh.to]));
        }
        return torques;
    }
}
