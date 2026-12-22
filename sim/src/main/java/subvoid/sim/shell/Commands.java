package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import subvoid.sim.shell.Computer.Io;
import subvoid.sim.shell.Computer.Task;

/** The commands built into the shell. */
final class Commands {
    private static final String HELP = """
            Files    ls cat nano journal cp mv rm mkdir cd pwd
            Text     echo grep head tail wc sort seq read
            Scripts  sh test [ sleep true false exit break continue
            Disks    df label format eject sync recover install
            System   help clear name passwd uptime parts reboot
            cat /dev/door0       see how a device is doing
            echo 1 > /dev/door0  tell a device what to do
            """;
    /** Part of the shell itself. All others need their file in /bin, except on a computer without a disk. */
    private static final Set<String> BUILT_IN = Set.of("help", "true", ":", "false", "echo", "cd", "pwd", "read", "test", "[", "exit", "break", "continue", "reboot");
    private static final int TICKS = 20, MAX_COUNT = 10_000;

    private final Computer computer;

    Commands(Computer computer) { this.computer = computer; }

    Task script(String text, List<String> arguments, Io io) throws ShellError { return new Computer.ScriptTask(computer, Script.parse(text), arguments, io); }

    void run(List<String> words, Io io) throws ShellError {
        String name = words.getFirst();
        try {
            List<String> args = words.subList(1, words.size());
            if (BUILT_IN.contains(name) || computer.simple() && Lodestar.PROGRAMS.contains(name)) {
                run(name, args, io);
                return;
            }
            String path = name.contains("/") ? computer.resolve(name) : computer.kind("bin/" + name) == Volume.Kind.FILE ? "bin/" + name : "usr/bin/" + name;
            if (computer.kind(path) != Volume.Kind.FILE) throw new ShellError("not found. Type help for a list");
            String text = computer.read(path), program = Lodestar.program(text);
            if (program != null) run(program, args, io);
            else {
                List<String> all = new ArrayList<>(List.of("/" + path));
                all.addAll(args);
                computer.push(script(text, all, io));
            }
        } catch (ShellError e) {
            throw new ShellError(name + ": " + e.getMessage());
        }
    }

    private void run(String name, List<String> args, Io io) throws ShellError {
        switch (name) {
            case "help" -> computer.out(io, HELP + (computer.simple() ? "/" + Computer.BOOT : "/" + Lodestar.STARTUP) + " runs when the computer starts\n");
            case "true", ":" -> {}
            case "false" -> computer.status = 1;
            case "echo" -> {
                boolean open = !args.isEmpty() && args.getFirst().equals("-n");
                computer.out(io, String.join(" ", open ? args.subList(1, args.size()) : args) + (open ? "" : "\n"));
            }
            case "cat" -> computer.out(io, text(args, io));
            case "ls" -> ls(args, io);
            case "cd" -> {
                String to = args.isEmpty() ? "" : computer.resolve(args.getFirst());
                if (computer.kind(to) != Volume.Kind.FOLDER) throw new ShellError("/" + to + ": no such folder");
                computer.folder = to;
            }
            case "pwd" -> computer.out(io, "/" + computer.folder + "\n");
            case "mkdir" -> {
                for (String arg : need(args, 1, "a folder")) computer.makeFolder(computer.resolve(arg));
            }
            case "rm" -> {
                boolean folders = args.contains("-r");
                for (String arg : need(args.stream().filter(a -> !a.equals("-r")).toList(), 1, "a file")) {
                    String path = computer.resolve(arg);
                    if (!folders && computer.kind(path) == Volume.Kind.FOLDER) throw new ShellError(arg + ": is a folder, use rm -r");
                    computer.remove(path);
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
                computer.out(io, only ? lines + "\n" : lines + " " + all + " " + text.length() + "\n");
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
                computer.out(io, out.toString());
            }
            case "read" -> {
                List<String> names = args.isEmpty() ? List.of("REPLY") : args;
                for (String variable : names) if (!variable.matches("[A-Za-z_][A-Za-z0-9_]*")) throw new ShellError(variable + ": bad name");
                computer.readLine(io, line -> assign(names, line));
            }
            case "sleep" -> {
                double seconds;
                try {
                    seconds = Double.parseDouble(need(args, 1, "a number of seconds").getFirst());
                } catch (NumberFormatException e) {
                    throw new ShellError(args.getFirst() + ": not a number");
                }
                computer.pause(Math.clamp(Math.round(seconds * TICKS), 1, 1_000_000));
            }
            case "test", "[" -> {
                if (name.equals("[") && (args.isEmpty() || !args.getLast().equals("]"))) throw new ShellError("missing ]");
                computer.status = test(name.equals("[") ? args.subList(0, args.size() - 1) : args) ? 0 : 1;
            }
            case "exit" -> computer.exit(args.isEmpty() ? computer.status : count(args.getFirst()));
            case "break" -> computer.leaveLoop(true);
            case "continue" -> computer.leaveLoop(false);
            case "sh" -> start(need(args, 1, "a script"), io);
            case "clear" -> computer.clear();
            case "nano" -> edit(computer.resolve(need(args, 1, "a file").getFirst()));
            case "journal" -> edit(computer.simple() || computer.kind("home") != Volume.Kind.FOLDER ? "journal" : "home/journal");
            case "sync" -> computer.disks().forEach(Disk::settle);
            case "df" -> df(io);
            case "label" -> {
                Disk disk = disk(need(args, 1, "a drive").getFirst());
                if (args.size() == 1) computer.out(io, disk.label() + "\n");
                else {
                    if (!args.get(1).matches(Disk.NAME)) throw new ShellError("use up to 24 letters, digits, - and _");
                    if (disk.locked()) throw new ShellError("the disk is write-protected");
                    if (disk.kind.once() && !disk.label().isEmpty()) throw new ShellError("it has a label already");
                    disk.label(args.get(1));
                    computer.mount();
                }
            }
            case "format" -> {
                Disk disk = disk(need(args, 1, "a drive").getFirst());
                if (disk == computer.system()) throw new ShellError("the computer runs from it");
                computer.out(io, "Erase the " + disk.kind.title + " " + args.getFirst() + "? yes/no [no]: ");
                computer.readLine(io, answer -> {
                    computer.status = answer != null && answer.strip().toLowerCase(Locale.ROOT).startsWith("y") ? 0 : 1;
                    try {
                        if (computer.status == 0) disk.format();
                    } catch (ShellError e) {
                        computer.print("format: " + e.getMessage() + "\n");
                        computer.status = 1;
                    }
                });
            }
            case "eject" -> {
                Drive drive = computer.drive(need(args, 1, "a drive").getFirst());
                if (drive.disk() == null) throw new ShellError("it is empty");
                if (drive.eject() == null) throw new ShellError("open the computer to take it out");
                drive.disk().settle();
                drive.eject().run();
            }
            case "recover" -> recover(need(args, 2, "a file or folder, and where to put it"), io);
            case "install" -> {
                if (computer.simple()) throw new ShellError("only a computer with a system can do that");
                computer.push(new Installer(computer, args.isEmpty() ? null : args.getFirst(), io));
            }
            case "passwd" -> {
                if (computer.simple()) throw new ShellError("this computer has no password");
                computer.out(io, "New password, or nothing for none: ");
                computer.readLine(io, true, line -> {
                    if (line == null) return;
                    try {
                        if (!line.isEmpty()) computer.write(Lodestar.PASSWORD, Lodestar.scramble(line) + "\n");
                        else if (computer.kind(Lodestar.PASSWORD) != null) computer.remove(Lodestar.PASSWORD);
                    } catch (ShellError e) {
                        computer.print("passwd: " + e.getMessage() + "\n");
                        computer.status = 1;
                    }
                });
            }
            case "name" -> {
                if (args.isEmpty()) computer.out(io, computer.address() + "\n");
                else if (computer.simple()) throw new ShellError("this computer cannot change its name");
                else if (!args.getFirst().matches(Disk.NAME)) throw new ShellError("use up to 24 letters, digits, - and _");
                else computer.write(Lodestar.NAME, args.getFirst() + "\n");
            }
            case "uptime" -> computer.out(io, computer.uptime() / TICKS + "\n");
            case "parts" -> computer.out(io, computer.hardware.get());
            case "reboot" -> {
                if (!args.isEmpty()) computer.drive(args.getFirst());
                computer.restart(args.isEmpty() ? null : args.getFirst().replace("/dev/", ""));
            }
            default -> throw new ShellError("not found. Type help for a list");
        }
    }

    private Disk disk(String drive) throws ShellError {
        Disk disk = computer.drive(drive).disk();
        if (disk == null) throw new ShellError(drive + ": is empty");
        return disk;
    }

    private void df(Io io) throws ShellError {
        String row = "%-22s %6d of %6d   %s\n";
        if (computer.simple()) computer.out(io, String.format(Locale.ROOT, row, "/", computer.ownUsed(), computer.ownSize(), ""));
        for (var entry : computer.named().entrySet()) {
            Disk disk = entry.getValue().disk();
            String folder = disk == computer.system() ? "/" : computer.mounted().entrySet().stream().filter(e -> e.getValue() == disk).map(e -> "/" + Computer.MEDIA + "/" + e.getKey()).findFirst().orElse("");
            computer.out(io, disk == null ? String.format(Locale.ROOT, "%-22s %-18s%s\n", "", "empty", entry.getKey()) : String.format(Locale.ROOT, row, folder, disk.used(), disk.kind.capacity, entry.getKey()));
        }
    }

    /** Saves what it can of a file or a folder, one file after another. */
    private void recover(List<String> args, Io io) throws ShellError {
        String from = computer.resolve(args.getFirst()), into = computer.resolve(args.getLast());
        if (computer.kind(from) == null) throw new ShellError(args.getFirst() + ": no such file");
        String to = computer.kind(into) == Volume.Kind.FOLDER ? into + "/" + from.substring(from.lastIndexOf('/') + 1) : into;
        List<String> files = new ArrayList<>();
        tree(from, "", files);
        computer.push(new Task() {
            private int next;

            @Override
            boolean step() throws ShellError {
                if (next == files.size()) return true;
                String file = files.get(next++);
                if (computer.kind(from + file) == Volume.Kind.FOLDER) {
                    if (computer.kind(to + file) == null) computer.makeFolder(to + file);
                    return false;
                }
                String text = computer.recover(from + file);
                computer.write(to + file, text);
                long lost = text.chars().filter(c -> c == Disk.LOST).count();
                computer.out(io, String.format(Locale.ROOT, "%3d%% saved  /%s\n", text.isEmpty() ? 100 : 100 - Math.ceilDiv(100 * lost, text.length()), to + file));
                return false;
            }
        });
    }

    /** Paths of everything in a folder, starting with the folder itself. */
    private void tree(String top, String path, List<String> found) {
        found.add(path);
        if (computer.kind(top + path) == Volume.Kind.FOLDER) for (String name : computer.list(top + path)) tree(top, path + "/" + name, found);
    }

    private void start(List<String> words, Io io) throws ShellError { computer.push(script(computer.read(computer.resolve(words.getFirst())), words, io)); }

    private void edit(String path) throws ShellError {
        if (computer.kind(path) == Volume.Kind.FOLDER) throw new ShellError("/" + path + ": is a folder");
        String text = computer.kind(path) == null ? "" : computer.read(path);
        if (text.length() > Computer.MAX_EDIT) throw new ShellError("/" + path + ": too long to edit");
        computer.open(new Computer.Edit(path, text));
    }

    private void assign(List<String> names, String line) {
        computer.status = line == null ? 1 : 0;
        String[] parts = (line == null ? "" : line.strip()).split("\\s+", names.size());
        try {
            for (int i = 0; i < names.size(); i++) computer.set(names.get(i), i < parts.length ? parts[i] : "");
        } catch (ShellError e) {
            computer.print("read: " + e.getMessage() + "\n");
            computer.status = 1;
        }
    }

    private void ls(List<String> args, Io io) throws ShellError {
        boolean details = args.contains("-l");
        List<String> paths = args.stream().filter(a -> !a.startsWith("-")).toList();
        for (String arg : paths.isEmpty() ? List.of(".") : paths) {
            String path = computer.resolve(arg);
            Volume.Kind kind = computer.kind(path);
            if (kind == null) throw new ShellError(arg + ": no such file");
            if (paths.size() > 1 && kind == Volume.Kind.FOLDER) computer.out(io, arg + ":\n");
            for (String name : kind == Volume.Kind.FILE ? List.of(arg) : computer.list(path)) {
                String full = kind == Volume.Kind.FILE ? path : path.isEmpty() ? name : path + "/" + name;
                boolean folder = computer.kind(full) == Volume.Kind.FOLDER;
                String shown = name + (folder ? "/" : "");
                if (!details) computer.out(io, shown + "\n");
                else if (full.startsWith("dev/")) computer.out(io, String.format(Locale.ROOT, "%-20s %-17s %s\n", shown, computer.describeDevice(full.substring(4)), computer.read(full).strip()));
                else computer.out(io, String.format(Locale.ROOT, "%-20s %s\n", shown, folder ? "" : computer.size(full)));
            }
        }
    }

    private void copy(List<String> args, boolean move, boolean folders) throws ShellError {
        String to = computer.resolve(args.getLast());
        boolean into = computer.kind(to) == Volume.Kind.FOLDER;
        if (args.size() > 2 && !into) throw new ShellError(args.getLast() + ": no such folder");
        for (String arg : args.subList(0, args.size() - 1)) {
            String from = computer.resolve(arg), target = into ? (to.isEmpty() ? "" : to + "/") + from.substring(from.lastIndexOf('/') + 1) : to;
            if (from.equals(target)) throw new ShellError(arg + ": is the same file");
            if (computer.kind(from) == Volume.Kind.FOLDER) {
                if (!folders && !move) throw new ShellError(arg + ": is a folder, use cp -r");
                if (from.isEmpty() || (target + "/").startsWith(from + "/")) throw new ShellError(arg + ": cannot go into itself");
                List<String> all = new ArrayList<>();
                tree(from, "", all);
                for (String file : all) {
                    if (computer.kind(from + file) == Volume.Kind.FILE) computer.write(target + file, computer.read(from + file));
                    else if (computer.kind(target + file) == null) computer.makeFolder(target + file);
                }
            } else computer.write(target, computer.read(from));
            if (move) computer.remove(from);
        }
    }

    private void grep(List<String> args, Io io) throws ShellError {
        List<String> plain = new ArrayList<>(args);
        boolean invert = plain.remove("-v"), ignoreCase = plain.remove("-i"), count = plain.remove("-c"), quiet = plain.remove("-q");
        need(plain, 1, "text to look for");
        String wanted = ignoreCase ? plain.getFirst().toLowerCase(Locale.ROOT) : plain.getFirst();
        Predicate<String> has = line -> (ignoreCase ? line.toLowerCase(Locale.ROOT) : line).contains(wanted);
        List<String> found = lines(plain.subList(1, plain.size()), io).stream().filter(invert ? has.negate() : has).toList();
        if (count) computer.out(io, found.size() + "\n");
        else if (!quiet) print(found, io);
        computer.status = found.isEmpty() ? 1 : 0;
    }

    private boolean test(List<String> args) throws ShellError {
        if (!args.isEmpty() && args.getFirst().equals("!")) return !test(args.subList(1, args.size()));
        if (args.size() < 2) return !args.isEmpty() && !args.getFirst().isEmpty();
        String a = args.getFirst(), b = args.getLast();
        if (args.size() == 2) return switch (a) {
            case "-e" -> computer.kind(computer.resolve(b)) != null;
            case "-f" -> computer.kind(computer.resolve(b)) == Volume.Kind.FILE;
            case "-d" -> computer.kind(computer.resolve(b)) == Volume.Kind.FOLDER;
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

    private static List<String> need(List<String> args, int count, String what) throws ShellError {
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

    private static int count(String text) throws ShellError { return Math.clamp(number(text), 0, MAX_COUNT); }

    /** The named files one after another, or the input if none are named. */
    private String text(List<String> files, Io io) throws ShellError {
        if (files.isEmpty()) {
            if (io.in() == null) throw new ShellError("needs a file");
            return io.in().rest();
        }
        StringBuilder out = new StringBuilder();
        for (String file : files) {
            out.append(computer.read(computer.resolve(file)));
            if (out.length() > 2 * computer.memory) throw new ShellError("too much text");
        }
        return out.toString();
    }

    private List<String> lines(List<String> files, Io io) throws ShellError { return text(files, io).lines().toList(); }

    private void print(List<String> lines, Io io) throws ShellError { computer.out(io, lines.stream().map(l -> l + "\n").collect(Collectors.joining())); }
}
