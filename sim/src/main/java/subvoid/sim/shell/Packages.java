package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import subvoid.sim.shell.Shell.Io;

import static subvoid.sim.shell.Commands.need;

/**
 * Software that comes on disks. A package is a folder in {@code /pkg} of a disk: a file {@code about} that says what it is, programs in
 * {@code bin}, services in {@code service} and other files in {@code home}. The computer remembers in {@code /usr/pkg} which files belong to it.
 */
final class Packages {
    static final String FOLDER = "pkg", ABOUT = "about";
    static final String RECORDS = "usr/pkg";
    /** Where the folders of a package go. */
    private static final Map<String, String> PLACES = Map.of("bin/", "usr/bin/", "service/", Lodestar.SERVICES + "/", "home/", "home/");

    private final Shell shell;

    /** Where a file of a package goes when someone installs it. */
    static String place(String path) { return PLACES.entrySet().stream().filter(place -> path.startsWith(place.getKey())).map(place -> place.getValue() + path.substring(place.getKey().length())).findFirst().orElseThrow(); }

    Packages(Shell shell) { this.shell = shell; }

    void run(List<String> args, Io io) throws ShellError {
        if (shell.computer.simple()) throw new ShellError("this computer cannot install anything");
        String what = args.isEmpty() ? "list" : args.getFirst();
        switch (what) {
            case "list" -> {
                List<String> names = shell.kind(RECORDS) == Volume.Kind.FOLDER ? shell.list(RECORDS) : List.of();
                for (String name : names) shell.out(io, name + "\n");
                if (names.isEmpty()) shell.out(io, "Nothing is installed. pkg search looks on the disks\n");
            }
            case "search" -> {
                TreeMap<String, String> found = found();
                for (var entry : found.entrySet()) shell.out(io, String.format(Locale.ROOT, "%-12s %s\n", entry.getKey(), about(entry.getValue()).lines().findFirst().orElse("")));
                if (found.isEmpty()) shell.out(io, "No disk here has software on it\n");
            }
            case "info" -> shell.out(io, about(find(need(args, 2, "a name").get(1))));
            case "install" -> install(need(args, 2, "a name").get(1), io);
            case "remove" -> remove(need(args, 2, "a name").get(1));
            case "make" -> make(need(args, 4, "a name, a disk in /media, and programs").subList(1, args.size()));
            default -> throw new ShellError("use list, search, info, install, remove or make");
        }
    }

    /** Folders of all packages on disks, by name. */
    private TreeMap<String, String> found() {
        TreeMap<String, String> found = new TreeMap<>();
        for (String disk : shell.list(Computer.MEDIA)) {
            String folder = Computer.MEDIA + "/" + disk + "/" + FOLDER;
            if (shell.kind(folder) == Volume.Kind.FOLDER) for (String name : shell.list(folder)) if (shell.kind(folder + "/" + name + "/" + ABOUT) == Volume.Kind.FILE) found.putIfAbsent(name, folder + "/" + name);
        }
        return found;
    }

    private String find(String name) throws ShellError {
        String folder = found().get(name);
        if (folder == null) throw new ShellError(name + ": is on no disk here");
        return folder;
    }

    private String about(String folder) throws ShellError { return shell.read(folder + "/" + ABOUT); }

    private void install(String name, Io io) throws ShellError {
        shell.administrator();
        String from = find(name), record = RECORDS + "/" + name;
        List<String> all = new ArrayList<>(), old = shell.kind(record) == Volume.Kind.FILE ? shell.read(record).lines().toList() : List.of();
        shell.commands().tree(from, "", all);
        TreeMap<String, String> files = new TreeMap<>();
        for (String path : all) for (var place : PLACES.entrySet()) {
            if (!path.startsWith("/" + place.getKey()) || shell.kind(from + path) != Volume.Kind.FILE) continue;
            String to = place.getValue() + path.substring(1 + place.getKey().length());
            // What people changed in their home stays as it is.
            if (shell.kind(to) != null && to.startsWith("home/")) continue;
            if (shell.kind(to) != null && !old.contains(to)) throw new ShellError("/" + to + ": exists already");
            files.put(to, shell.read(from + path));
        }
        for (var file : files.entrySet()) {
            folders(file.getKey());
            shell.write(file.getKey(), file.getValue());
            shell.out(io, "/" + file.getKey() + "\n");
        }
        folders(record);
        shell.write(record, String.join("\n", files.keySet()) + "\n");
        for (String path : files.keySet()) {
            if (!path.startsWith(Lodestar.SERVICES)) continue;
            String service = path.substring(Lodestar.SERVICES.length() + 1);
            if (shell.computer.serving(service)) shell.computer.drop(shell.computer.services.get(service));
            if (!service.endsWith(Lodestar.DISABLED)) shell.computer.serve(service);
        }
    }

    /** Makes the folders that a file needs. */
    private void folders(String path) throws ShellError {
        for (int slash = path.indexOf('/'); slash >= 0; slash = path.indexOf('/', slash + 1)) if (shell.kind(path.substring(0, slash)) == null) shell.makeFolder(path.substring(0, slash));
    }

    private void remove(String name) throws ShellError {
        shell.administrator();
        String record = RECORDS + "/" + name;
        if (shell.kind(record) != Volume.Kind.FILE) throw new ShellError(name + ": is not installed");
        for (String path : shell.read(record).lines().toList()) {
            String service = path.startsWith(Lodestar.SERVICES) ? path.substring(Lodestar.SERVICES.length() + 1) : "";
            if (shell.computer.serving(service)) shell.computer.drop(shell.computer.services.get(service));
            // Only its own places, whatever someone wrote in the record.
            if (shell.kind(path) == Volume.Kind.FILE && !path.startsWith("home/") && PLACES.values().stream().anyMatch(path::startsWith)) shell.remove(path);
        }
        shell.remove(record);
    }

    /** Puts programs on a disk so that others can install them. */
    private void make(List<String> args) throws ShellError {
        String name = args.getFirst(), disk = shell.resolve(args.get(1)), folder = disk + "/" + FOLDER + "/" + name;
        if (!name.matches(Disk.NAME)) throw new ShellError("use up to 24 letters, digits, - and _");
        if (!disk.matches(Computer.MEDIA + "/[^/]+")) throw new ShellError(args.get(1) + ": is no disk in /" + Computer.MEDIA);
        folders(folder + "/bin/x");
        for (String file : args.subList(2, args.size())) {
            String path = shell.resolve(file);
            shell.write(folder + "/bin/" + path.substring(path.lastIndexOf('/') + 1), shell.read(path));
        }
        shell.write(folder + "/" + ABOUT, name + ", made by " + shell.user.name() + " on " + shell.computer.address() + "\n");
    }
}
