package subvoid.sim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;
import subvoid.sim.PowerSolver.Link;

/**
 * Connected pipes, reduced to what matters: long rows of them become one link with the capacity of the narrowest, and dead ends go away.
 *
 * @param places the nodes that are left, by their old numbers
 * @param links between them, by their new numbers
 */
record PipeRun(int[] places, List<Link> links) {
    /** @param plain for each node, whether it is a pipe that only passes things on */
    static PipeRun of(List<Boolean> plain, List<Link> links) {
        // Pipes side by side carry the sum of what each can.
        List<Map<Integer, Long>> at = new ArrayList<>();
        for (int i = 0; i < plain.size(); i++) at.add(new TreeMap<>());
        for (Link link : links) join(at, link.a(), link.b(), link.capacity());
        List<Integer> open = new ArrayList<>();
        for (int i = 0; i < plain.size(); i++) open.add(i);
        boolean[] gone = new boolean[plain.size()];
        while (!open.isEmpty()) {
            int node = open.removeLast();
            Map<Integer, Long> around = at.get(node);
            if (gone[node] || !plain.get(node) || around.size() > 2) continue;
            gone[node] = true;
            List<Integer> next = List.copyOf(around.keySet());
            for (int other : next) at.get(other).remove(node);
            if (next.size() == 2) join(at, next.get(0), next.get(1), Math.min(around.get(next.get(0)), around.get(next.get(1))));
            open.addAll(next);
        }
        int[] places = IntStream.range(0, gone.length).filter(i -> !gone[i]).toArray();
        Map<Integer, Integer> numbers = new HashMap<>();
        for (int i = 0; i < places.length; i++) numbers.put(places[i], i);
        List<Link> left = new ArrayList<>();
        for (int place : places) at.get(place).forEach((other, capacity) -> {
            if (place < other) left.add(new Link(numbers.get(place), numbers.get(other), capacity));
        });
        return new PipeRun(places, left);
    }

    private static void join(List<Map<Integer, Long>> at, int a, int b, long capacity) {
        if (a == b) return;
        at.get(a).merge(b, capacity, Long::sum);
        at.get(b).merge(a, capacity, Long::sum);
    }
}
