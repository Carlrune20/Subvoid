package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.List;
import subvoid.sim.shell.Computer.Edit;

/** Someone on another computer who uses this one. */
final class Visit {
    /** Letters that a file sent over the network can have. */
    static final int MAX_FILE = 32_768;
    private static final int MAX_WAITING = 4000, HOLD_TICKS = 20, SMALLEST = 20, LARGEST = 250;

    private final Computer computer;
    final Stream stream;
    /** Who they may be, or null while that is not clear. */
    private User user;
    private String name = User.OWNER.name();
    /** Their screen, if they want one. */
    private Console console;
    /** Runs a single command for them. */
    private Shell runner;
    private final StringBuilder output = new StringBuilder();
    private boolean leaving;
    private int hold;
    // What they have on their screen.
    private List<String> rows = List.of();
    private String state = "";
    private Edit edit;
    private long version = -1;
    private int fills;

    Visit(Computer computer, Stream stream) {
        this.computer = computer;
        this.stream = stream;
    }

    /** Returns true once they are gone. */
    boolean tick() {
        stream.tick();
        if (stream.over() || leaving && stream.drained()) {
            stream.close();
            if (console != null) {
                computer.stopJobs(console, null);
                computer.drop(console.shell());
                if (console.user() != null) computer.log.add(console.user().name() + " left " + stream.peer);
            }
            if (runner != null) computer.drop(runner);
            return true;
        }
        if (hold > 0 && --hold > 0) return false;
        for (String message = stream.receive(); message != null && !leaving; message = stream.receive()) {
            int space = message.indexOf(' ');
            try {
                take(space < 0 ? message : message.substring(0, space), space < 0 ? "" : message.substring(space + 1));
            } catch (ShellError e) {
                stream.send("error " + e.getMessage());
                leaving = true;
            }
        }
        if (console != null) show();
        if (runner != null) work();
        return false;
    }

    private void take(String what, String text) throws ShellError {
        if (stream.topic.equals(Stream.POST)) {
            String[] parts = text.split("\n", 2);
            switch (what) {
                case "mail" -> {
                    String[] ends = parts[0].split(" ", 2);
                    if (parts.length < 2 || ends.length < 2) throw new ShellError("bad request");
                    Post.deliver(computer, ends[0], ends[1] + " (" + stream.peer + ")", computer.clock(), parts[1]);
                    stream.send("done 0");
                }
                case "share" -> stream.send(Post.share(Post.shared(computer), text));
                default -> throw new ShellError("bad request");
            }
            leaving = true;
            return;
        }
        switch (what) {
            case "login" -> login(text.split(" "));
            case "open" -> {
                int[] size = size(text);
                console = new Console(computer, stream.peer, 0, size[0], size[1]);
                computer.welcome(console, "shell");
                computer.greet(console, Lodestar.GREETING);
                if (user != null) console.enter(user, true);
                else console.open(name.equals(User.OWNER.name()) ? null : name);
            }
            case "run" -> {
                if (refused()) return;
                runner = computer.visit(null, output::append, text, user);
                runner.folder = home();
                computer.log.add(user.name() + " ran a command from " + stream.peer);
                runner.source(text, Shell.Io.SCREEN);
            }
            case "get" -> {
                if (refused()) return;
                Shell shell = files();
                String path = shell.resolve(text), found = shell.read(path);
                if (found.length() > MAX_FILE) throw new ShellError(text + ": too long to send");
                stream.send("file " + path.substring(path.lastIndexOf('/') + 1) + "\n" + found);
                leaving = true;
            }
            case "put" -> {
                if (refused()) return;
                String[] parts = text.split("\n", 3);
                Shell shell = files();
                String path = shell.resolve(parts[1].isEmpty() ? "." : parts[1]);
                if (shell.kind(path) == Volume.Kind.FOLDER) path = (path.isEmpty() ? "" : path + "/") + parts[0];
                shell.write(path, parts[2]);
                stream.send("done 0");
                leaving = true;
            }
            default -> { if (console != null) use(what, text); }
        }
    }

    /** What they do at the keyboard. */
    private void use(String what, String text) {
        switch (what) {
            case "type" -> console.type(text, null);
            case "key" -> console.key(text);
            case "int" -> console.interrupt();
            case "complete" -> console.complete(text);
            case "recall" -> console.recall((int) Sums.number(text));
            case "save" -> console.save(text);
            case "shut" -> console.closeEditor();
            case "size" -> console.resize(size(text)[0], size(text)[1]);
            default -> {}
        }
    }

    private static int[] size(String text) {
        String[] words = text.split(" ");
        return new int[] {Math.clamp(Sums.number(words[0]), SMALLEST, LARGEST), Math.clamp(words.length < 2 ? 0 : Sums.number(words[1]), 4, LARGEST)};
    }

    private String home() { return computer.kind(user.home()) == Volume.Kind.FOLDER ? user.home() : ""; }

    /** Something to reach files with. It never runs. */
    private Shell files() {
        Shell shell = new Shell(computer, null, text -> {}, 0, "scp", user);
        shell.folder = home();
        return shell;
    }

    /** @param words a name, and a scrambled password or - for none */
    private void login(String[] words) throws ShellError {
        if (words.length != 2) throw new ShellError("bad request");
        name = words[0];
        boolean trusted = computer.kind(Lodestar.TRUSTED) == Volume.Kind.FILE && computer.read(Lodestar.TRUSTED).lines().anyMatch(line -> line.strip().equals(stream.peer));
        user = trusted && computer.accounts.secret(name) != null ? computer.accounts.user(name) : computer.accounts.allow(name, words[1]);
        if (user != null || words[1].equals("-")) return;
        computer.log.add("wrong password for " + name + " from " + stream.peer);
        hold = HOLD_TICKS;
        stream.send("error wrong password");
        leaving = true;
    }

    /** Asks for a password if one is needed. */
    private boolean refused() {
        if (user == null) {
            stream.send("password");
            leaving = true;
        }
        return user == null;
    }

    private void work() {
        // A script that says more than the network carries has to wait.
        if (output.length() > MAX_WAITING) runner.pause(2);
        if (!output.isEmpty() && (stream.drained() || runner.idle())) {
            stream.send("out " + output);
            output.setLength(0);
        }
        if (!runner.idle()) return;
        stream.send("done " + runner.status);
        runner = null;
        leaving = true;
    }

    /** Sends what changed on the screen, once they have what was sent before. */
    private void show() {
        if (console.leaving) {
            stream.send("bye");
            leaving = true;
            return;
        }
        if (!stream.drained() || version == console.version()) return;
        version = console.version();
        List<String> now = List.copyOf(console.screen());
        String prompt = console.prompt(), flags = now.size() + " " + (prompt != null ? 1 : 0) + (console.secret() ? 1 : 0) + (console.keys() ? 1 : 0) + "\n" + (prompt == null ? "" : prompt);
        List<String> changes = new ArrayList<>();
        for (int i = 0; i < now.size(); i++) if (i >= rows.size() || !rows.get(i).equals(now.get(i))) changes.add(i + " " + now.get(i));
        if (!changes.isEmpty() || !flags.equals(state)) stream.send("view " + flags + "\n" + String.join("\n", changes));
        rows = now;
        state = flags;
        if (console.fills() != fills) stream.send("fill " + console.fill());
        fills = console.fills();
        Edit open = console.edit();
        if (open == null ? edit != null : edit == null || !edit.path().equals(open.path())) stream.send(open == null ? "shut" : "edit " + open.path() + "\n" + open.text());
        edit = open;
    }
}
