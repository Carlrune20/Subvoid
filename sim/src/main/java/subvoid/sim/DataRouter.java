package subvoid.sim;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import subvoid.api.Frame;

/**
 * Moves frames across one data network. Each link carries a limited number of bytes per tick. Frames to one address wait
 * for room. Frames to everyone skip links that are full.
 */
final class DataRouter {
    record Link(int a, int b, long capacity) {}

    private record Waiting(int from, Frame frame) {}

    static final int QUEUE_LIMIT = 64;

    private final String[] addresses;
    private final List<List<int[]>> edges = new ArrayList<>();
    private final long[] capacity, left;
    private final ArrayDeque<Waiting> queue = new ArrayDeque<>();
    private long dropped;

    DataRouter(String[] addresses, List<Link> links) {
        this.addresses = addresses;
        for (int i = 0; i < addresses.length; i++) edges.add(new ArrayList<>());
        capacity = new long[links.size()];
        left = new long[links.size()];
        for (int i = 0; i < links.size(); i++) {
            Link link = links.get(i);
            capacity[i] = link.capacity;
            edges.get(link.a).add(new int[] {link.b, i});
            edges.get(link.b).add(new int[] {link.a, i});
        }
    }

    void send(int from, Frame frame) {
        if (queue.size() < QUEUE_LIMIT) queue.add(new Waiting(from, frame));
        else dropped++;
    }

    long dropped() { return dropped; }

    void tick(BiConsumer<Integer, Frame> deliver) {
        if (queue.isEmpty()) return;
        System.arraycopy(capacity, 0, left, 0, left.length);
        for (int i = queue.size(); i > 0; i--) {
            Waiting next = queue.poll();
            if (next.frame.to().equals(Frame.EVERYONE)) broadcast(next, deliver);
            else if (!deliver(next, deliver)) queue.add(next);
        }
    }

    private void broadcast(Waiting sent, BiConsumer<Integer, Frame> deliver) {
        int size = sent.frame.size();
        boolean[] seen = new boolean[addresses.length];
        seen[sent.from] = true;
        ArrayDeque<Integer> open = new ArrayDeque<>(List.of(sent.from));
        while (!open.isEmpty()) {
            for (int[] edge : edges.get(open.poll())) {
                if (seen[edge[0]] || left[edge[1]] < size) continue;
                seen[edge[0]] = true;
                left[edge[1]] -= size;
                open.add(edge[0]);
                deliver.accept(edge[0], sent.frame);
            }
        }
    }

    /** Returns false if the frame should wait for the next tick. */
    private boolean deliver(Waiting sent, BiConsumer<Integer, Frame> deliver) {
        int size = sent.frame.size();
        int[] via = new int[addresses.length], before = new int[addresses.length];
        Arrays.fill(before, -1);
        before[sent.from] = sent.from;
        ArrayDeque<Integer> open = new ArrayDeque<>(List.of(sent.from));
        int target = -1;
        while (!open.isEmpty() && target < 0) {
            int at = open.poll();
            if (at != sent.from && addresses[at].equals(sent.frame.to())) target = at;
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
        return true;
    }
}
