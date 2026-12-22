package subvoid.sim.shell;

import java.util.ArrayDeque;
import java.util.Deque;

/** What happened on a computer. It is written to the disk every second, so a power cut may lose the end. */
final class Log {
    static final String RESTARTING = "restarting", OFF = "switched off";
    private static final int MOST = 100, WRITE_TICKS = 20, MAX_LINE = 200;

    private final Computer computer;
    private final Deque<String> lines = new ArrayDeque<>();
    private boolean changed;

    Log(Computer computer) { this.computer = computer; }

    /** Reads what is on the disk, and notes that the computer started. */
    void start() {
        lines.clear();
        changed = false;
        if (computer.kind(Lodestar.LOG) == Volume.Kind.FILE) {
            try {
                computer.read(Lodestar.LOG).lines().forEach(lines::add);
            } catch (ShellError e) {
                add("the log was damaged");
            }
        }
        if (!lines.isEmpty() && !lines.getLast().endsWith(RESTARTING) && !lines.getLast().endsWith(OFF)) add("the power went out");
        add("started");
    }

    void add(String text) {
        if (computer.simple()) return;
        for (String line : text.lines().toList()) {
            lines.add(computer.clock() + "  " + (line.length() > MAX_LINE ? line.substring(0, MAX_LINE) : line));
            if (lines.size() > MOST) lines.remove();
        }
        changed = true;
    }

    String text() { return lines.isEmpty() ? "" : String.join("\n", lines) + "\n"; }

    void tick() { if (computer.uptime() % WRITE_TICKS == 0) save(); }

    /** A full or damaged disk only means that nothing is kept. */
    void save() {
        String folder = Lodestar.LOG.substring(0, Lodestar.LOG.lastIndexOf('/'));
        if (!changed || computer.root() == null || computer.kind(folder) != Volume.Kind.FOLDER) return;
        changed = false;
        try {
            computer.write(Lodestar.LOG, text());
        } catch (ShellError e) {
            return;
        }
    }

    void forget() {
        lines.clear();
        changed = false;
    }
}
