package subvoid.sim;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import subvoid.api.RotationResult;
import subvoid.api.RotationResult.State;
import subvoid.api.RotationSpec;

/**
 * Finds the speed of one connected group of shafts.
 *
 * <p>The group turns at the highest source speed that the sources can hold. A source slower than the group freewheels. If
 * the load is too heavy at that speed, the group drops to the next slower source's speed, where more sources help.
 */
public final class RotationSolver {
    /** Node {@code b} turns {@code ratio} times as fast as node {@code a}. */
    public record Link(int a, int b, double ratio) {}

    private static final double TOLERANCE = 1e-6;

    private RotationSolver() {}

    /** All nodes must be connected. */
    public static RotationResult[] solve(RotationSpec[] specs, List<Link> links) {
        RotationResult[] results = new RotationResult[specs.length];
        double[] ratios = ratios(specs.length, links);
        if (ratios == null) return fill(results, State.JAMMED);

        // Compare everything as if it sat on node 0's shaft.
        double[] speeds = new double[specs.length];
        double load = 0;
        List<Double> targets = new ArrayList<>();
        for (int i = 0; i < specs.length; i++) {
            load += specs[i].load() * Math.abs(ratios[i]);
            if (specs[i].rpm() == 0 || specs[i].torque() <= 0) continue;
            speeds[i] = specs[i].rpm() / ratios[i];
            targets.add(speeds[i]);
        }
        if (targets.isEmpty()) return fill(results, State.IDLE);
        double direction = Math.signum(targets.getFirst());
        if (targets.stream().anyMatch(t -> Math.signum(t) != direction)) return fill(results, State.JAMMED);

        targets.sort((a, b) -> Double.compare(Math.abs(b), Math.abs(a)));
        for (double target : targets) {
            double torque = 0;
            for (int i = 0; i < specs.length; i++)
                if (speeds[i] != 0 && Math.abs(speeds[i]) >= Math.abs(target) * (1 - TOLERANCE)) torque += specs[i].torque() * Math.abs(ratios[i]);
            if (load > torque * (1 + TOLERANCE)) continue;
            for (int i = 0; i < specs.length; i++) results[i] = new RotationResult(target * ratios[i], Math.min(1, load / torque), State.TURNING);
            return results;
        }
        return fill(results, State.STALLED);
    }

    private static RotationResult[] fill(RotationResult[] results, State state) {
        Arrays.fill(results, new RotationResult(0, state == State.IDLE ? 0 : 1, state));
        return results;
    }

    /** Each node's speed relative to node 0, or null if two paths between nodes disagree. */
    private static double[] ratios(int nodes, List<Link> links) {
        List<List<Link>> at = new ArrayList<>();
        for (int i = 0; i < nodes; i++) at.add(new ArrayList<>());
        for (Link link : links) {
            at.get(link.a).add(link);
            at.get(link.b).add(new Link(link.b, link.a, 1 / link.ratio));
        }
        double[] ratios = new double[nodes];
        ratios[0] = 1;
        ArrayDeque<Integer> queue = new ArrayDeque<>(List.of(0));
        while (!queue.isEmpty()) {
            int from = queue.poll();
            for (Link link : at.get(from)) {
                double ratio = ratios[from] * link.ratio;
                if (ratios[link.b] == 0) {
                    ratios[link.b] = ratio;
                    queue.add(link.b);
                } else if (Math.abs(ratios[link.b] - ratio) > Math.abs(ratio) * TOLERANCE) return null;
            }
        }
        return ratios;
    }
}
