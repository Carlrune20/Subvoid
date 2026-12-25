package subvoid.sim.shell;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import subvoid.sim.shell.Script.Assign;
import subvoid.sim.shell.Script.Change;
import subvoid.sim.shell.Script.Node;
import subvoid.sim.shell.Script.Output;
import subvoid.sim.shell.Script.Part;
import subvoid.sim.shell.Script.Redirect;
import subvoid.sim.shell.Script.Sum;
import subvoid.sim.shell.Script.Text;
import subvoid.sim.shell.Script.Variable;
import subvoid.sim.shell.Script.Word;

/** Runs commands: the ones someone types, a job in the background, or a service. Each has its own variables and its own folder. */
final class Shell {
    private static final int MAX_VALUE = 8192, MAX_VARIABLES = 200, MAX_STACK = 200, MAX_LIST = 1000, MAX_FUNCTIONS = 100, MAX_PATTERN = 1000;
    /** Stand for an unquoted * and ? until file names replace them. */
    private static final char ANY = '\uE000', ONE = '\uE001';
    /** Part of the last tick that counts for how busy it is. */
    private static final double SMOOTH = 0.1;

    /** Where a command reads from and writes to. Null means the keyboard and the screen. */
    record Io(Input in, StringBuilder out) {
        static final Io SCREEN = new Io(null, null);
    }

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

        /** Comes last, also if it is stopped before it finishes. */
        void end() {}
    }

    final Computer computer;
    /** Where its output goes and its keys come from, or null for a service. */
    final Console console;
    /** Takes its output instead of a console, or null. */
    final Consumer<String> sink;
    final int id;
    final String title;
    final User user;
    final long started;
    private final Commands commands;
    private final Map<String, String> variables = new LinkedHashMap<>();
    private final Map<String, List<String>> lists = new LinkedHashMap<>();
    private final Map<String, Node> functions = new HashMap<>();
    /** Short names for the starts of commands. */
    final TreeMap<String, String> aliases = new TreeMap<>();
    private final Deque<Task> stack = new ArrayDeque<>();
    private int pause, held;
    private boolean resting;
    private double load;
    /** Steps it took in this tick. */
    int taken;
    /** Whether someone was told that it started, and wants to know when it ends. */
    boolean announced;
    int status;
    /** Number of the last job it started. */
    int lastJob;
    String folder = "";
    List<String> arguments = List.of("shell");

    /** @param sink takes what it prints, or null to print on the console */
    Shell(Computer computer, Console console, Consumer<String> sink, int id, String title, User user) {
        this.computer = computer;
        this.console = console;
        this.sink = sink;
        this.id = id;
        this.title = title;
        this.user = user;
        started = computer.uptime();
        commands = new Commands(this);
    }

    /** Takes over everything that another shell knows. */
    void copy(Shell from) {
        variables.putAll(from.variables);
        from.lists.forEach((name, list) -> lists.put(name, new ArrayList<>(list)));
        functions.putAll(from.functions);
        aliases.putAll(from.aliases);
        held = from.held;
        status = from.status;
        folder = from.folder;
        arguments = from.arguments;
    }

    // Work.

    boolean idle() { return stack.isEmpty(); }

    Commands commands() { return commands; }

    /** Whether it takes commands from someone, and so stays when it has nothing to do. */
    boolean waits() { return console != null && console.shell() == this; }

    /** Lets a tick pass. While it waits for a disk or sleeps, it does nothing. */
    void wake() {
        taken = 0;
        resting = pause > 0;
        if (pause > 0) pause--;
    }

    /** Whether it has something to do in this tick. */
    boolean ready() { return pause == 0 && !resting && (!stack.isEmpty() || waits() && console.pending()); }

    void step() {
        if (stack.isEmpty()) {
            console.take();
            return;
        }
        Task task = stack.peek();
        try {
            if (task.step()) finish(task);
        } catch (ShellError e) {
            finish(task);
            fail(e);
        }
    }

    private void finish(Task task) {
        if (stack.remove(task)) task.end();
        if (stack.isEmpty() && console != null) console.changed();
    }

    /** Notes how much of the computer it used in this tick, from 0 to 1. */
    void used(double share) { load += (share - load) * SMOOTH; }

    double load() { return load; }

    /** Drops everything it was doing. */
    void stop(int code) {
        while (!stack.isEmpty()) stack.pop().end();
        pause = 0;
        status = code;
        arguments = List.of("shell");
        if (console != null) console.changed();
    }

    void fail(ShellError e) {
        print(e.getMessage() + "\n");
        status = 1;
    }

    /** Does nothing for the rest of the tick. */
    void rest() {
        resting = true;
        computer.spend(-1);
    }

    void pause(int ticks) { pause += ticks; }

    // What goes in and out.

    /** Whether the keyboard belongs to it now. */
    boolean front() { return console != null && console.front() == this; }

    /** Whether what it writes there goes straight to the screen in front of someone. */
    boolean screen(Io io) { return front() && sink == null && io.out == null; }

    void print(String text) {
        if (sink != null) sink.accept(text);
        else if (console != null) console.print(text);
    }

    /** Writes a command's output to its place. */
    void out(Io io, String text) throws ShellError {
        computer.spendLetters(text.length());
        if (io.out == null) print(text);
        else if (io.out.length() + text.length() > computer.memory) throw new ShellError("too much output");
        else io.out.append(text);
    }

    /** Whether nothing stands above a task. */
    boolean top(Task task) { return stack.peek() == task; }

    /** Stops another shell. */
    void kill(Shell other) throws ShellError {
        if (!user.admin() && !user.equals(other.user)) throw new ShellError("only an administrator can stop that");
        if (other == this) throw new ShellError("that is this shell");
        other.stop(143);
    }

    // Files. Only an administrator can change most of them.

    /** A path from the top, without a leading slash. */
    String resolve(String path) {
        Deque<String> parts = new ArrayDeque<>();
        String full = path.equals("~") || path.startsWith("~/") ? home() + path.substring(1) : path.startsWith("/") ? path : folder + "/" + path;
        for (String part : full.split("/")) {
            if (part.equals("..")) parts.pollLast();
            else if (!part.isEmpty() && !part.equals(".")) parts.add(part);
        }
        return String.join("/", parts);
    }

    /** The folder of whoever uses it. */
    String home() { return computer.simple() ? "" : user.home(); }

    Volume.Kind kind(String path) { return computer.kind(path); }

    List<String> list(String path) { return computer.list(path); }

    int size(String path) throws ShellError { return computer.size(path); }

    String read(String path) throws ShellError {
        if (!user.admin() && Lodestar.SECRET.contains(path)) throw new ShellError("/" + path + ": only an administrator can read that");
        String text = computer.read(path);
        pause += computer.delay(path, text.length());
        return text;
    }

    /** What can be saved of a scratched file, slowly. */
    String recover(String path) throws ShellError {
        if (!user.admin() && Lodestar.SECRET.contains(path)) throw new ShellError("/" + path + ": only an administrator can read that");
        String text = computer.recover(path);
        pause += computer.patience(path, text.length());
        return text;
    }

    void write(String path, String text) throws ShellError {
        change(path);
        computer.write(path, text);
        pause += computer.delay(path, text.length());
    }

    void makeFolder(String path) throws ShellError {
        change(path);
        computer.makeFolder(path);
    }

    void remove(String path) throws ShellError {
        change(path);
        computer.remove(path);
    }

    private void change(String path) throws ShellError {
        if (user.admin() || path.equals("dev/null")) return;
        for (String own : List.of(user.home(), Lodestar.TEMPORARY, Computer.MEDIA)) if (path.startsWith(own + "/")) return;
        throw new ShellError("/" + path + ": only an administrator can do that");
    }

    /** Stops anyone but an administrator. */
    void administrator() throws ShellError { if (!user.admin()) throw new ShellError("only an administrator can do that"); }

    // Variables.

    void set(String name, String value) throws ShellError {
        if (value.length() > Math.min(MAX_VALUE, computer.memory)) throw new ShellError(name + ": value too long");
        if (variables.size() >= MAX_VARIABLES && !variables.containsKey(name)) throw new ShellError("too many variables");
        grow(value.length() - length(name));
        lists.remove(name);
        variables.put(name, value);
    }

    private void setList(String name, List<String> values) throws ShellError {
        if (values.size() > MAX_LIST) throw new ShellError(name + ": list too long");
        if (lists.size() >= MAX_VARIABLES && !lists.containsKey(name)) throw new ShellError("too many variables");
        grow(length(values) - length(name));
        variables.remove(name);
        lists.put(name, values);
    }

    void unset(String name) {
        held -= length(name);
        variables.remove(name);
        lists.remove(name);
        functions.remove(name);
    }

    /** Letters that a variable or list takes. */
    private int length(String name) { return lists.containsKey(name) ? length(lists.get(name)) : variables.getOrDefault(name, "").length(); }

    private static int length(List<String> values) { return values.stream().mapToInt(value -> value.length() + 1).sum(); }

    private void grow(int letters) throws ShellError {
        if (letters > 0 && computer.held() + letters > computer.memory) throw new ShellError("out of memory");
        held += letters;
    }

    /** Letters in all its variables. */
    int held() { return held; }

    void assign(Assign assign, String value, List<String> values, String index) throws ShellError {
        String name = assign.name();
        if (values != null) {
            List<String> all = new ArrayList<>(assign.add() ? values(name) : List.of());
            all.addAll(values);
            setList(name, all);
        } else if (index != null) {
            List<String> all = new ArrayList<>(values(name));
            long at = Sums.value(index, this::variable);
            if (at < 0 || at >= MAX_LIST) throw new ShellError(name + "[" + at + "]: bad place in a list");
            while (all.size() <= at) all.add("");
            all.set((int) at, assign.add() ? all.get((int) at) + value : value);
            setList(name, all);
        } else set(name, assign.add() ? variable(name) + value : value);
    }

    /** All of a list. An ordinary variable counts as a list of one. */
    private List<String> values(String name) {
        if (name.equals("@")) return arguments.subList(1, arguments.size());
        if (lists.containsKey(name)) return lists.get(name);
        String value = variable(name);
        return value.isEmpty() ? List.of() : List.of(value);
    }

    String variable(String name) {
        return switch (name) {
            case "?" -> String.valueOf(status);
            case "#" -> String.valueOf(arguments.size() - 1);
            case "$" -> String.valueOf(id);
            case "!" -> String.valueOf(lastJob);
            case "@", "*" -> String.join(" ", arguments.subList(1, arguments.size()));
            default -> {
                if (Character.isDigit(name.charAt(0))) {
                    int at = name.length() > 3 ? Integer.MAX_VALUE : Integer.parseInt(name);
                    yield at < arguments.size() ? arguments.get(at) : "";
                }
                if (variables.containsKey(name)) yield variables.get(name);
                if (lists.containsKey(name)) yield lists.get(name).isEmpty() ? "" : lists.get(name).getFirst();
                yield switch (name) {
                    case "RANDOM" -> String.valueOf(ThreadLocalRandom.current().nextInt(32_768));
                    case "SECONDS" -> String.valueOf(computer.uptime() / Computer.TICKS);
                    case "USER" -> user.name();
                    case "HOSTNAME" -> computer.address();
                    case "HOME" -> "/" + home();
                    case "PWD" -> "/" + folder;
                    case "COLUMNS" -> String.valueOf(console == null ? Computer.COLUMNS : console.columns());
                    case "LINES" -> String.valueOf(console == null ? Computer.ROWS : console.rows());
                    default -> "";
                };
            }
        };
    }

    // Running scripts.

    void push(Task task) throws ShellError {
        if (stack.size() >= MAX_STACK) throw new ShellError("too deeply nested");
        stack.push(task);
    }

    /** Runs a loop, so break and continue know where to stop. */
    abstract static class Loop extends Task {
        boolean broken;
    }

    /** Runs a script file or a function with its own arguments, so exit and return know where to stop. */
    final class ScriptTask extends Task {
        private final Node script;
        private final List<String> words, before = arguments;
        private final Io io;
        private final boolean function;
        /** What the names that a function keeps to itself were before. */
        private final Map<String, Object> covered = new LinkedHashMap<>();
        private boolean started;

        ScriptTask(Node script, List<String> words, Io io, boolean function) {
            this.script = script;
            this.words = words;
            this.io = io;
            this.function = function;
        }

        @Override
        boolean step() throws ShellError {
            if (started) return true;
            started = true;
            arguments = words;
            push(run(script, io));
            return false;
        }

        @Override
        void end() {
            if (started) arguments = before;
            covered.forEach((name, value) -> {
                unset(name);
                // It was there before, so there is room for it.
                held += value instanceof String text ? text.length() : value instanceof List<?> list ? length(list.stream().map(String.class::cast).toList()) : 0;
                if (value instanceof String text) variables.put(name, text);
                else if (value instanceof List<?> list) lists.put(name, new ArrayList<>(list.stream().map(String.class::cast).toList()));
            });
        }
    }

    /** Keeps a name for the running function. */
    void local(String name) throws ShellError {
        for (Task task : stack) if (task instanceof ScriptTask script && script.function) {
            if (!script.covered.containsKey(name)) script.covered.put(name, lists.containsKey(name) ? lists.get(name) : variables.get(name));
            Node function = functions.get(name);
            unset(name);
            if (function != null) functions.put(name, function);
            return;
        }
        throw new ShellError("only works in a function");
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
        while (stack.peek() != found) stack.pop().end();
        ((Loop) found).broken = forGood;
    }

    /** Drops everything inside the running script, or inside the running function. Returns whether there was one. */
    boolean leave(int code, boolean function) throws ShellError {
        if (function && stack.stream().noneMatch(ScriptTask.class::isInstance)) throw new ShellError("only works in a function or script");
        while (!stack.isEmpty() && !(stack.peek() instanceof ScriptTask script && (function || !script.function))) stack.pop().end();
        status = code;
        return !stack.isEmpty();
    }

    /** Runs a function if there is one with this name. */
    boolean call(List<String> words, Io io) throws ShellError {
        Node function = functions.get(words.getFirst());
        if (function == null) return false;
        push(new ScriptTask(function, words, io, true));
        return true;
    }

    Iterable<String> functions() { return functions.keySet(); }

    void script(String text, List<String> words, Io io) throws ShellError { push(new ScriptTask(Script.parse(text), words, io, false)); }

    /** Runs a text as if it was typed. */
    void source(String text, Io io) throws ShellError { push(run(Script.parse(text, aliases), io)); }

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
            case Script.Case c -> new Task() {
                private final Expansion expansion = new Expansion(words(c), io);
                private boolean started;

                @Override
                boolean step() throws ShellError {
                    if (started) return true;
                    if (!expansion.ready()) return false;
                    started = true;
                    status = 0;
                    String subject = expansion.text(c.subject().parts());
                    for (Script.Choice choice : c.choices()) for (Word pattern : choice.patterns()) {
                        if (!fits(subject, expansion.pattern(pattern.parts(), false))) continue;
                        push(run(choice.body(), io));
                        return false;
                    }
                    return true;
                }
            };
            case Script.Function f -> new Task() {
                @Override
                boolean step() throws ShellError {
                    if (functions.size() >= MAX_FUNCTIONS && !functions.containsKey(f.name())) throw new ShellError("too many functions");
                    functions.put(f.name(), f.body());
                    status = 0;
                    return true;
                }
            };
            case Script.Background b -> new Task() {
                @Override
                boolean step() throws ShellError {
                    Shell job = computer.job(Shell.this, b.text());
                    job.push(job.run(b.inner(), Io.SCREEN));
                    lastJob = job.id;
                    job.announced = front() && sink == null && stack.size() <= 2;
                    if (job.announced) print("[" + job.id + "] " + job.title + "\n");
                    status = 0;
                    return true;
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

    private static List<Word> words(Script.Case c) {
        List<Word> words = new ArrayList<>(List.of(c.subject()));
        c.choices().forEach(choice -> words.addAll(choice.patterns()));
        return words;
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
            for (Assign assign : command.assigns()) {
                if (assign.value() != null) words.add(assign.value());
                else words.addAll(assign.list());
                if (assign.index() != null) words.add(new Word(assign.index()));
            }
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
                for (Assign assign : command.assigns()) assign(assign, assign.value() == null ? null : expansion.text(assign.value().parts()),
                        assign.list() == null ? null : expansion.fields(assign.list()), assign.index() == null ? null : expansion.text(assign.index()));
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
                if (!(part instanceof Variable v)) continue;
                if (v.index() != null) collect(v.index());
                if (v.change() == null) continue;
                collect(v.change().first());
                if (v.change().second() != null) collect(v.change().second());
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
                case Variable v -> value(v);
                case Output o -> results.get(o).toString().stripTrailing();
                case Sum s -> String.valueOf(Sums.value(text(s.expression()), Shell.this::variable));
            };
        }

        private String value(Variable v) throws ShellError {
            if (v.all()) {
                List<String> all = Shell.this.values(v.name());
                return v.count() ? String.valueOf(all.size()) : String.join(" ", all);
            }
            String value;
            if (v.index() == null) value = variable(v.name());
            else {
                List<String> all = Shell.this.values(v.name());
                long at = Sums.value(text(v.index()), Shell.this::variable);
                if (at < 0) at += all.size();
                value = at >= 0 && at < all.size() ? all.get((int) at) : "";
            }
            if (v.count()) return String.valueOf(value.length());
            return v.change() == null ? value : change(v, value);
        }

        private String change(Variable v, String value) throws ShellError {
            Change change = v.change();
            String sign = change.sign();
            switch (sign) {
                case ":-" -> { return value.isEmpty() ? text(change.first()) : value; }
                case ":+" -> { return value.isEmpty() ? "" : text(change.first()); }
                case ":=" -> {
                    if (value.isEmpty()) set(v.name(), text(change.first()));
                    return value.isEmpty() ? text(change.first()) : value;
                }
                case "^^" -> { return value.toUpperCase(Locale.ROOT); }
                case ",," -> { return value.toLowerCase(Locale.ROOT); }
                case ":" -> {
                    long from = Sums.value(text(change.first()), Shell.this::variable), most = change.second() == null ? value.length() : Sums.value(text(change.second()), Shell.this::variable);
                    int start = Math.clamp(from < 0 ? value.length() + from : from, 0, value.length());
                    return value.substring(start, Math.clamp(most < 0 ? value.length() + most : Math.min(start + most, value.length()), start, value.length()));
                }
                default -> {}
            }
            String pattern = pattern(change.first(), true);
            if (sign.startsWith("/")) return replace(value, pattern, change.second() == null ? "" : text(change.second()), sign.equals("//"));
            if (value.length() > MAX_PATTERN && (pattern.indexOf(ANY) >= 0 || pattern.indexOf(ONE) >= 0)) throw new ShellError(v.name() + ": too long to match");
            boolean longest = sign.length() == 2, start = sign.startsWith("#");
            for (int i = 0; i <= value.length(); i++) {
                int length = longest ? value.length() - i : i;
                if (fits(start ? value.substring(0, length) : value.substring(value.length() - length), pattern)) return start ? value.substring(length) : value.substring(0, value.length() - length);
            }
            return value;
        }

        /** Replaces the first place that fits, or all of them. The longest one goes first. */
        private static String replace(String value, String pattern, String with, boolean all) throws ShellError {
            if (pattern.isEmpty()) return value;
            if (pattern.indexOf(ANY) < 0 && pattern.indexOf(ONE) < 0) {
                int at = value.indexOf(pattern);
                String text = all ? value.replace(pattern, with) : at < 0 ? value : value.substring(0, at) + with + value.substring(at + pattern.length());
                if (text.length() > MAX_VALUE) throw new ShellError("value too long");
                return text;
            }
            if (value.length() > MAX_PATTERN / 4) throw new ShellError("too long to match");
            StringBuilder out = new StringBuilder();
            for (int from = 0; from < value.length(); ) {
                int to = value.length();
                while (to > from && !fits(value.substring(from, to), pattern)) to--;
                if (to == from) out.append(value.charAt(from++));
                else {
                    out.append(with);
                    from = to;
                    if (!all) return out.append(value.substring(from)).toString();
                }
            }
            return out.toString();
        }

        /** A pattern, with signs that stand for any letters. @param quotes whether * and ? count between quotes too */
        String pattern(List<Part> parts, boolean quotes) throws ShellError {
            StringBuilder out = new StringBuilder();
            for (Part part : parts) out.append(part.quoted() && !quotes ? value(part) : value(part).replace('*', ANY).replace('?', ONE));
            return out.toString();
        }

        /** All parts as one text, without splitting. */
        String text(List<Part> parts) throws ShellError {
            StringBuilder out = new StringBuilder();
            for (Part part : parts) out.append(value(part));
            if (out.length() > computer.memory) throw new ShellError("value too long");
            return out.toString();
        }

        /** The arguments that words become, after splitting and matching file names. */
        List<String> fields(List<Word> words) throws ShellError {
            List<String> fields = new ArrayList<>();
            int size = 0;
            for (Word word : words) {
                int first = fields.size();
                StringBuilder field = null;
                List<Part> parts = word.parts();
                // "$@" with nothing in it is no word at all.
                if (parts.size() == 2 && parts.getLast() instanceof Variable v && v.quoted() && v.all() && !v.count() && Shell.this.values(v.name()).isEmpty()) continue;
                for (Part part : parts) {
                    if (part instanceof Variable v && v.quoted() && v.all() && !v.count()) {
                        List<String> all = Shell.this.values(v.name());
                        for (int i = 0; i < all.size(); i++) {
                            if (i > 0) {
                                fields.add(field.toString());
                                field = null;
                            }
                            if (field == null) field = new StringBuilder();
                            field.append(all.get(i));
                            size += all.get(i).length();
                        }
                        continue;
                    }
                    String value = value(part);
                    size += value.length();
                    if (size > computer.memory) throw new ShellError("too many arguments");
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

    /** Does something with an answer. */
    interface Asked {
        void take(String line) throws ShellError;
    }

    /** Waits for an answer for a command, which fails if the answer does not work. */
    void ask(Io io, boolean secret, String command, Asked then) throws ShellError {
        readLine(io, secret, line -> {
            if (line == null) return;
            try {
                then.take(line);
            } catch (ShellError e) {
                fail(new ShellError(command + ": " + e.getMessage()));
            }
        });
    }

    /** Waits for a typed line, or takes one from the input. */
    void readLine(Io io, Consumer<String> then) throws ShellError { readLine(io, false, then); }

    /** @param secret whether to hide what is typed */
    void readLine(Io io, boolean secret, Consumer<String> then) throws ShellError {
        if (io.in != null) {
            then.accept(io.in.line());
            return;
        }
        if (console == null || sink != null) throw new ShellError("there is no keyboard to read from");
        push(new Task() {
            private boolean asked;

            @Override
            boolean step() {
                // A job in the background waits until someone brings it to the front.
                if (!front()) {
                    rest();
                    return false;
                }
                if (!asked) console.ask(secret);
                asked = true;
                String text = console.answer();
                if (text == null) {
                    rest();
                    return false;
                }
                asked = false;
                console.asked();
                print((secret ? "*".repeat(text.length()) : text) + "\n");
                then.accept(text);
                return true;
            }

            @Override
            void end() { if (asked) console.asked(); }
        });
    }
}
