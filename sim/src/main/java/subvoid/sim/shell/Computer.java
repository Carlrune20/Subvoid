package subvoid.sim.shell;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import subvoid.api.Frame;
import subvoid.sim.shell.Script.Assign;
import subvoid.sim.shell.Script.Node;
import subvoid.sim.shell.Script.Output;
import subvoid.sim.shell.Script.Part;
import subvoid.sim.shell.Script.Redirect;
import subvoid.sim.shell.Script.Sum;
import subvoid.sim.shell.Script.Text;
import subvoid.sim.shell.Script.Variable;
import subvoid.sim.shell.Script.Word;

/**
 * A small computer that runs shell scripts, a fixed number of steps each tick. Everything it can reach is in memory:
 * its own files, disks at {@code /disk}, {@code /disk2} and so on, and machines on its data network at {@code /dev}.
 */
public final class Computer {
    /** The size of a terminal's screen, in letters. */
    public static final int COLUMNS = 56, ROWS = 18;
    /** Longest text the editor opens. A client can send this much in one packet, whatever the letters. */
    public static final int MAX_EDIT = 10_000;
    /** The script that runs when the computer starts, and the text it shows first. */
    public static final String BOOT = "boot", GREETING = "motd";

    private static final int STORAGE = 32_768, MAX_VALUE = 8192, MAX_VARIABLES = 200, MAX_STACK = 200, MAX_TYPED = 16, SCROLLBACK = 200;
    /** Handling this many letters counts as one step. */
    private static final int LETTERS_PER_STEP = 64;
    /** Stand for an unquoted * and ? until file names replace them. */
    private static final char ANY = '\uE000', ONE = '\uE001';

    /** A file open in the editor. */
    public record Edit(String path, String text) {}

    /** Where a command reads from and writes to. Null means the keyboard and the screen. */
    record Io(Input in, StringBuilder out) {}

    static final class Input {
        final String text;
        int at;

        Input(String text) { this.text = text; }

        /** The next line without its line break, or null at the end. */
        String line() {
            if (at >= text.length()) return null;
            int end = text.indexOf('\n', at);
            if (end < 0) end = text.length();
            String line = text.substring(at, end);
            at = end + 1;
            return line;
        }

        String rest() {
            String rest = at >= text.length() ? "" : text.substring(at);
            at = text.length();
            return rest;
        }
    }

    /** One running part of a script. Parts wait on a stack until those above them finish. */
    abstract static class Task {
        /** Does a little work. Returns true once finished. */
        abstract boolean step() throws ShellError;
    }

    final TreeMap<String, Volume> mounts = new TreeMap<>();
    final Map<String, String> variables = new LinkedHashMap<>();
    private final Files storage = new Files(STORAGE);
    private final Devices devices;
    final Supplier<String> hardware;
    private final Commands commands = new Commands(this);
    private final Deque<Task> stack = new ArrayDeque<>();
    private final Deque<String> typed = new ArrayDeque<>();
    private final ArrayDeque<String> lines = new ArrayDeque<>();
    private final StringBuilder line = new StringBuilder();
    /** By slot. Null where there is no disk. */
    private List<Disk> disks = List.of();
    private Edit edit;
    private boolean on, restart, reading;
    private int stepsPerTick, columns = COLUMNS, rows = ROWS, pause, budget, idle;
    /** Letters that scripts can hold in variables, or in one text on its way between commands. */
    int memory;
    private double used;
    private long uptime, version;
    int status;
    String folder = "";
    List<String> arguments = List.of("shell");

    /**
     * @param network takes the frames it sends
     * @param hardware describes its parts
     */
    public Computer(int stepsPerTick, int memory, Consumer<Frame> network, Supplier<String> hardware) {
        this.stepsPerTick = stepsPerTick;
        this.memory = memory;
        this.hardware = hardware;
        devices = new Devices(network);
        mounts.put("", storage);
        mounts.put("dev", devices);
    }

    // What the machine around it uses.

    /** Its own files, where folders map to null. */
    public Map<String, String> files() { return new LinkedHashMap<>(storage.entries()); }

    public void files(Map<String, String> files) {
        storage.entries().clear();
        storage.entries().putAll(files);
    }

    /** Goes up each time its own files change. */
    public int fileChanges() { return storage.changes; }

    public void address(String address) { devices.self = address; }

    public boolean on() { return on; }

    /** Whether a script is running, rather than waiting for a command. */
    public boolean busy() { return !stack.isEmpty(); }

    /** How much of its steps it used in the last tick, from 0 to 1. */
    public double used() { return used; }

    /** Changes how fast it is, and how much it can hold. */
    public void limits(int stepsPerTick, int memory) {
        this.stepsPerTick = stepsPerTick;
        this.memory = memory;
    }

    public int columns() { return columns; }

    public int rows() { return rows; }

    /** Changes the size of the screen. Lines already on it stay as they are. */
    public void resize(int columns, int rows) {
        if (columns == this.columns && rows == this.rows) return;
        this.columns = columns;
        this.rows = rows;
        version++;
    }

    public List<Disk> disks() { return disks; }

    /** Changes the disks. Null stands for an empty slot. */
    public void disks(List<Disk> disks) {
        for (int i = 0; i < this.disks.size(); i++) mounts.remove(mount(i));
        this.disks = Collections.unmodifiableList(new ArrayList<>(disks));
        for (int i = 0; i < disks.size(); i++) if (disks.get(i) != null) mounts.put(mount(i), disks.get(i).volume());
    }

    /** The folder where the disk in this slot is. */
    public static String mount(int slot) { return slot == 0 ? "disk" : "disk" + (slot + 1); }

    /** Goes up each time the screen, the prompt or the editor changes. */
    public long version() { return version; }

    public void start() {
        on = true;
        reset();
        try {
            if (storage.kind(GREETING) == Volume.Kind.FILE) print(storage.read(GREETING).stripTrailing() + "\n");
            if (storage.kind(BOOT) == Volume.Kind.FILE) push(commands.script(storage.read(BOOT), List.of("/" + BOOT), new Io(null, null)));
        } catch (ShellError e) {
            print(e.getMessage() + "\n");
        }
    }

    public void stop() {
        reset();
        on = false;
    }

    private void reset() {
        stack.clear();
        typed.clear();
        lines.clear();
        line.setLength(0);
        variables.clear();
        devices.forget();
        edit = null;
        restart = reading = false;
        pause = status = 0;
        uptime = 0;
        folder = "";
        arguments = List.of("shell");
        version++;
    }

    void restart() { restart = true; }

    long uptime() { return uptime; }

    void pause(int ticks) { pause += ticks; }

    public void heard(Frame frame) { if (on && frame.topic().equals(Frame.STATE)) devices.heard(frame); }

    /** Types a line. */
    public void type(String text) { if (on && typed.size() < MAX_TYPED) typed.add(clean(text)); }

    /** Stops whatever is running. */
    public void interrupt() {
        if (stack.isEmpty()) return;
        stack.clear();
        typed.clear();
        edit = null;
        reading = false;
        pause = 0;
        status = 130;
        arguments = List.of("shell");
        print("^C\n");
    }

    public Edit edit() { return edit; }

    /** Saves the open file. */
    public void save(String text) {
        if (edit == null || text.length() > MAX_EDIT) return;
        edit = new Edit(edit.path, text);
        try {
            write(edit.path, text);
        } catch (ShellError e) {
            print(e.getMessage() + "\n");
        }
        version++;
    }

    public void closeEditor() {
        edit = null;
        version++;
    }

    void open(Edit file) throws ShellError {
        edit = file;
        version++;
        push(new Task() {
            @Override boolean step() {
                if (edit != null) rest();
                return edit == null;
            }
        });
    }

    public void tick() {
        used = 0;
        if (!on) return;
        uptime++;
        devices.tick();
        for (Disk disk : disks) if (disk != null) disk.tick();
        if (restart) start();
        if (pause > 0) {
            pause--;
            return;
        }
        idle = 0;
        work();
        used = Math.clamp(1 - (double) (budget + idle) / Math.max(1, stepsPerTick), 0, 1);
    }

    private void work() {
        for (budget = stepsPerTick; budget > 0 && pause == 0 && !restart; budget--) {
            if (stack.isEmpty()) {
                if (typed.isEmpty()) return;
                String command = typed.poll();
                print(prompt() + command + "\n");
                try {
                    push(run(Script.parse(command), new Io(null, null)));
                } catch (ShellError e) {
                    fail(e);
                }
                version++;
                continue;
            }
            Task task = stack.peek();
            try {
                if (task.step()) {
                    stack.remove(task);
                    if (stack.isEmpty()) version++;
                }
            } catch (ShellError e) {
                stack.remove(task);
                fail(e);
            }
        }
    }

    private void fail(ShellError e) {
        print(e.getMessage() + "\n");
        status = 1;
        version++;
    }

    // The screen.

    /** What the screen shows, from the top. */
    public List<String> screen() {
        List<String> all = new ArrayList<>(lines);
        if (!line.isEmpty()) all.add(line.toString());
        return all.subList(Math.max(0, all.size() - rows), all.size());
    }

    /** What stands in front of the line being typed, or null while a script runs without reading. */
    public String prompt() { return !on || !stack.isEmpty() ? reading ? "" : null : "/" + folder + "$ "; }

    void print(String text) {
        version++;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '\n') line.append(c == '\t' ? ' ' : c < ' ' || c == '\u00A7' ? '?' : c);
            if (c != '\n' && line.length() < columns) continue;
            if (c != '\n' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
            lines.add(line.toString());
            line.setLength(0);
            if (lines.size() > SCROLLBACK) lines.remove();
        }
    }

    void clear() {
        lines.clear();
        line.setLength(0);
        version++;
    }

    private static String clean(String text) { return text.replaceAll("[\\p{Cntrl}\u00A7\uE000\uE001]", ""); }

    /** Writes a command's output to its place. */
    void out(Io io, String text) throws ShellError {
        spend(text.length());
        if (io.out == null) print(text);
        else if (io.out.length() + text.length() > memory) throw new ShellError("too much output");
        else io.out.append(text);
    }

    /** Does nothing for the rest of the tick. */
    private void rest() {
        idle = budget;
        budget = 0;
    }

    void spend(int letters) { budget -= letters / LETTERS_PER_STEP; }

    // Files.

    private record Place(Volume volume, String path) {}

    /** A path from the top, without a leading slash. */
    String resolve(String path) {
        Deque<String> parts = new ArrayDeque<>();
        for (String part : ((path.startsWith("/") ? "" : folder + "/") + path).split("/")) {
            if (part.equals("..")) parts.pollLast();
            else if (!part.isEmpty() && !part.equals(".")) parts.add(part);
        }
        return String.join("/", parts);
    }

    private Place place(String path) {
        int slash = path.indexOf('/');
        Volume mounted = mounts.get(slash < 0 ? path : path.substring(0, slash));
        if (path.isEmpty() || mounted == null) return new Place(storage, path);
        return new Place(mounted, slash < 0 ? "" : path.substring(slash + 1));
    }

    Volume.Kind kind(String path) {
        Place place = place(path);
        return place.volume.kind(place.path);
    }

    List<String> list(String path) {
        Place place = place(path);
        List<String> names = new ArrayList<>(place.volume.list(place.path));
        if (path.isEmpty()) mounts.keySet().stream().filter(m -> !m.isEmpty()).forEach(names::add);
        names.sort(null);
        return names;
    }

    String read(String path) throws ShellError {
        Place place = place(path);
        String text = place.volume.read(place.path);
        spend(text.length());
        pause += place.volume.delay(text.length());
        return text;
    }

    void write(String path, String text) throws ShellError {
        Place place = place(path);
        if (place.path.isEmpty()) throw new ShellError("/" + path + ": is a folder");
        place.volume.write(place.path, text);
        spend(text.length());
        pause += place.volume.delay(text.length());
    }

    void makeFolder(String path) throws ShellError {
        Place place = place(path);
        place.volume.makeFolder(place.path);
    }

    void remove(String path) throws ShellError {
        Place place = place(path);
        if (place.path.isEmpty()) throw new ShellError("/" + path + ": cannot be removed");
        place.volume.remove(place.path);
    }

    String describeDevice(String name) { return devices.describe(name); }

    String address() { return devices.self; }

    int storageUsed() { return storage.used(); }

    int storageSize() { return storage.capacity; }

    // Running scripts.

    void push(Task task) throws ShellError {
        if (stack.size() >= MAX_STACK) throw new ShellError("too deeply nested");
        stack.push(task);
    }

    void set(String name, String value) throws ShellError {
        if (value.length() > Math.min(MAX_VALUE, memory)) throw new ShellError(name + ": value too long");
        if (variables.size() >= MAX_VARIABLES && !variables.containsKey(name)) throw new ShellError("too many variables");
        int held = variables.entrySet().stream().filter(v -> !v.getKey().equals(name)).mapToInt(v -> v.getValue().length()).sum();
        if (held + value.length() > memory) throw new ShellError("out of memory");
        variables.put(name, value);
    }

    private String variable(String name) {
        return switch (name) {
            case "?" -> String.valueOf(status);
            case "#" -> String.valueOf(arguments.size() - 1);
            case "@", "*" -> String.join(" ", arguments.subList(1, arguments.size()));
            default -> {
                if (!Character.isDigit(name.charAt(0))) yield variables.getOrDefault(name, "");
                int at = name.length() > 3 ? Integer.MAX_VALUE : Integer.parseInt(name);
                yield at < arguments.size() ? arguments.get(at) : "";
            }
        };
    }

    /** Runs a loop, so break and continue know where to stop. */
    abstract static class Loop extends Task {
        boolean broken;
    }

    /** Runs a script file with its own arguments, so exit knows where to stop. */
    static final class ScriptTask extends Task {
        private final Computer computer;
        private final Node script;
        private final List<String> arguments, before;
        private final Io io;
        private boolean started;

        ScriptTask(Computer computer, Node script, List<String> arguments, Io io) {
            this.computer = computer;
            this.script = script;
            this.arguments = arguments;
            this.io = io;
            before = computer.arguments;
        }

        @Override
        boolean step() throws ShellError {
            if (started) {
                computer.arguments = before;
                return true;
            }
            started = true;
            computer.arguments = arguments;
            computer.push(computer.run(script, io));
            return false;
        }
    }

    /** Drops everything inside the nearest loop. */
    void leaveLoop(boolean forGood) throws ShellError {
        Task found = null;
        for (Task task : stack) {
            if (task instanceof ScriptTask) break;
            if (task instanceof Loop) {
                found = task;
                break;
            }
        }
        if (found == null) throw new ShellError("not in a loop");
        while (stack.peek() != found) stack.pop();
        ((Loop) found).broken = forGood;
    }

    /** Drops everything inside the running script. */
    void exit(int code) {
        while (!stack.isEmpty() && !(stack.peek() instanceof ScriptTask)) stack.pop();
        status = code;
    }

    Task run(Node node, Io io) {
        return switch (node) {
            case Script.Command c -> new CommandTask(c, io);
            case Script.Sequence s -> new Task() {
                private int next;

                @Override
                boolean step() throws ShellError {
                    if (next == s.steps().size()) return true;
                    push(run(s.steps().get(next++), io));
                    return false;
                }
            };
            case Script.Chain c -> new Task() {
                private int phase;

                @Override
                boolean step() throws ShellError {
                    if (phase == 2 || phase == 1 && (status == 0) != c.when()) return true;
                    push(run(phase++ == 0 ? c.left() : c.right(), io));
                    return false;
                }
            };
            case Script.Pipe p -> new Task() {
                private int next;
                private StringBuilder buffer;

                @Override
                boolean step() throws ShellError {
                    if (next == p.stages().size()) {
                        if (p.negate()) status = status == 0 ? 1 : 0;
                        return true;
                    }
                    Input in = buffer == null ? io.in : new Input(buffer.toString());
                    buffer = next == p.stages().size() - 1 ? io.out : new StringBuilder();
                    push(run(p.stages().get(next++), new Io(in, buffer)));
                    return false;
                }
            };
            case Script.If i -> new Task() {
                private int phase;

                @Override
                boolean step() throws ShellError {
                    if (phase == 2) return true;
                    if (phase++ == 0) {
                        push(run(i.test(), io));
                        return false;
                    }
                    Node branch = status == 0 ? i.then() : i.otherwise();
                    status = 0;
                    if (branch != null) push(run(branch, io));
                    return branch == null;
                }
            };
            case Script.While w -> new Loop() {
                private boolean tested;

                @Override
                boolean step() throws ShellError {
                    if (broken || tested && (status == 0) == w.until()) {
                        status = 0;
                        return true;
                    }
                    push(run(tested ? w.body() : w.test(), io));
                    tested = !tested;
                    return false;
                }
            };
            case Script.For f -> new Loop() {
                private final Expansion expansion = new Expansion(f.words(), io);
                private List<String> values;
                private int next;

                @Override
                boolean step() throws ShellError {
                    if (values == null) {
                        if (!expansion.ready()) return false;
                        values = expansion.fields(f.words());
                    }
                    if (broken || next == values.size()) return true;
                    set(f.name(), values.get(next++));
                    push(run(f.body(), io));
                    return false;
                }
            };
            case Script.Redirected r -> new Task() {
                private final Redirection redirection = new Redirection(r.redirects(), io);
                private boolean started;

                @Override
                boolean step() throws ShellError {
                    if (started) return redirection.finish();
                    if (!redirection.ready()) return false;
                    started = true;
                    push(run(r.inner(), redirection.io));
                    return false;
                }
            };
        };
    }

    private final class CommandTask extends Task {
        private final Script.Command command;
        private final Redirection redirection;
        private final Expansion expansion;
        private boolean started;

        CommandTask(Script.Command command, Io io) {
            this.command = command;
            redirection = new Redirection(command.redirects(), io);
            List<Word> words = new ArrayList<>(command.words());
            command.assigns().forEach(a -> words.add(a.value()));
            expansion = new Expansion(words, io);
        }

        @Override
        boolean step() throws ShellError {
            if (started) return redirection.finish();
            if (!expansion.ready() || !redirection.ready()) return false;
            started = true;
            List<String> words = expansion.fields(command.words());
            if (words.isEmpty()) {
                if (expansion.outputs.isEmpty()) status = 0;
                for (Assign assign : command.assigns()) set(assign.name(), expansion.text(assign.value().parts()));
            } else if (!command.assigns().isEmpty()) throw new ShellError("put " + command.assigns().getFirst().name() + "= on its own line");
            else {
                status = 0;
                commands.run(words, redirection.io);
            }
            return false;
        }
    }

    /** Sends a command's input and output elsewhere. Output reaches its file when the command ends. */
    private final class Redirection {
        private final List<Redirect> redirects;
        private final Expansion expansion;
        private final Io outer;
        private Io io;
        private String target;
        private boolean append;

        Redirection(List<Redirect> redirects, Io outer) {
            this.redirects = redirects;
            this.outer = outer;
            expansion = new Expansion(redirects.stream().map(Redirect::file).toList(), outer);
        }

        boolean ready() throws ShellError {
            if (!expansion.ready()) return false;
            if (io != null) return true;
            io = outer;
            for (Redirect redirect : redirects) {
                String path = resolve(expansion.text(redirect.file().parts()));
                if (redirect.kind().equals("<")) io = new Io(new Input(read(path)), io.out);
                else {
                    target = path;
                    append = redirect.kind().equals(">>");
                    io = new Io(io.in, new StringBuilder());
                }
            }
            return true;
        }

        boolean finish() throws ShellError {
            if (target != null) write(target, (append && kind(target) != null ? read(target) : "") + io.out);
            return true;
        }
    }

    /** Replaces variables, sums and the output of commands in words. */
    private final class Expansion {
        private final List<Output> outputs = new ArrayList<>();
        private final Map<Output, StringBuilder> results = new IdentityHashMap<>();
        private final Io io;

        Expansion(List<Word> words, Io io) {
            this.io = io;
            words.forEach(word -> collect(word.parts()));
        }

        private void collect(List<Part> parts) {
            for (Part part : parts) {
                if (part instanceof Output o) outputs.add(o);
                if (part instanceof Sum s) collect(s.expression());
            }
        }

        /** Starts the next command whose output is needed. Returns true once all are done. */
        boolean ready() throws ShellError {
            if (results.size() == outputs.size()) return true;
            Output next = outputs.get(results.size());
            StringBuilder out = new StringBuilder();
            results.put(next, out);
            push(run(next.script(), new Io(io.in, out)));
            return false;
        }

        private String value(Part part) throws ShellError {
            return switch (part) {
                case Text t -> t.text();
                case Variable v -> variable(v.name());
                case Output o -> results.get(o).toString().stripTrailing();
                case Sum s -> String.valueOf(Sums.value(text(s.expression()), Computer.this::variable));
            };
        }

        /** All parts as one text, without splitting. */
        String text(List<Part> parts) throws ShellError {
            StringBuilder out = new StringBuilder();
            for (Part part : parts) out.append(value(part));
            if (out.length() > memory) throw new ShellError("value too long");
            return out.toString();
        }

        /** The arguments that words become, after splitting and matching file names. */
        List<String> fields(List<Word> words) throws ShellError {
            List<String> fields = new ArrayList<>();
            int size = 0;
            for (Word word : words) {
                int first = fields.size();
                StringBuilder field = null;
                for (Part part : word.parts()) {
                    String value = value(part);
                    size += value.length();
                    if (size > memory) throw new ShellError("too many arguments");
                    if (part.quoted() || part instanceof Text) {
                        if (field == null) field = new StringBuilder();
                        field.append(part.quoted() ? value : value.replace('*', ANY).replace('?', ONE));
                        continue;
                    }
                    for (int i = 0; i < value.length(); i++) {
                        char c = value.charAt(i);
                        if (Character.isWhitespace(c)) {
                            if (field != null) fields.add(field.toString());
                            field = null;
                        } else {
                            if (field == null) field = new StringBuilder();
                            field.append(c);
                        }
                    }
                }
                if (field != null) fields.add(field.toString());
                for (int i = first; i < fields.size(); i++) {
                    String text = fields.get(i);
                    if (text.indexOf(ANY) < 0 && text.indexOf(ONE) < 0) continue;
                    List<String> found = match(text);
                    fields.remove(i);
                    fields.addAll(i, found.isEmpty() ? List.of(text.replace(ANY, '*').replace(ONE, '?')) : found);
                    i += Math.max(found.size(), 1) - 1;
                }
            }
            return fields;
        }

        /** File names that fit a pattern. Only the last part of the path may hold one. */
        private List<String> match(String pattern) {
            int slash = pattern.lastIndexOf('/');
            String start = pattern.substring(0, slash + 1), last = pattern.substring(slash + 1);
            String in = start.isEmpty() ? folder : resolve(start);
            if (kind(in) != Volume.Kind.FOLDER) return List.of();
            return list(in).stream().filter(name -> fits(name, last)).map(name -> start + name).toList();
        }
    }

    /** Matches in a time that only grows with both lengths, however many stars there are. */
    private static boolean fits(String name, String pattern) {
        int n = 0, p = 0, star = -1, from = 0;
        while (n < name.length()) {
            if (p < pattern.length() && pattern.charAt(p) == ANY) {
                star = p++;
                from = n;
            } else if (p < pattern.length() && (pattern.charAt(p) == ONE || pattern.charAt(p) == name.charAt(n))) {
                p++;
                n++;
            } else if (star >= 0) {
                p = star + 1;
                n = ++from;
            } else return false;
        }
        while (p < pattern.length() && pattern.charAt(p) == ANY) p++;
        return p == pattern.length();
    }

    /** Waits for a typed line, or takes one from the input. */
    void readLine(Io io, Consumer<String> then) throws ShellError {
        if (io.in != null) {
            then.accept(io.in.line());
            return;
        }
        reading = true;
        version++;
        push(new Task() {
            @Override
            boolean step() {
                if (typed.isEmpty()) {
                    rest();
                    return false;
                }
                reading = false;
                String text = typed.poll();
                print(text + "\n");
                then.accept(text);
                return true;
            }
        });
    }
}
