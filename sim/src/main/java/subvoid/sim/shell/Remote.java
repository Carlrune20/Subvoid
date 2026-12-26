package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.List;
import subvoid.sim.shell.Computer.Edit;

/** Shows the screen of another computer, and passes on what is typed. */
final class Remote extends Shell.Task implements Mirror {
    private final Shell shell;
    private final Console console;
    private final String name;
    private final Stream stream;
    private final List<String> rows = new ArrayList<>();
    private String prompt, fill = "";
    private boolean secret, keys;
    private Edit edit;
    private int fills, columns, high;

    Remote(Shell shell, String user, String name) throws ShellError {
        this.shell = shell;
        this.name = name;
        console = shell.console;
        if (!shell.front() || shell.sink != null) throw new ShellError("needs a screen. Start it without &");
        shell.print("Connecting to " + name + "\n");
        stream = shell.computer.wire.connect(name, Stream.TOPIC);
        columns = console.columns();
        high = console.rows();
        stream.send("login " + user + " -");
        stream.send("open " + columns + " " + high);
    }

    @Override
    boolean step() throws ShellError {
        for (String message = stream.receive(); message != null; message = stream.receive()) {
            if (message.equals("bye")) {
                shell.print("Left " + name + "\n");
                return true;
            }
            if (message.startsWith("error ")) throw new ShellError(message.substring(6));
            if (console.mirror == null) console.mirror = this;
            show(message);
            console.changed();
        }
        if (stream.over()) throw new ShellError(stream.unanswered() ? name + " does not answer" : "lost the connection to " + name);
        if (columns != console.columns() || high != console.rows()) {
            columns = console.columns();
            high = console.rows();
            tell("size " + columns + " " + high);
        }
        shell.rest();
        return false;
    }

    private void show(String message) {
        String[] parts = message.split(" ", 2);
        String text = parts.length < 2 ? "" : parts[1];
        switch (parts[0]) {
            case "view" -> {
                String[] lines = text.split("\n", -1), state = lines[0].split(" ");
                if (lines.length < 2 || state.length < 2 || state[1].length() != 3) return;
                int count = Math.clamp(Sums.number(state[0]), 0, high);
                while (rows.size() > count) rows.removeLast();
                while (rows.size() < count) rows.add("");
                prompt = state[1].charAt(0) == '1' ? lines[1] : null;
                secret = state[1].charAt(1) == '1';
                keys = state[1].charAt(2) == '1';
                for (int i = 2; i < lines.length; i++) {
                    String[] row = lines[i].split(" ", 2);
                    int at = row.length < 2 ? -1 : (int) Sums.number(row[0]);
                    if (at >= 0 && at < count) rows.set(at, row[1]);
                }
            }
            case "fill" -> {
                fill = text;
                fills++;
            }
            case "edit" -> {
                int end = text.indexOf('\n');
                if (end >= 0) edit = new Edit(text.substring(0, end), text.substring(end + 1));
            }
            case "shut" -> edit = null;
            default -> {}
        }
    }

    @Override
    void end() {
        if (console.mirror == this) console.mirror = null;
        shell.computer.wire.disconnect(stream);
        console.changed();
    }

    @Override public List<String> screen() { return List.copyOf(rows); }
    @Override public String prompt() { return prompt; }
    @Override public boolean secret() { return secret; }
    @Override public boolean keys() { return keys && edit == null; }
    @Override public Edit edit() { return edit; }
    @Override public String fill() { return fill; }
    @Override public int fills() { return fills; }
    @Override public void tell(String message) { stream.send(message); }
}
