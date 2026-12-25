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
 *
 * <p>People only turn it while no machine does. So a motor that comes back on takes over, and does not fight them.
 */
public final class RotationSolver {
    /** Node {@code b} turns {@code ratio} times as fast as node {@code a}. */
    public record Link(int a, int b, double ratio) {}

    /** @param torques for each link, what goes from node {@code a} to node {@code b}, measured at {@code a}. Negative if it goes the other way */
    public record Solution(RotationResult[] results, double[] torques) {}

    /** How fast each node turns compared to node 0, and the links that lead to the others, nearest first. */
    private record Tree(double[] ratios, List<Integer> links, List<Boolean> forward) {}

    private static final double TOLERANCE = 1e-6;

    private RotationSolver() {}

    /** All nodes must be connected. */
    public static Solution solve(RotationSpec[] specs, List<Link> links) {
        if (Arrays.stream(specs).noneMatch(RotationSpec::hand)) return turn(specs, links, false);
        Solution machines = turn(Arrays.stream(specs).map(spec -> spec.hand() ? new RotationSpec(0, 0, spec.load()) : spec).toArray(RotationSpec[]::new), links, false);
        State state = machines.results[0].state();
        if (state == State.TURNING || state == State.JAMMED) return machines;
        Solution people = turn(Arrays.stream(specs).map(spec -> spec.hand() ? spec : new RotationSpec(0, 0, spec.load())).toArray(RotationSpec[]::new), links, true);
        // Someone who is too weak to help a stalled motor changes nothing.
        return state == State.IDLE || people.results[0].state() == State.TURNING ? people : machines;
    }

    private static Solution turn(RotationSpec[] specs, List<Link> links, boolean hand) {
        RotationResult[] results = new RotationResult[specs.length];
        Tree tree = tree(specs.length, links);
        if (tree == null) return fill(results, links, State.JAMMED);
        double[] ratios = tree.ratios;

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
        if (targets.isEmpty()) return fill(results, links, State.IDLE);
        double direction = Math.signum(targets.getFirst());
        if (targets.stream().anyMatch(t -> Math.signum(t) != direction)) return fill(results, links, State.JAMMED);

        targets.sort((a, b) -> Double.compare(Math.abs(b), Math.abs(a)));
        for (double target : targets) {
            double torque = 0;
            for (int i = 0; i < specs.length; i++)
                if (speeds[i] != 0 && Math.abs(speeds[i]) >= Math.abs(target) * (1 - TOLERANCE)) torque += specs[i].torque() * Math.abs(ratios[i]);
            if (load > torque * (1 + TOLERANCE)) continue;
            for (int i = 0; i < specs.length; i++) results[i] = new RotationResult(target * ratios[i], Math.min(1, load / torque), State.TURNING, 0, hand, load * Math.abs(target), torque * Math.abs(target));
            return new Solution(results, torques(specs, links, tree, speeds, target, torque == 0 ? 0 : load / torque, 1));
        }
        // Everything pushes as hard as it can, and nothing moves.
        double torque = 0;
        for (int i = 0; i < specs.length; i++) if (speeds[i] != 0) torque += specs[i].torque() * Math.abs(ratios[i]);
        double rpm = Math.abs(targets.getFirst());
        Arrays.fill(results, new RotationResult(0, 1, State.STALLED, 0, false, load * rpm, torque * rpm));
        return new Solution(results, torques(specs, links, tree, speeds, 0, 1, torque / load));
    }

    private static Solution fill(RotationResult[] results, List<Link> links, State state) {
        Arrays.fill(results, new RotationResult(0, state == State.IDLE ? 0 : 1, state, 0, false, 0, 0));
        return new Solution(results, new double[links.size()]);
    }

    /**
     * What each link passes on. Where there are several ways around, it all goes one way.
     *
     * @param effort share of their torque that the sources give
     * @param share share of their load that the others take
     */
    private static double[] torques(RotationSpec[] specs, List<Link> links, Tree tree, double[] speeds, double target, double effort, double share) {
        double[] given = new double[specs.length], torques = new double[links.size()];
        for (int i = 0; i < specs.length; i++) {
            boolean source = speeds[i] != 0 && Math.abs(speeds[i]) >= Math.abs(target) * (1 - TOLERANCE);
            given[i] = ((source ? specs[i].torque() * effort : 0) - specs[i].load() * share) * Math.abs(tree.ratios[i]);
        }
        for (int i = tree.links.size() - 1; i >= 0; i--) {
            int number = tree.links.get(i);
            Link link = links.get(number);
            int from = tree.forward.get(i) ? link.a : link.b, to = tree.forward.get(i) ? link.b : link.a;
            given[from] += given[to];
            torques[number] = (tree.forward.get(i) ? -given[to] : given[to]) / Math.abs(tree.ratios[link.a]);
        }
        return torques;
    }

    /** Null if two paths between nodes disagree. */
    private static Tree tree(int nodes, List<Link> links) {
        List<List<Integer>> at = new ArrayList<>();
        for (int i = 0; i < nodes; i++) at.add(new ArrayList<>());
        for (int i = 0; i < links.size(); i++) {
            at.get(links.get(i).a).add(i);
            at.get(links.get(i).b).add(i);
        }
        Tree tree = new Tree(new double[nodes], new ArrayList<>(), new ArrayList<>());
        double[] ratios = tree.ratios;
        ratios[0] = 1;
        ArrayDeque<Integer> queue = new ArrayDeque<>(List.of(0));
        while (!queue.isEmpty()) {
            int from = queue.poll();
            for (int number : at.get(from)) {
                Link link = links.get(number);
                boolean forward = link.a == from;
                int to = forward ? link.b : link.a;
                double ratio = forward ? ratios[from] * link.ratio : ratios[from] / link.ratio;
                if (ratios[to] == 0) {
                    ratios[to] = ratio;
                    tree.links.add(number);
                    tree.forward.add(forward);
                    queue.add(to);
                } else if (Math.abs(ratios[to] - ratio) > Math.abs(ratio) * TOLERANCE) return null;
            }
        }
        return tree;
    }
}
