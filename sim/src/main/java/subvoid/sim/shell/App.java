package subvoid.sim.shell;

import java.util.List;
import subvoid.sim.chart.Picture;

/** A program that takes the whole screen and each key by itself, until it is done. */
abstract class App extends Shell.Task {
    private static final int REFRESH_TICKS = 10, SOON_TICKS = 3;

    final Shell shell;
    final Console console;
    private final App below;
    private int wait;
    boolean done;

    App(Shell shell) throws ShellError {
        this.shell = shell;
        console = shell.console;
        if (!shell.front() || shell.sink != null) throw new ShellError("needs a screen. Start it without &");
        below = console.app;
    }

    /** What it shows, one text for each row. */
    abstract List<String> draw(int columns, int rows) throws ShellError;

    /** @param key a letter, or a name such as "up", "enter" or "escape" */
    abstract void key(String key) throws ShellError;

    /** What is behind the letters, or null. Asked for after {@link #draw}. */
    Picture picture() { return null; }

    void redraw() { wait = 0; }

    /** Draws again before the usual time. */
    final void soon() { wait = SOON_TICKS; }

    @Override
    final boolean step() throws ShellError {
        console.app = this;
        for (String key = console.editing() ? null : console.key(); key != null && !done; key = console.key()) {
            wait = 0;
            key(key);
            // It may have started something else that takes the next keys.
            if (!shell.top(this)) return false;
        }
        if (done) return true;
        if (wait-- <= 0 && !console.editing()) {
            wait = REFRESH_TICKS;
            List<String> rows = draw(console.columns(), console.rows());
            console.draw(rows, picture());
        }
        shell.rest();
        return false;
    }

    @Override
    void end() {
        if (console.app == this) console.app = below;
        console.changed();
    }

    /** Text cut or filled up to a width. */
    static String fit(String text, int wide) { return text.length() > wide ? text.substring(0, Math.max(wide, 0)) : text + " ".repeat(wide - text.length()); }

    /** A bar such as [####....]. @param part from 0 to 1 */
    static String bar(double part, int wide) {
        int full = (int) Math.round(Math.clamp(part, 0, 1) * (wide - 2));
        return "[" + "#".repeat(full) + ".".repeat(wide - 2 - full) + "]";
    }

    /** Where a list has to start so that one of its rows can be seen. */
    static int scroll(int top, int selected, int rows) { return Math.max(0, Math.clamp(top, selected - rows + 1, Math.max(selected, 0))); }

    /** Where a key takes the selection in a list. */
    static int move(String key, int selected, int count, int page) {
        int to = switch (key) {
            case "up" -> selected - 1;
            case "down" -> selected + 1;
            case "pageup" -> selected - page;
            case "pagedown" -> selected + page;
            case "home" -> 0;
            case "end" -> count - 1;
            default -> selected;
        };
        return Math.clamp(to, 0, Math.max(count - 1, 0));
    }
}
