package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import subvoid.sim.shell.Shell.Io;
import subvoid.sim.shell.Shell.Task;

/** The commands built into the shell. */
final class Commands {
    private static final String HELP = """
            Files     ls cat less nano journal cp mv rm mkdir cd pwd tree files
            Text      echo printf grep head tail wc sort uniq cut tr seq read
            Scripts   sh . test [ sleep exit return local alias history which
            Running   ps top jobs fg wait kill service log
            Machines  devices dash tap
            Networks  ping ssh scp fetch mail ip scan trace networks
                      wifi
            Chips     flash channel
            Disks     df mount unmount label format eject sync recover fsck
                      install pkg
            System    help clear color name user passwd whoami logout date
                      uptime parts reboot tty
            cat /dev/door0        see how a device is doing
            echo 1 > /dev/door0   tell a device what to do
            Tab finishes names, and the up arrow brings back old commands.
            """;
    /** Part of the shell itself. All others need their file in /bin, except on a computer without a disk. */
    private static final Set<String> BUILT_IN = Set.of("help", "true", ":", "false", "echo", "cd", "pwd", "read", "test", "[", "exit", "break", "continue", "reboot", "alias", "unalias", "unset", "export",
            "local", "return", "source", ".", "jobs", "fg", "wait", "kill", "history", "which", "logout", "tty");
    static final int TICKS = Computer.TICKS;
    private static final int MAX_COUNT = 10_000, MAX_ALIASES = 100;
    static final String VARIABLE = "[A-Za-z_][A-Za-z0-9_]*";
    private static final Pattern FORMAT = Pattern.compile("%%|%([-0]*)([0-9]{0,3})([sdc])|\\\\([nt\\\\])");

    private final Shell shell;
    private final Computer computer;
    private final SystemCommands system;

    Commands(Shell shell) {
        this.shell = shell;
        computer = shell.computer;
        system = new SystemCommands(shell);
    }

    /** Everything that can be typed as a command. */
    TreeSet<String> names() {
        TreeSet<String> names = new TreeSet<>(BUILT_IN);
        names.addAll(shell.aliases.keySet());
        shell.functions().forEach(names::add);
        if (computer.simple()) names.addAll(Lodestar.PROGRAMS);
        for (String folder : List.of("bin", "usr/bin")) if (shell.kind(folder) == Volume.Kind.FOLDER) names.addAll(shell.list(folder));
        return names;
    }

    /** The file that a command runs. */
    private String file(String name) { return name.contains("/") ? shell.resolve(name) : shell.kind("bin/" + name) == Volume.Kind.FILE ? "bin/" + name : "usr/bin/" + name; }

    private boolean inside(String name) { return BUILT_IN.contains(name) || computer.simple() && Lodestar.PROGRAMS.contains(name); }

    void run(List<String> words, Io io) throws ShellError {
        String name = words.getFirst();
        try {
            List<String> args = words.subList(1, words.size());
            if (shell.call(words, io)) return;
            if (name.matches("tty[1-9]") && args.isEmpty()) {
                run("tty", List.of(name), io);
                return;
            }
            if (inside(name)) {
                run(name, args, io);
                return;
            }
            String path = file(name);
            if (shell.kind(path) != Volume.Kind.FILE) throw new ShellError("not found. Type help for a list");
            String text = shell.read(path), program = Lodestar.program(text);
            if (program != null) run(program, args, io);
            else {
                List<String> all = new ArrayList<>(List.of("/" + path));
                all.addAll(args);
                shell.script(text, all, io);
            }
        } catch (ShellError e) {
            throw new ShellError(name + ": " + e.getMessage());
        }
    }

    private void run(String name, List<String> args, Io io) throws ShellError {
        switch (name) {
            case "help" -> shell.out(io, HELP + (computer.simple() ? "/" + Computer.BOOT : "/" + Lodestar.STARTUP) + " runs when the computer starts\n");
            case "true", ":" -> {}
            case "false" -> shell.status = 1;
            case "echo" -> {
                boolean open = !args.isEmpty() && args.getFirst().equals("-n");
                shell.out(io, String.join(" ", open ? args.subList(1, args.size()) : args) + (open ? "" : "\n"));
            }
            case "cat" -> shell.out(io, text(args, io));
            case "ls" -> ls(args, io);
            case "cd" -> {
                String to = args.isEmpty() ? shell.home() : shell.resolve(args.getFirst());
                if (shell.kind(to) != Volume.Kind.FOLDER) throw new ShellError("/" + to + ": no such folder");
                shell.folder = to;
            }
            case "pwd" -> shell.out(io, "/" + shell.folder + "\n");
            case "mkdir" -> {
                for (String arg : need(args, 1, "a folder")) shell.makeFolder(shell.resolve(arg));
            }
            case "rm" -> {
                boolean folders = args.contains("-r");
                for (String arg : need(args.stream().filter(a -> !a.equals("-r")).toList(), 1, "a file")) {
                    String path = shell.resolve(arg);
                    if (!folders && shell.kind(path) == Volume.Kind.FOLDER) throw new ShellError(arg + ": is a folder, use rm -r");
                    shell.remove(path);
                }
            }
            case "cp", "mv" -> copy(need(args.stream().filter(a -> !a.equals("-r")).toList(), 2, "a file and where to put it"), name.equals("mv"), args.contains("-r"));
            case "grep" -> grep(args, io);
            case "head", "tail" -> {
                boolean counted = !args.isEmpty() && args.getFirst().startsWith("-");
                int count = !counted ? 10 : args.getFirst().equals("-n") ? count(args.size() > 1 ? args.get(1) : "") : count(args.getFirst().substring(1));
                List<String> lines = lines(!counted ? args : args.subList(Math.min(args.getFirst().equals("-n") ? 2 : 1, args.size()), args.size()), io);
                print(name.equals("head") ? lines.subList(0, Math.min(count, lines.size())) : lines.subList(Math.max(0, lines.size() - count), lines.size()), io);
            }
            case "wc" -> {
                boolean only = !args.isEmpty() && args.getFirst().equals("-l");
                String text = text(only ? args.subList(1, args.size()) : args, io);
                long lines = text.chars().filter(c -> c == '\n').count(), all = text.isBlank() ? 0 : text.strip().split("\\s+").length;
                shell.out(io, only ? lines + "\n" : lines + " " + all + " " + text.length() + "\n");
            }
            case "sort" -> {
                boolean numbers = args.contains("-n"), reverse = args.contains("-r");
                List<String> lines = new ArrayList<>(lines(args.stream().filter(a -> !a.startsWith("-")).toList(), io));
                Comparator<String> order = numbers ? Comparator.comparingLong(Sums::number) : Comparator.naturalOrder();
                lines.sort(reverse ? order.reversed() : order);
                print(lines, io);
            }
            case "seq" -> {
                need(args, 1, "a number");
                long from = args.size() > 1 ? number(args.getFirst()) : 1, to = number(args.getLast());
                if (to - from > MAX_COUNT) throw new ShellError("too many numbers");
                StringBuilder out = new StringBuilder();
                for (long i = from; i <= to; i++) out.append(i).append('\n');
                shell.out(io, out.toString());
            }
            case "read" -> {
                List<String> names = args.isEmpty() ? List.of("REPLY") : args;
                for (String variable : names) if (!variable.matches(VARIABLE)) throw new ShellError(variable + ": bad name");
                shell.readLine(io, line -> assign(names, line));
            }
            case "sleep" -> {
                double seconds;
                try {
                    seconds = Double.parseDouble(need(args, 1, "a number of seconds").getFirst());
                } catch (NumberFormatException e) {
                    throw new ShellError(args.getFirst() + ": not a number");
                }
                shell.pause(Math.clamp(Math.round(seconds * TICKS), 1, 1_000_000));
            }
            case "test", "[" -> {
                if (name.equals("[") && (args.isEmpty() || !args.getLast().equals("]"))) throw new ShellError("missing ]");
                shell.status = test(name.equals("[") ? args.subList(0, args.size() - 1) : args) ? 0 : 1;
            }
            case "exit" -> { if (!shell.leave(args.isEmpty() ? shell.status : count(args.getFirst()), false) && shell.waits() && shell.console.visitor() != null) shell.console.leaving = true; }
            case "return" -> shell.leave(args.isEmpty() ? shell.status : count(args.getFirst()), true);
            case "local", "export" -> {
                for (String arg : need(args, 1, "a name")) {
                    String[] parts = arg.split("=", 2);
                    if (!parts[0].matches(VARIABLE)) throw new ShellError(parts[0] + ": bad name");
                    if (name.equals("local")) shell.local(parts[0]);
                    if (parts.length > 1) shell.set(parts[0], parts[1]);
                }
            }
            case "unset" -> need(args, 1, "a name").forEach(shell::unset);
            case "alias" -> {
                if (args.isEmpty()) print(shell.aliases.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList(), io);
                for (String arg : args) {
                    String[] parts = arg.split("=", 2);
                    if (parts.length == 1) print(List.of(arg + "=" + shell.aliases.getOrDefault(arg, "")), io);
                    else if (!parts[0].matches("[\\w.-]+")) throw new ShellError(parts[0] + ": bad name");
                    else if (shell.aliases.size() >= MAX_ALIASES) throw new ShellError("too many");
                    else shell.aliases.put(parts[0], parts[1]);
                }
            }
            case "unalias" -> need(args, 1, "a name").forEach(shell.aliases.keySet()::remove);
            case "source", "." -> shell.source(shell.read(shell.resolve(need(args, 1, "a script").getFirst())), io);
            case "which" -> {
                for (String arg : need(args, 1, "a command")) {
                    boolean found = shell.kind(file(arg)) == Volume.Kind.FILE;
                    if (shell.aliases.containsKey(arg)) shell.out(io, arg + " stands for " + shell.aliases.get(arg) + "\n");
                    else if (inside(arg) || !found) shell.out(io, arg + (inside(arg) ? " is part of the shell\n" : " is nowhere\n"));
                    else shell.out(io, "/" + file(arg) + "\n");
                    if (!inside(arg) && !found) shell.status = 1;
                }
            }
            case "history" -> {
                if (shell.console == null) return;
                if (args.contains("-c")) shell.console.forget();
                List<String> old = shell.console.history();
                StringBuilder out = new StringBuilder();
                for (int i = 0; i < old.size(); i++) out.append(String.format(Locale.ROOT, "%4d  %s\n", i + 1, old.get(i)));
                shell.out(io, out.toString());
            }
            case "printf" -> shell.out(io, format(need(args, 1, "a pattern")));
            case "uniq" -> uniq(args, io);
            case "cut" -> cut(args, io);
            case "tr" -> tr(args, io);
            case "tree" -> {
                String top = shell.resolve(args.isEmpty() ? "." : args.getFirst());
                if (shell.kind(top) != Volume.Kind.FOLDER) throw new ShellError("/" + top + ": no such folder");
                List<String> all = new ArrayList<>();
                tree(top, "", all);
                StringBuilder out = new StringBuilder("/" + top + "\n");
                for (String path : all.subList(1, all.size())) {
                    long depth = path.chars().filter(c -> c == '/').count();
                    out.append("  ".repeat((int) depth)).append(path.substring(path.lastIndexOf('/') + 1)).append(shell.kind(top.isEmpty() ? path.substring(1) : top + path) == Volume.Kind.FOLDER ? "/\n" : "\n");
                }
                shell.out(io, out.toString());
            }
            case "less" -> {
                String text = text(args, io);
                if (io.out() != null) shell.out(io, text);
                else shell.push(new Less(shell, args.isEmpty() ? "text" : args.getFirst(), text));
            }
            case "break" -> shell.leaveLoop(true);
            case "continue" -> shell.leaveLoop(false);
            case "sh" -> start(need(args, 1, "a script"), io);
            case "clear" -> { if (shell.console != null) shell.console.clear(); }
            case "nano" -> edit(shell.resolve(need(args, 1, "a file").getFirst()));
            case "journal" -> edit(shell.home().isEmpty() || shell.kind(shell.home()) != Volume.Kind.FOLDER ? "journal" : shell.home() + "/journal");
            default -> system.run(name, args, io);
        }
    }

    /** Saves what it can of a file or a folder, one file after another. */
    void recover(List<String> args, Io io) throws ShellError {
        String from = shell.resolve(args.getFirst()), into = shell.resolve(args.getLast());
        if (shell.kind(from) == null) throw new ShellError(args.getFirst() + ": no such file");
        String to = shell.kind(into) == Volume.Kind.FOLDER ? into + "/" + from.substring(from.lastIndexOf('/') + 1) : into;
        List<String> files = new ArrayList<>();
        tree(from, "", files);
        shell.push(new Task() {
            private int next;

            @Override
            boolean step() throws ShellError {
                if (next == files.size()) return true;
                String file = files.get(next++);
                if (shell.kind(from + file) == Volume.Kind.FOLDER) {
                    if (shell.kind(to + file) == null) shell.makeFolder(to + file);
                    return false;
                }
                String text = shell.recover(from + file);
                shell.write(to + file, text);
                long lost = text.chars().filter(c -> c == Disk.LOST).count();
                shell.out(io, String.format(Locale.ROOT, "%3d%% saved  /%s\n", text.isEmpty() ? 100 : 100 - Math.ceilDiv(100 * lost, text.length()), to + file));
                return false;
            }
        });
    }

    /** Paths of everything in a folder, starting with the folder itself. */
    void tree(String top, String path, List<String> found) {
        found.add(path);
        if (shell.kind(top + path) == Volume.Kind.FOLDER) for (String name : shell.list(top + path)) tree(top, path + "/" + name, found);
    }

    private void start(List<String> words, Io io) throws ShellError { shell.script(shell.read(shell.resolve(words.getFirst())), words, io); }

    /** Opens a file in the editor, and waits until it is closed. */
    void edit(String path) throws ShellError {
        if (shell.kind(path) == Volume.Kind.FOLDER) throw new ShellError("/" + path + ": is a folder");
        String text = shell.kind(path) == null ? "" : shell.read(path);
        if (text.length() > Computer.MAX_EDIT) throw new ShellError("/" + path + ": too long to edit");
        if (!shell.front() || shell.sink != null) throw new ShellError("needs a screen. Start it without &");
        shell.push(new Task() {
            private boolean open;

            @Override
            boolean step() {
                if (!open) shell.console.edit(shell, path, text);
                open = true;
                if (shell.console.editing()) shell.rest();
                return !shell.console.editing();
            }

            @Override
            void end() { if (shell.console.editing()) shell.console.closeEditor(); }
        });
    }

    private void assign(List<String> names, String line) {
        shell.status = line == null ? 1 : 0;
        String[] parts = (line == null ? "" : line.strip()).split("\\s+", names.size());
        try {
            for (int i = 0; i < names.size(); i++) shell.set(names.get(i), i < parts.length ? parts[i] : "");
        } catch (ShellError e) {
            shell.print("read: " + e.getMessage() + "\n");
            shell.status = 1;
        }
    }

    private void ls(List<String> args, Io io) throws ShellError {
        boolean details = args.stream().anyMatch(a -> a.matches("-a?l.*")), hidden = args.stream().anyMatch(a -> a.matches("-l?a.*"));
        List<String> paths = args.stream().filter(a -> !a.startsWith("-")).toList();
        for (String arg : paths.isEmpty() ? List.of(".") : paths) {
            String path = shell.resolve(arg);
            Volume.Kind kind = shell.kind(path);
            if (kind == null) throw new ShellError(arg + ": no such file");
            if (paths.size() > 1 && kind == Volume.Kind.FOLDER) shell.out(io, arg + ":\n");
            List<String> names = new ArrayList<>();
            for (String name : kind == Volume.Kind.FILE ? List.of(arg) : shell.list(path)) {
                if (kind == Volume.Kind.FOLDER && name.startsWith(".") && !hidden) continue;
                String full = kind == Volume.Kind.FILE ? path : path.isEmpty() ? name : path + "/" + name;
                boolean folder = shell.kind(full) == Volume.Kind.FOLDER;
                String shown = name + (folder ? "/" : "");
                if (!details) names.add(shown);
                else if (full.startsWith("dev/")) shell.out(io, String.format(Locale.ROOT, "%-20s %-17s %s\n", shown, computer.describeDevice(full.substring(4)), shell.read(full).strip()));
                else shell.out(io, String.format(Locale.ROOT, "%-20s %s\n", shown, folder ? "" : shell.size(full)));
            }
            // Next to each other on a screen, but one on each line for other commands.
            if (io.out() == null && shell.console != null && shell.sink == null && !names.isEmpty()) shell.out(io, shell.console.columns(names));
            else print(names, io);
        }
    }

    void copy(List<String> args, boolean move, boolean folders) throws ShellError {
        String to = shell.resolve(args.getLast());
        boolean into = shell.kind(to) == Volume.Kind.FOLDER;
        if (args.size() > 2 && !into) throw new ShellError(args.getLast() + ": no such folder");
        for (String arg : args.subList(0, args.size() - 1)) {
            String from = shell.resolve(arg), target = into ? (to.isEmpty() ? "" : to + "/") + from.substring(from.lastIndexOf('/') + 1) : to;
            if (from.equals(target)) throw new ShellError(arg + ": is the same file");
            if (shell.kind(from) == Volume.Kind.FOLDER) {
                if (!folders && !move) throw new ShellError(arg + ": is a folder, use cp -r");
                if (from.isEmpty() || (target + "/").startsWith(from + "/")) throw new ShellError(arg + ": cannot go into itself");
                List<String> all = new ArrayList<>();
                tree(from, "", all);
                for (String file : all) {
                    if (shell.kind(from + file) == Volume.Kind.FILE) shell.write(target + file, shell.read(from + file));
                    else if (shell.kind(target + file) == null) shell.makeFolder(target + file);
                }
            } else shell.write(target, shell.read(from));
            if (move) shell.remove(from);
        }
    }

    private void grep(List<String> args, Io io) throws ShellError {
        List<String> plain = new ArrayList<>(args);
        boolean invert = plain.remove("-v"), ignoreCase = plain.remove("-i"), count = plain.remove("-c"), quiet = plain.remove("-q");
        need(plain, 1, "text to look for");
        String wanted = ignoreCase ? plain.getFirst().toLowerCase(Locale.ROOT) : plain.getFirst();
        Predicate<String> has = line -> (ignoreCase ? line.toLowerCase(Locale.ROOT) : line).contains(wanted);
        List<String> found = lines(plain.subList(1, plain.size()), io).stream().filter(invert ? has.negate() : has).toList();
        if (count) shell.out(io, found.size() + "\n");
        else if (!quiet) print(found, io);
        shell.status = found.isEmpty() ? 1 : 0;
    }

    /** Fills a pattern, again and again until all arguments are used. */
    private static String format(List<String> args) throws ShellError {
        String pattern = args.getFirst();
        StringBuilder out = new StringBuilder();
        int next = 1;
        do {
            Matcher matcher = FORMAT.matcher(pattern);
            int before = next;
            while (matcher.find()) {
                String text;
                if (matcher.group().equals("%%")) text = "%";
                else if (matcher.group(4) != null) text = switch (matcher.group(4)) {
                    case "n" -> "\n";
                    case "t" -> "\t";
                    default -> "\\";
                };
                else {
                    String value = next < args.size() ? args.get(next) : "";
                    next++;
                    int wide = matcher.group(2).isEmpty() ? 0 : Integer.parseInt(matcher.group(2));
                    boolean number = matcher.group(3).equals("d");
                    if (number) value = String.valueOf(value.isEmpty() ? 0 : number(value));
                    if (matcher.group(3).equals("c") && value.length() > 1) value = value.substring(0, 1);
                    String gap = (number && matcher.group(1).contains("0") ? "0" : " ").repeat(Math.max(0, wide - Ink.length(value)));
                    text = matcher.group(1).contains("-") ? value + " ".repeat(gap.length()) : gap.startsWith("0") && value.startsWith("-") ? "-" + gap + value.substring(1) : gap + value;
                }
                matcher.appendReplacement(out, Matcher.quoteReplacement(text));
            }
            matcher.appendTail(out);
            if (next == before) break;
        } while (next < args.size());
        return out.toString();
    }

    private void uniq(List<String> args, Io io) throws ShellError {
        boolean counted = args.contains("-c");
        List<String> out = new ArrayList<>();
        String last = null;
        int times = 0;
        for (String line : lines(args.stream().filter(a -> !a.equals("-c")).toList(), io)) {
            if (last != null && !line.equals(last)) {
                out.add(counted ? String.format(Locale.ROOT, "%4d %s", times, last) : last);
                times = 0;
            }
            last = line;
            times++;
        }
        if (last != null) out.add(counted ? String.format(Locale.ROOT, "%4d %s", times, last) : last);
        print(out, io);
    }

    /** Takes some fields or letters of each line. */
    private void cut(List<String> args, Io io) throws ShellError {
        String between = "\t", fields = null, letters = null;
        List<String> files = new ArrayList<>();
        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            if (!arg.matches("-[dfc].*")) {
                files.add(arg);
                continue;
            }
            String value = arg.length() > 2 ? arg.substring(2) : ++i < args.size() ? args.get(i) : "";
            switch (arg.charAt(1)) {
                case 'd' -> between = value;
                case 'f' -> fields = value;
                default -> letters = value;
            }
        }
        if ((fields == null) == (letters == null) || between.isEmpty()) throw new ShellError("use -d ' ' -f 2, or -c 1-5");
        List<String> out = new ArrayList<>();
        for (String line : lines(files, io)) {
            String[] parts = letters != null ? line.split("") : line.split(Pattern.quote(between), -1);
            List<String> kept = new ArrayList<>();
            for (int i = 1; i <= parts.length; i++) if (among(letters != null ? letters : fields, i)) kept.add(parts[i - 1]);
            out.add(String.join(letters != null ? "" : between, kept));
        }
        print(out, io);
    }

    /** Whether a list such as 1,3-5,8- has a number. */
    private static boolean among(String list, int number) throws ShellError {
        for (String part : list.split(",")) {
            String[] ends = part.split("-", 2);
            long from = ends[0].isEmpty() ? 1 : number(ends[0]), to = ends.length == 1 ? from : ends[1].isEmpty() ? Integer.MAX_VALUE : number(ends[1]);
            if (number >= from && number <= to) return true;
        }
        return false;
    }

    /** Replaces letters by others, or deletes them. */
    private void tr(List<String> args, Io io) throws ShellError {
        boolean delete = !args.isEmpty() && args.getFirst().equals("-d");
        need(args, 2, delete ? "letters to delete" : "letters, and what to put there");
        String from = letters(args.get(delete ? 1 : 0)), to = delete ? "" : letters(args.get(1));
        if (!delete && to.isEmpty()) throw new ShellError("needs letters to put there");
        StringBuilder out = new StringBuilder();
        for (char c : text(List.of(), io).toCharArray()) {
            int at = from.indexOf(c);
            if (at < 0) out.append(c);
            else if (!delete) out.append(to.charAt(Math.min(at, to.length() - 1)));
        }
        shell.out(io, out.toString());
    }

    /** Writes out ranges such as a-z. */
    private static String letters(String text) {
        String plain = text.replace("\\n", "\n");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < plain.length(); i++) {
            if (i + 2 < plain.length() && plain.charAt(i + 1) == '-') {
                for (int c = plain.charAt(i); c <= Math.min(plain.charAt(i + 2), 0x7F); c++) out.append((char) c);
                i += 2;
            } else out.append(plain.charAt(i));
        }
        return out.toString();
    }

    /** A time such as 1:02:03. */
    static String duration(long ticks) {
        long seconds = ticks / TICKS;
        return seconds < 3600 ? String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60) : String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    /** What stands above {@link #line}. */
    static final String TITLES = " id user     used  time      command";

    /** One shell in a list of everything that runs. */
    static String line(Shell shell) {
        return String.format(Locale.ROOT, "%3d %-8s %3.0f%%  %-8s  %s", shell.id, App.fit(shell.user.name(), 8), shell.load() * 100, duration(shell.computer.uptime() - shell.started), shell.title);
    }

    private boolean test(List<String> args) throws ShellError {
        if (!args.isEmpty() && args.getFirst().equals("!")) return !test(args.subList(1, args.size()));
        if (args.size() < 2) return !args.isEmpty() && !args.getFirst().isEmpty();
        String a = args.getFirst(), b = args.getLast();
        if (args.size() == 2) return switch (a) {
            case "-e" -> shell.kind(shell.resolve(b)) != null;
            case "-f" -> shell.kind(shell.resolve(b)) == Volume.Kind.FILE;
            case "-d" -> shell.kind(shell.resolve(b)) == Volume.Kind.FOLDER;
            case "-n" -> !b.isEmpty();
            case "-z" -> b.isEmpty();
            default -> throw new ShellError(a + ": not supported");
        };
        if (args.size() > 3) throw new ShellError("too many words, use && between tests");
        return switch (args.get(1)) {
            case "=", "==" -> a.equals(b);
            case "!=" -> !a.equals(b);
            case "-eq" -> number(a) == number(b);
            case "-ne" -> number(a) != number(b);
            case "-lt" -> number(a) < number(b);
            case "-le" -> number(a) <= number(b);
            case "-gt" -> number(a) > number(b);
            case "-ge" -> number(a) >= number(b);
            default -> throw new ShellError(args.get(1) + ": not supported");
        };
    }

    static List<String> need(List<String> args, int count, String what) throws ShellError {
        if (args.size() < count) throw new ShellError("needs " + what);
        return args;
    }

    private static long number(String text) throws ShellError {
        try {
            return Long.parseLong(text.strip());
        } catch (NumberFormatException e) {
            throw new ShellError(text + ": not a whole number");
        }
    }

    static int count(String text) throws ShellError { return Math.clamp(number(text), 0, MAX_COUNT); }

    /** The named files one after another, or the input if none are named. */
    private String text(List<String> files, Io io) throws ShellError {
        if (files.isEmpty()) {
            if (io.in() == null) throw new ShellError("needs a file");
            return io.in().rest();
        }
        StringBuilder out = new StringBuilder();
        for (String file : files) {
            out.append(shell.read(shell.resolve(file)));
            if (out.length() > 2 * computer.memory) throw new ShellError("too much text");
        }
        return out.toString();
    }

    private List<String> lines(List<String> files, Io io) throws ShellError { return text(files, io).lines().toList(); }

    void print(List<String> lines, Io io) throws ShellError { shell.out(io, lines.stream().map(l -> l + "\n").collect(Collectors.joining())); }
}
