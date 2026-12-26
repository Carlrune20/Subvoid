package subvoid.sim;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import subvoid.api.Frame;

/**
 * Moves frames across one data network. Each link carries a limited number of bytes per tick. Frames that
 * find a link full wait for room. Frames to everyone reach the machines on this side of it first. Frames to one
 * machine are overheard by those that are wired straight to a port on the way.
 */
final class DataRouter {
    /** @param inside whether it is within one machine, where nobody can listen */
    record Link(int a, int b, long capacity, boolean inside) {}

    /** @param reached who already has a frame to everyone, or null if it has not left yet */
    private record Waiting(int from, Frame frame, boolean[] reached) {}

    static final int QUEUE_LIMIT = 64;

    private final String[] addresses;
    private final List<List<int[]>> edges = new ArrayList<>();
    private final long[] capacity, left;
    private final boolean[] inside;
    private final ArrayDeque<Waiting> queue = new ArrayDeque<>();
    private long dropped;

    DataRouter(String[] addresses, List<Link> links) {
        this.addresses = addresses;
        for (int i = 0; i < addresses.length; i++) edges.add(new ArrayList<>());
        capacity = new long[links.size()];
        left = new long[links.size()];
        inside = new boolean[links.size()];
        for (int i = 0; i < links.size(); i++) {
            Link link = links.get(i);
            capacity[i] = link.capacity;
            inside[i] = link.inside;
            edges.get(link.a).add(new int[] {link.b, i});
            edges.get(link.b).add(new int[] {link.a, i});
        }
    }

    void send(int from, Frame frame) {
        if (queue.size() < QUEUE_LIMIT) queue.add(new Waiting(from, frame, null));
        else dropped++;
    }

    /** Takes out the frames that one sender still has waiting, oldest first. */
    List<Frame> takeFrom(int sender) {
        List<Frame> taken = queue.stream().filter(w -> w.from == sender).map(Waiting::frame).toList();
        queue.removeIf(w -> w.from == sender);
        return taken;
    }

    long dropped() { return dropped; }

    void tick(BiConsumer<Integer, Frame> deliver) { tick(deliver, (node, frame) -> {}, (node, address) -> false); }

    /**
     * @param overhear gets the frames that went past someone they were not for
     * @param reaches who passes on frames to which address
     */
    void tick(BiConsumer<Integer, Frame> deliver, BiConsumer<Integer, Frame> overhear, BiPredicate<Integer, String> reaches) {
        if (queue.isEmpty()) return;
        System.arraycopy(capacity, 0, left, 0, left.length);
        for (int i = queue.size(); i > 0; i--) {
            Waiting next = queue.poll();
            if (next.frame.to().equals(Frame.EVERYONE)) broadcast(next, deliver);
            else if (!deliver(next, deliver, overhear, reaches)) queue.add(next);
        }
    }

    private void broadcast(Waiting sent, BiConsumer<Integer, Frame> deliver) {
        int size = sent.frame.size();
        boolean[] reached = sent.reached == null ? new boolean[addresses.length] : sent.reached;
        reached[sent.from] = true;
        ArrayDeque<Integer> open = new ArrayDeque<>();
        for (int i = 0; i < reached.length; i++) if (reached[i]) open.add(i);
        Set<Integer> held = new HashSet<>();
        while (!open.isEmpty()) {
            for (int[] edge : edges.get(open.poll())) {
                if (reached[edge[0]] || capacity[edge[1]] < size) continue;
                if (left[edge[1]] < size) {
                    held.add(edge[0]);
                    continue;
                }
                reached[edge[0]] = true;
                left[edge[1]] -= size;
                open.add(edge[0]);
                deliver.accept(edge[0], sent.frame);
            }
        }
        if (held.stream().allMatch(node -> reached[node])) return;
        if (queue.size() < QUEUE_LIMIT) queue.add(new Waiting(sent.from, sent.frame, reached));
        else dropped++;
    }

    /** Returns false if the frame should wait for the next tick. */
    private boolean deliver(Waiting sent, BiConsumer<Integer, Frame> deliver, BiConsumer<Integer, Frame> overhear, BiPredicate<Integer, String> reaches) {
        int size = sent.frame.size();
        int[] via = new int[addresses.length], before = new int[addresses.length];
        Arrays.fill(before, -1);
        before[sent.from] = sent.from;
        ArrayDeque<Integer> open = new ArrayDeque<>(List.of(sent.from));
        int target = -1;
        while (!open.isEmpty() && target < 0) {
            int at = open.poll();
            if (at != sent.from && (addresses[at].equals(sent.frame.to()) || reaches.test(at, sent.frame.to()))) target = at;
            for (int[] edge : edges.get(at)) {
                if (before[edge[0]] >= 0 || capacity[edge[1]] < size) continue;
                before[edge[0]] = at;
                via[edge[0]] = edge[1];
                open.add(edge[0]);
            }
        }
        if (target < 0) {
            dropped++;
            return true;
        }
        for (int at = target; at != sent.from; at = before[at]) if (left[via[at]] < size) return false;
        for (int at = target; at != sent.from; at = before[at]) left[via[at]] -= size;
        deliver.accept(target, sent.frame);
        Set<Integer> near = new TreeSet<>();
        for (int at = target; at != sent.from; at = before[at]) if (!inside[via[at]]) for (int end : new int[] {at, before[at]}) {
            near.add(end);
            for (int[] edge : edges.get(end)) if (!inside[edge[1]] && capacity[edge[1]] >= size) near.add(edge[0]);
        }
        near.removeAll(List.of(target, sent.from));
        near.forEach(node -> overhear.accept(node, sent.frame));
        return true;
    }
}
