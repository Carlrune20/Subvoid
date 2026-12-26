package subvoid.sim.shell;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import subvoid.api.Frame;

/**
 * Carries messages of any length to another computer and back, in order. A cable only takes small frames and radios lose some, so
 * messages go in numbered pieces, and pieces that the other side does not confirm go again.
 */
final class Stream {
    static final String TOPIC = "link";
    /** For what needs no password: mail and shared files. */
    static final String POST = "post";
    /** Bytes of text in a frame, which leaves room for two names and two addresses. */
    private static final int PIECE = 140;
    private static final int WINDOW = 8, REPEAT_TICKS = 20, BEAT_TICKS = 15, LOST_TICKS = 120, MAX_MESSAGE = 70_000;
    private static final char LAST = '.', MORE = '+';

    final String peer, id, topic;
    private final Consumer<Frame> network;
    private final Supplier<String> self;
    /** Pieces not sent yet, and pieces that were sent but not confirmed. */
    private final Deque<String> waiting = new ArrayDeque<>();
    private final List<String> sent = new ArrayList<>();
    private final Deque<String> received = new ArrayDeque<>();
    private final StringBuilder part = new StringBuilder();
    /** Number of the first piece in {@link #sent}, the next of them to send, and the piece expected from the other side. */
    private int first, cursor, expected;
    private int silence, waited, quiet;
    private boolean confirm, over;

    Stream(String peer, String id, String topic, Consumer<Frame> network, Supplier<String> self) {
        this.topic = topic;
        this.peer = peer;
        this.id = id;
        this.network = network;
        this.self = self;
    }

    void send(String message) {
        int start = 0, bytes = 0;
        for (int i = 0; i < message.length(); i++) {
            int size = message.charAt(i) < 0x80 ? 1 : message.charAt(i) < 0x800 ? 2 : 3;
            if (bytes + size > PIECE) {
                waiting.add(MORE + message.substring(start, i));
                start = i;
                bytes = 0;
            }
            bytes += size;
        }
        waiting.add(LAST + message.substring(start));
    }

    /** The next whole message, or null. */
    String receive() { return received.poll(); }

    /** Whether the other side has everything. */
    boolean drained() { return waiting.isEmpty() && sent.isEmpty(); }

    /** Whether it ended, or the other side has not been heard for long. */
    boolean over() { return over || silence > LOST_TICKS; }

    /** Whether the other side has never answered. */
    boolean unanswered() { return expected == 0 && first == 0; }

    void close() {
        if (!over) frame("x");
        over = true;
    }

    private void frame(String text) { network.accept(new Frame(self.get(), peer, topic, id + " " + text)); }

    /** Sends at most one frame. */
    void tick() {
        if (over) return;
        silence++;
        if (sent.isEmpty()) waited = 0;
        else if (++waited > REPEAT_TICKS) {
            waited = 0;
            cursor = 0;
        }
        if (cursor == sent.size() && sent.size() < WINDOW && !waiting.isEmpty()) sent.add(waiting.poll());
        if (cursor < sent.size()) {
            frame((first + cursor) + " " + expected + " " + sent.get(cursor));
            cursor++;
        } else if (confirm || ++quiet > BEAT_TICKS) frame("- " + expected);
        else return;
        confirm = false;
        quiet = 0;
    }

    /** @param text what follows the id in a frame */
    void heard(String text) {
        silence = 0;
        String[] words = text.split(" ", 3);
        if (words[0].equals("x")) over = true;
        if (words.length < 2) return;
        for (int confirmed = (int) Sums.number(words[1]); first < confirmed && !sent.isEmpty(); first++) {
            sent.removeFirst();
            cursor = Math.max(cursor - 1, 0);
            waited = 0;
        }
        if (words.length < 3 || words[2].isEmpty()) return;
        confirm = true;
        if (!words[0].equals(String.valueOf(expected))) return;
        expected++;
        part.append(words[2], 1, words[2].length());
        if (part.length() > MAX_MESSAGE) close();
        if (words[2].charAt(0) != LAST) return;
        received.add(part.toString());
        part.setLength(0);
    }

    /** Whether a frame is the first of its stream. */
    static boolean opens(String text) { return text.startsWith("0 0 "); }
}
