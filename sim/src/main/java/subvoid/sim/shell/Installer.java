package subvoid.sim.shell;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import subvoid.sim.shell.Shell.Io;

/** Asks where to install the system, and then copies it there one file after another. */
final class Installer extends Shell.Task {
    private enum Phase { WHERE, ERASE, NAME, PASSWORD, COPY }

    private final Shell shell;
    private final Computer computer;
    private final Io io;
    private final Map<String, Drive> targets = new TreeMap<>();
    private final Deque<String> programs;
    private Phase phase = Phase.WHERE;
    private boolean asked;
    private String answer, name = "", password = "";
    private Disk target;
    private int failed;

    /** @param where the drive to install on, or null to ask */
    Installer(Shell shell, String where, Io io) throws ShellError {
        this.shell = shell;
        computer = shell.computer;
        this.io = io;
        programs = new ArrayDeque<>(Lodestar.programs(computer.root()));
        computer.named().forEach((name, drive) -> { if (drive.disk() != null && drive.disk() != computer.system() && drive.disk().kind.seek < Disk.Kind.TAPE.seek) targets.put(name, drive); });
        if (targets.isEmpty()) throw new ShellError("there is no other disk to install on");
        if (where != null) answer = where;
        else {
            shell.out(io, "Where to install Lodestar?\n");
            for (var entry : targets.entrySet()) shell.out(io, String.format(Locale.ROOT, "  %-9s %-17s %s\n", entry.getKey(), entry.getValue().title(), entry.getValue().state()));
        }
        asked = where != null;
    }

    @Override
    boolean step() throws ShellError {
        if (phase == Phase.COPY) return copy();
        if (!asked) {
            asked = true;
            ask();
            return false;
        }
        asked = false;
        if (answer == null) throw new ShellError("stopped");
        take(answer.strip());
        return false;
    }

    private void ask() throws ShellError {
        String question = switch (phase) {
            case WHERE -> "Drive [" + first() + "]: ";
            case ERASE -> "Erase what is on it? No keeps its files. yes/no [no]: ";
            case NAME -> "Name of this computer [none]: ";
            default -> "Password [none]: ";
        };
        shell.out(io, question);
        shell.readLine(io, phase == Phase.PASSWORD, line -> answer = line);
    }

    /** What it suggests: a drive that can keep a system, if there is one. */
    private String first() { return targets.entrySet().stream().filter(e -> e.getValue().disk().kind.fixed()).map(Map.Entry::getKey).findFirst().orElse(targets.keySet().iterator().next()); }

    private void take(String text) throws ShellError {
        switch (phase) {
            case WHERE -> {
                Drive drive = computer.drive(text.isEmpty() ? first() : text);
                if (!targets.containsValue(drive)) throw new ShellError(text + ": cannot install there");
                target = drive.disk();
                if (target.locked()) throw new ShellError("the disk is write-protected");
                phase = target.blank() ? next() : Phase.ERASE;
            }
            case ERASE -> {
                if (text.toLowerCase(Locale.ROOT).startsWith("y")) target.format();
                phase = next();
            }
            case NAME -> {
                if (!text.isEmpty() && !text.matches(Disk.NAME)) shell.out(io, "Use up to 24 letters, digits, - and _\n");
                else {
                    name = text;
                    phase = Phase.PASSWORD;
                }
            }
            default -> {
                password = text;
                phase = Phase.COPY;
            }
        }
        if (phase == Phase.COPY) prepare();
    }

    private Phase next() { return target.kind.fixed() ? Phase.NAME : Phase.COPY; }

    /** Writes everything but the programs and the system file, which comes last so that half a system never starts. */
    private void prepare() throws ShellError {
        Volume to = target.volume();
        for (var entry : Lodestar.system(target.kind.fixed()).entrySet()) {
            String path = entry.getKey();
            if (path.equals(Lodestar.FILE) || path.equals(Lodestar.VERSION_FILE)) continue;
            if (entry.getValue() == null) {
                if (to.kind(path) == null) to.makeFolder(path);
            } else if (to.kind(path) == null) write(path, entry.getValue());
        }
        // An install disk from before does not have all programs. With its version, the first start adds them.
        String version = version();
        if (!version.isEmpty()) write(Lodestar.VERSION_FILE, version + "\n");
        else if (to.kind(Lodestar.VERSION_FILE) != null) to.remove(Lodestar.VERSION_FILE);
        if (!name.isEmpty()) write(Lodestar.NAME, name + "\n");
        if (!password.isEmpty()) write(Lodestar.PASSWORD, Lodestar.scramble(password) + "\n");
    }

    /** The version of the programs that it copies, or nothing if that is not known. */
    private String version() {
        try {
            return computer.kind(Lodestar.VERSION_FILE) == null ? "" : computer.read(Lodestar.VERSION_FILE).strip();
        } catch (ShellError e) {
            return "";
        }
    }

    private void write(String path, String text) throws ShellError {
        target.volume().write(path, text);
        computer.spendLetters(text.length());
        shell.pause(target.volume().delay(text.length()));
    }

    private boolean copy() throws ShellError {
        if (!computer.disks().contains(target)) throw new ShellError("the disk is gone");
        if (programs.isEmpty()) {
            write(Lodestar.FILE, Lodestar.system(target.kind.fixed()).get(Lodestar.FILE));
            if (failed > 0) shell.out(io, failed + " programs could not be read\n");
            shell.out(io, target.kind.fixed() ? "Done. Type reboot to start it.\n" : "Done. This is an install disk now.\n");
            target.settle();
            return true;
        }
        String path = programs.poll();
        try {
            String text = shell.read(path);
            Lodestar.program(text);
            write(path, text);
            shell.out(io, path + "\n");
        } catch (ShellError e) {
            if (!computer.disks().contains(computer.system())) throw e;
            failed++;
            shell.out(io, e.getMessage() + "\n");
        }
        return false;
    }
}
