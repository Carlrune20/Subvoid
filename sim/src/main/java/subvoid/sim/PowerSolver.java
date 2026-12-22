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

    /** @param overloaded for each link, whether it carries all it can while there is spare power on one side and a load wanting it on the other */
    public record Solution(PowerResult[] results, boolean[] overloaded) {}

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

    public static Solution solve(PowerSpec[] specs, List<Link> links) { return new PowerSolver(specs.length).run(specs, links); }

    private Solution run(PowerSpec[] specs, List<Link> links) {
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
        boolean[] overloaded = overloaded(links, specs, received);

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
        return new Solution(results, overloaded);
    }

    private boolean[] overloaded(List<Link> links, PowerSpec[] specs, long[] received) {
        boolean[] full = new boolean[links.size()];
        boolean any = false;
        // Links were added first, so link i has edges 2i and 2i + 1.
        for (int i = 0; i < full.length; i++) any |= full[i] = links.get(i).capacity > 0 && (left[2 * i] == 0 || left[2 * i + 1] == 0);
        boolean[] over = new boolean[links.size()];
        if (!any) return over;
        ArrayDeque<Integer> hungry = new ArrayDeque<>();
        for (int i = 0; i < nodes; i++) if (received[i] < specs[i].demand()) hungry.add(i);
        if (hungry.isEmpty()) return over;
        boolean[] spare = spread(new ArrayDeque<>(List.of(root)), 2 * links.size(), false), wanted = spread(hungry, 2 * links.size(), true);
        for (int i = 0; i < over.length; i++) {
            int[] ends = this.ends.get(left[2 * i] == 0 ? 2 * i : 2 * i + 1);
            over[i] = full[i] && spare[ends[0]] && wanted[ends[1]];
        }
        return over;
    }

    /** Every node that power could reach, or come from when backward, if no link were ever full. */
    private boolean[] spread(ArrayDeque<Integer> open, int linkEdges, boolean backward) {
        boolean[] seen = new boolean[nodes + 1];
        for (int node : open) seen[node] = true;
        while (!open.isEmpty()) {
            for (int e : edges.get(open.poll())) {
                int to = ends.get(e)[1], along = backward ? e ^ 1 : e;
                if (seen[to] || to == root || e >= linkEdges && left[along] <= 0) continue;
                // A full link still counts in the direction it carries power, but not against it.
                if (e < linkEdges && left[along ^ 1] == 0) continue;
                seen[to] = true;
                open.add(to);
            }
        }
        return seen;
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
