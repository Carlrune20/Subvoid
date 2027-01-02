package subvoid.sim.shell;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import subvoid.sim.chart.Picture;
import subvoid.sim.shell.Computer.Edit;

/** A screen with a keyboard, and whoever sits at it. A computer has one for each of its sessions, and one more for each visitor over the network. */
final class Console {
    private static final int MAX_TYPED = 16, MAX_KEYS = 32, SCROLLBACK = 200, MAX_HISTORY = 100;
    private static final String NAME = "Name: ", PASSWORD = "Password: ";
    /** Ticks to wait after a wrong password. */
    private static final int WRONG_TICKS = 20;

    /** A line that someone typed, and the monitor they looked at, or null for a visitor. */
    private record Typed(String text, Seat at) {}

    private final Computer computer;
    /** Where the visitor sits, or null at the computer itself. */
    private final String visitor;
    /** Which session of the computer it is, from 1, or 0 for a visitor. */
    final int number;
    private final Deque<Typed> typed = new ArrayDeque<>();
    private final Deque<String> keys = new ArrayDeque<>();
    private final ArrayDeque<String> lines = new ArrayDeque<>();
    private final StringBuilder line = new StringBuilder();
    private final List<String> history = new ArrayList<>();
    private int columns, rows;
    /** Takes the commands. Another shell can be in front of it for a while. */
    private Shell shell, front;
    /** Who is logged in, or null. */
    private User user;
    /** Where the last command was typed, or null. */
    private Seat typist;
    /** Who wants to log in, or null before they say so. */
    private String name;
    private boolean reading, secret;
    private Edit edit;
    private Shell editor;
    /** What takes the whole screen, and what it shows. */
    App app;
    private List<String> rowsShown = List.of();
    private Picture behind;
    /** The screen of another computer that this one shows, or null. */
    Mirror mirror;
    /** Whether the visitor wants to leave. */
    boolean leaving;
    private int recalled, fills;
    private String fill = "";
    private long version;

    /** @param number which session it is, or 0 for a visitor */
    Console(Computer computer, String visitor, int number, int columns, int rows) {
        this.computer = computer;
        this.visitor = visitor;
        this.number = number;
        this.columns = columns;
        this.rows = rows;
        changed();
    }

    /** Clears it, for a computer that starts or stops. */
    void reset(Shell shell) {
        this.shell = shell;
        front = editor = null;
        typed.clear();
        keys.clear();
        lines.clear();
        line.setLength(0);
        history.clear();
        user = null;
        typist = null;
        name = null;
        edit = null;
        app = null;
        mirror = null;
        reading = secret = false;
        recalled = 0;
        changed();
    }

    Shell shell() { return shell; }

    /** The shell that has the keyboard. */
    Shell front() { return front != null && !front.idle() ? front : shell; }

    /** Gives the keyboard to a job until it ends. */
    void front(Shell job) { front = job; }

    String visitor() { return visitor; }

    User user() { return user; }

    Seat typist() { return typist; }

    long version() { return version; }

    void changed() { version = computer.nextVersion(); }

    int columns() { return columns; }

    int rows() { return rows; }

    void resize(int columns, int rows) {
        if (columns == this.columns && rows == this.rows) return;
        this.columns = columns;
        this.rows = rows;
        if (app != null) app.redraw();
        changed();
    }

    // Logging in.

    /** Lets someone in, if nobody has to say who they are. @param wanted who they say they are, or null */
    void open(String wanted) {
        name = wanted != null || computer.accounts.several() ? wanted : User.OWNER.name();
        if (name == null) return;
        User known = computer.accounts.check(name, "");
        if (known != null) enter(known, computer.accounts.several() || visitor != null);
        else if (wanted == null && !computer.accounts.several()) name = null;
    }

    private void login(String text) {
        if (name == null && computer.accounts.several()) {
            print(NAME + text + "\n");
            name = text.strip();
            User open = computer.accounts.check(name, "");
            if (open != null) enter(open, true);
            else if (name.isEmpty()) name = null;
            return;
        }
        print(PASSWORD + "*".repeat(text.length()) + "\n");
        String who = name == null ? User.OWNER.name() : name;
        User found = computer.accounts.check(who, text);
        name = null;
        if (found != null) {
            enter(found, true);
            return;
        }
        print("Wrong password\n");
        computer.log.add("wrong password for " + who + from());
        shell.pause(WRONG_TICKS);
    }

    private String from() { return visitor == null ? "" : " from " + visitor; }

    /** @param noted whether to write it in the log */
    void enter(User user, boolean noted) {
        this.user = user;
        if (noted) computer.log.add(user.name() + " logged in" + from());
        if (!user.owner()) {
            // What the startup script left behind is not theirs.
            shell = computer.replace(shell, this, user);
            if (computer.kind(user.home()) == Volume.Kind.FOLDER) shell.folder = user.home();
        }
        history.clear();
        recalled = 0;
        try {
            if (computer.kind(past()) == Volume.Kind.FILE) computer.read(past()).lines().forEach(history::add);
            if (computer.kind(Lodestar.PROFILE) == Volume.Kind.FILE) shell.source(computer.read(Lodestar.PROFILE), Shell.Io.SCREEN);
        } catch (ShellError e) {
            shell.fail(e);
        }
        changed();
    }

    /** Lets the next one have it. */
    void logout() {
        computer.log.add(user.name() + " logged out" + from());
        user = null;
        name = null;
        history.clear();
        lines.clear();
        line.setLength(0);
        shell = computer.replace(shell, this, User.OWNER);
        shell.folder = computer.startFolder();
        open(null);
        changed();
    }

    /** Where it keeps what was typed. */
    private String past() { return shell.home() + "/.history"; }

    // The keyboard.

    private static String clean(String text) { return text.replaceAll("[\\p{Cntrl}\u00A7\uE000\uE001\uE010-\uE01F]", ""); }

    /** @param at the monitor they look at, or null for a visitor */
    void type(String text, Seat at) {
        if (mirror != null) mirror.tell("type " + clean(text));
        else if (typed.size() < MAX_TYPED) typed.add(new Typed(clean(text), at));
    }

    /** Presses a key while something takes the whole screen. */
    void key(String key) {
        if (mirror != null) mirror.tell("key " + key);
        else if (app != null && keys.size() < MAX_KEYS) keys.add(key);
    }

    /** The next key that was pressed, or null. */
    String key() { return keys.poll(); }

    /** Whether the shell waits for a command from someone who is logged in. */
    boolean waiting() { return user != null && app == null && mirror == null && !reading && shell.idle() && typed.isEmpty(); }

    /** Whether there is a command to run. */
    boolean pending() { return !typed.isEmpty(); }

    /** Runs the next command. */
    void take() {
        Typed next = typed.poll();
        String command = next.text;
        typist = next.at;
        if (computer.root() == null) computer.restart(null);
        else if (user == null) login(command);
        else {
            print(prompt() + command + "\n");
            remember(command);
            try {
                shell.source(command, Shell.Io.SCREEN);
            } catch (ShellError e) {
                shell.fail(e);
            }
        }
        changed();
    }

    /** Stops whatever is running. */
    void interrupt() {
        if (mirror != null) {
            mirror.tell("int");
            return;
        }
        if (shell == null || front().idle()) return;
        Shell stopped = front();
        front = null;
        if (stopped != shell) stopped.stop(130);
        shell.stop(130);
        typed.clear();
        keys.clear();
        edit = null;
        app = null;
        reading = secret = false;
        print("^C\n");
    }

    /** Shows what a program asks for. */
    void ask(boolean secret) {
        reading = true;
        this.secret = secret;
        changed();
    }

    /** The answer, or null while there is none. */
    String answer() {
        Typed next = typed.poll();
        return next == null ? null : next.text;
    }

    void asked() {
        reading = secret = false;
        changed();
    }

    // Help with typing.

    private void remember(String command) {
        recalled = 0;
        if (command.isBlank() || command.startsWith(" ") || !history.isEmpty() && history.getLast().equals(command)) return;
        history.add(command);
        if (history.size() > MAX_HISTORY) history.removeFirst();
        if (computer.simple() || computer.kind(shell.home()) != Volume.Kind.FOLDER) return;
        try {
            computer.write(past(), String.join("\n", history) + "\n");
        } catch (ShellError e) {
            // It still remembers them until it is switched off.
            changed();
        }
    }

    List<String> history() { return history; }

    void forget() throws ShellError {
        history.clear();
        if (!computer.simple() && computer.kind(past()) != null) computer.remove(past());
    }

    /** Goes through earlier commands. @param by 1 for an older one, -1 for a newer one */
    void recall(int by) {
        if (mirror != null) mirror.tell("recall " + by);
        if (mirror != null || user == null || reading) return;
        recalled = Math.clamp(recalled + by, 0, history.size());
        fill(recalled == 0 ? "" : history.get(history.size() - recalled));
    }

    /** Finishes the last word of what is being typed. */
    void complete(String text) {
        if (mirror != null) mirror.tell("complete " + text);
        if (mirror != null || user == null || reading || !shell.idle()) return;
        Completion found = Completion.of(shell, clean(text));
        if (!found.text().equals(text)) fill(found.text());
        else if (!found.choices().isEmpty()) print(prompt() + text + "\n" + columns(found.choices()));
    }

    /** Names next to each other, as many as fit. */
    String columns(List<String> names) {
        int wide = names.stream().mapToInt(String::length).max().orElse(0) + 2, across = Math.max(1, columns / wide);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < names.size(); i++) out.append((i + 1) % across == 0 || i == names.size() - 1 ? names.get(i) + "\n" : names.get(i) + " ".repeat(wide - names.get(i).length()));
        return out.toString();
    }

    private void fill(String text) {
        fill = text;
        fills++;
        changed();
    }

    /** What should stand on the line being typed, each time {@link #fills} goes up. */
    String fill() { return mirror != null ? mirror.fill() : fill; }

    int fills() { return fills + (mirror == null ? 0 : mirror.fills()); }

    // The editor.

    Edit edit() { return mirror != null ? mirror.edit() : edit; }

    /** Opens a file in the editor, until someone closes it. */
    void edit(Shell shell, String path, String text) {
        editor = shell;
        edit = new Edit(path, text);
        changed();
    }

    boolean editing() { return edit != null; }

    void save(String text) {
        if (mirror != null) mirror.tell("save " + text);
        if (mirror != null || edit == null || text.length() > Computer.MAX_EDIT) return;
        edit = new Edit(edit.path(), text);
        try {
            editor.write(edit.path(), text);
        } catch (ShellError e) {
            print(e.getMessage() + "\n");
        }
        changed();
    }

    void closeEditor() {
        if (mirror != null) mirror.tell("shut");
        else edit = null;
        changed();
    }

    // The screen.

    /** Shows something that takes the whole screen. @param behind a picture under the letters, or null */
    void draw(List<String> picture, Picture behind) {
        List<String> fitting = picture.stream().limit(rows).map(Ink::plain).map(row -> row.length() > columns ? row.substring(0, columns) : row.stripTrailing()).toList();
        if (fitting.equals(rowsShown) && Objects.equals(behind, this.behind)) return;
        rowsShown = fitting;
        this.behind = behind;
        changed();
    }

    /** What is behind the letters, or null. It does not come from other computers. */
    Picture picture() { return mirror == null && app != null && edit == null ? behind : null; }

    /** What the screen shows, from the top. */
    List<String> screen() {
        if (mirror != null) return mirror.screen();
        if (app != null) return rowsShown;
        List<String> all = new ArrayList<>(lines);
        // The line that someone is typing on is part of the prompt.
        if (Ink.length(line) > 0 && !reading) all.add(line.toString());
        return all.subList(Math.max(0, all.size() - rows), all.size());
    }

    /** What stands in front of the line being typed, or null while a script runs without reading. */
    String prompt() {
        if (mirror != null) return mirror.prompt();
        if (app != null) return null;
        if (!shell.idle()) return reading ? line.toString() : null;
        if (computer.root() == null) return "";
        if (user == null) return name == null && computer.accounts.several() ? NAME : PASSWORD;
        return user.name() + "@" + computer.host() + ":" + place() + "$ ";
    }

    /** The folder it is in, where ~ stands for the home of the user. */
    private String place() {
        String home = shell.home(), folder = shell.folder;
        return !home.isEmpty() && (folder + "/").startsWith(home + "/") ? "~" + folder.substring(home.length()) : "/" + folder;
    }

    /** Whether what is typed now should not be shown. */
    boolean secret() {
        if (mirror != null) return mirror.secret();
        return reading ? secret : shell.idle() && user == null && computer.root() != null && prompt().equals(PASSWORD);
    }

    /** Whether each key counts by itself, because something takes the whole screen. */
    boolean keys() { return mirror != null ? mirror.keys() : app != null && edit == null; }

    void print(String text) {
        changed();
        int wide = Ink.length(line);
        char ink = Ink.last(line);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Ink.marks(c)) {
                ink = c;
                // Only the last of several marks counts, so a line cannot grow without end.
                if (!line.isEmpty() && Ink.marks(line.charAt(line.length() - 1))) line.setLength(line.length() - 1);
                if (c != Ink.END || !line.isEmpty()) line.append(c);
                continue;
            }
            if (c != '\n') line.append(c == '\t' ? ' ' : c < ' ' || c == '\u00A7' ? '?' : c);
            if (c != '\n' && ++wide < columns) continue;
            int next = i + 1;
            while (next < text.length() && Ink.marks(text.charAt(next))) next++;
            boolean ends = c == '\n';
            if (!ends && next < text.length() && text.charAt(next) == '\n') {
                i = next;
                ends = true;
            }
            lines.add(line.toString());
            line.setLength(0);
            wide = 0;
            // A color goes on where a long line does, but not on the next line.
            if (ends) ink = Ink.END;
            else if (ink != Ink.END) line.append(ink);
            if (lines.size() > SCROLLBACK) lines.remove();
        }
    }

    void clear() {
        lines.clear();
        line.setLength(0);
        changed();
    }
}
