package subvoid.sim;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;

/**
 * Shares power across one network, respecting what each wire can carry. All amounts are milliwatts.
 *
 * <p>Loads are served by priority. Loads of equal priority dim together when power is short. Generators work before
 * batteries, and spare generation charges the batteries.
 */
public final class PowerSolver {
    /** A wire between two nodes, usable in both directions. */
    public record Link(int a, int b, long capacity) {}

    private static final int SHARE_STEPS = 1000;

    private final int nodes, root;
    private final List<int[]> ends = new ArrayList<>();
    private final List<List<Integer>> edges = new ArrayList<>();
    private long[] left = new long[64];

    private PowerSolver(int nodes) {
        this.nodes = nodes;
        this.root = nodes;
        for (int i = 0; i <= nodes; i++) edges.add(new ArrayList<>());
    }

    public static PowerResult[] solve(PowerSpec[] specs, List<Link> links) { return new PowerSolver(specs.length).run(specs, links); }

    private PowerResult[] run(PowerSpec[] specs, List<Link> links) {
        for (Link link : links) edge(link.a, link.b, link.capacity, link.capacity);
        int[] sources = new int[nodes], batteries = new int[nodes];
        TreeMap<Integer, List<Integer>> loads = new TreeMap<>(Comparator.reverseOrder());
        for (int i = 0; i < nodes; i++) {
            sources[i] = edge(root, i, specs[i].supply(), 0);
            batteries[i] = edge(root, i, 0, 0);
            if (specs[i].demand() > 0) loads.computeIfAbsent(specs[i].priority(), p -> new ArrayList<>()).add(i);
        }
        long[] received = new long[nodes];
        for (List<Integer> group : loads.values()) {
            if (serve(group, specs, received)) continue;
            for (int i = 0; i < nodes; i++) left[batteries[i]] = specs[i].discharge() - left[batteries[i] ^ 1];
            serve(group, specs, received);
        }

        // Block further discharge, then push spare generation into batteries. That first replaces what they gave.
        long[] given = new long[nodes], charged = new long[nodes];
        for (int i = 0; i < nodes; i++) {
            given[i] = left[batteries[i] ^ 1];
            left[batteries[i]] = 0;
            left[batteries[i] ^ 1] = 0;
        }
        for (int i = 0; i < nodes; i++) charged[i] = push(i, given[i] + specs[i].charge()) - given[i];

        PowerResult[] results = new PowerResult[nodes];
        for (int i = 0; i < nodes; i++) results[i] = new PowerResult(left[sources[i] ^ 1], received[i], charged[i]);
        return results;
    }

    /** Feeds one priority group. Returns whether every load in it is full. */
    private boolean serve(List<Integer> group, PowerSpec[] specs, long[] received) {
        long[] start = left.clone();
        long[] had = received.clone();
        if (fill(group, specs, received, SHARE_STEPS)) return true;
        // Find the largest equal share everyone can have, then hand out whatever is still reachable.
        int low = 0, high = SHARE_STEPS;
        while (high - low > 1) {
            int middle = (low + high) / 2;
            restore(start, had, received);
            if (fill(group, specs, received, middle)) low = middle;
            else high = middle;
        }
        restore(start, had, received);
        fill(group, specs, received, low);
        fill(group, specs, received, SHARE_STEPS);
        return false;
    }

    private void restore(long[] start, long[] had, long[] received) {
        left = start.clone();
        System.arraycopy(had, 0, received, 0, had.length);
    }

    private boolean fill(List<Integer> group, PowerSpec[] specs, long[] received, int share) {
        boolean full = true;
        for (int node : group) {
            long want = specs[node].demand() * share / SHARE_STEPS - received[node];
            if (want <= 0) continue;
            long got = push(node, want);
            received[node] += got;
            full &= got == want;
        }
        return full;
    }

    /** Moves up to {@code amount} from the root to a node along the shortest open paths. Returns how much arrived. */
    private long push(int target, long amount) {
        long moved = 0;
        int[] via = new int[nodes + 1];
        while (moved < amount) {
            Arrays.fill(via, -1);
            ArrayDeque<Integer> queue = new ArrayDeque<>(List.of(root));
            while (!queue.isEmpty() && via[target] < 0) {
                for (int e : edges.get(queue.poll())) {
                    int to = ends.get(e)[1];
                    if (left[e] <= 0 || to == root || via[to] >= 0) continue;
                    via[to] = e;
                    queue.add(to);
                }
            }
            if (via[target] < 0) break;
            long room = amount - moved;
            for (int at = target; at != root; at = ends.get(via[at])[0]) room = Math.min(room, left[via[at]]);
            for (int at = target; at != root; at = ends.get(via[at])[0]) {
                left[via[at]] -= room;
                left[via[at] ^ 1] += room;
            }
            moved += room;
        }
        return moved;
    }

    /** Adds an edge and its reverse. They sit side by side, so {@code id ^ 1} is the other one. */
    private int edge(int from, int to, long forward, long backward) {
        int id = ends.size();
        if (id + 2 > left.length) left = Arrays.copyOf(left, left.length * 2);
        ends.add(new int[] {from, to});
        ends.add(new int[] {to, from});
        left[id] = forward;
        left[id + 1] = backward;
        edges.get(from).add(id);
        edges.get(to).add(id + 1);
        return id;
    }
}
