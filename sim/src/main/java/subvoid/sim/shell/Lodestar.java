package subvoid.sim.shell;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** The system that computers run: the files that make a disk start one, and how they get there. */
public final class Lodestar {
    /** Files that the world around a computer has to know too. */
    public static final String NAME = "etc/name", USERS = "etc/users", ADDRESS = "etc/ip", SUBNETS = "etc/network", FIREWALL = "etc/firewall", SHARE = Post.SHARE;
    static final String FILE = "boot/lodestar.sys", SETTINGS = "boot/settings", GREETING = "etc/motd", STARTUP = "etc/startup",
            PASSWORD = "etc/password", TRUSTED = "etc/trusted", PROFILE = "etc/profile", SERVICES = "etc/service", FOUND = "var/log/boot", LOG = "var/log/system", CHANNEL = "etc/channel", COLOR = "etc/color", LEASES = "etc/leases", WIFI = "etc/wifi", TEMPORARY = "tmp",
            VERSION_FILE = "boot/version", VERSION = "7";
    /** Files that only administrators can read. */
    static final Set<String> SECRET = Set.of(PASSWORD, USERS);
    /** What the name of a service ends in if it does not start with the computer. */
    static final String DISABLED = ".off";
    /** What the system file says. The firmware starts nothing else, so a damaged one is of no use. */
    private static final String SYSTEM = "LODESTAR SYSTEM 1\nLoads /bin and runs /etc/startup.\n", INSTALLER = "LODESTAR INSTALLER 1\nPuts Lodestar on another disk.\n";
    /** A file that starts with this and a name runs that program. */
    static final String PROGRAM = "#!program ";
    private static final List<String> FOLDERS = List.of("bin", "boot", "etc", "etc/service", "home", Post.SHARE, "tmp", "usr", "usr/bin", "usr/pkg", "var", "var/log");
    /** Programs that came with the second version, the third, the fourth, the sixth and the seventh. */
    private static final List<String> SECOND = List.of("ps", "top", "fsck", "log", "ping", "mount", "unmount", "files", "dash", "ssh", "scp", "pkg", "service", "user", "whoami", "date", "cut", "tr", "uniq",
            "printf", "less", "tree", "devices"), THIRD = List.of("flash", "channel"), FOURTH = List.of("color"), SIXTH = List.of("tap"), SEVENTH = List.of("ip", "scan", "trace", "networks", "wifi", "mail", "fetch");
    /** What each version added, from the second on. */
    private static final List<List<String>> ADDED = List.of(SECOND, THIRD, FOURTH, List.of(), SIXTH, SEVENTH);
    /** Programs that come with it. Without its file in /bin, a program cannot be used. */
    static final TreeSet<String> PROGRAMS = new TreeSet<>(List.of("ls", "cat", "nano", "journal", "cp", "mv", "rm", "mkdir", "grep", "head", "tail", "wc", "sort", "seq", "sh", "sleep",
            "clear", "name", "passwd", "uptime", "parts", "df", "label", "format", "eject", "sync", "recover", "install"));

    /** Programs that do not come with it, but with {@link Software}. */
    static final Set<String> SOLD = Set.of("map");

    static {
        ADDED.forEach(PROGRAMS::addAll);
    }

    private Lodestar() {}

    /** Whether the firmware can start from this disk. Tapes are too slow for that. */
    public static boolean starts(Disk disk) {
        String text = system(disk);
        return INSTALLER.equals(text) && disk.kind != Disk.Kind.TAPE || disk.kind.fixed() && SYSTEM.equals(text);
    }

    /** Whether it has a system file that does not work. */
    static boolean damaged(Disk disk) {
        String text = system(disk);
        return text != null && !text.equals(SYSTEM) && !text.equals(INSTALLER);
    }

    static boolean installer(Disk disk) { return INSTALLER.equals(system(disk)); }

    private static String system(Disk disk) {
        Volume files = disk.volume();
        if (files.kind(FILE) != Volume.Kind.FILE) return null;
        try {
            return files.read(FILE);
        } catch (ShellError e) {
            return "";
        }
    }

    /** The name of the program that a file runs, or null if it is a script. */
    static String program(String text) throws ShellError {
        if (!text.startsWith(PROGRAM)) return null;
        String name = text.substring(PROGRAM.length()).strip();
        if (!PROGRAMS.contains(name) && !SOLD.contains(name)) throw new ShellError("damaged. Copy it from an install disk");
        return name;
    }

    /** Installs the system on a disk, at once and whatever its limits. */
    public static void install(Disk disk, String name) {
        Map<String, String> files = system(disk.kind.fixed());
        PROGRAMS.forEach(program -> files.put("bin/" + program, PROGRAM + program + "\n"));
        if (!name.isEmpty()) files.put(NAME, name + "\n");
        disk.fill(files);
    }

    /** Everything but the programs. Folders map to null. */
    static TreeMap<String, String> system(boolean fixed) {
        TreeMap<String, String> files = new TreeMap<>();
        FOLDERS.forEach(folder -> files.put(folder, null));
        files.put(FILE, fixed ? SYSTEM : INSTALLER);
        files.put(VERSION_FILE, VERSION + "\n");
        files.put(SETTINGS, "greeting=/" + GREETING + "\nstartup=/" + STARTUP + "\nfolder=/home\n");
        files.put(GREETING, fixed ? "Lodestar " + VERSION + ". Type help for a list of commands.\n" : "Lodestar " + VERSION + " install disk\n");
        if (!fixed) files.put(STARTUP, "install\n");
        return files;
    }

    /** Adds what is new to a system from an older version. Programs that someone deleted stay away. */
    static void update(Disk disk) {
        Volume files = disk.volume();
        try {
            String version = files.kind(VERSION_FILE) == null ? "" : files.read(VERSION_FILE).strip();
            if (version.equals(VERSION)) return;
            int had = version.matches("[1-9]") ? Integer.parseInt(version) : 1;
            List<String> programs = new ArrayList<>();
            for (int i = 0; i < ADDED.size(); i++) {
                // Before version 5, a system from an older install disk claimed to be new although all the programs of a version were missing.
                if (had < i + 2 || had < 5 && !ADDED.get(i).isEmpty() && ADDED.get(i).stream().noneMatch(program -> files.kind("bin/" + program) != null)) programs.addAll(ADDED.get(i));
            }
            for (String folder : FOLDERS) if (files.kind(folder) == null) files.makeFolder(folder);
            for (String program : programs) if (files.kind("bin/" + program) == null) files.write("bin/" + program, PROGRAM + program + "\n");
            files.write(VERSION_FILE, VERSION + "\n");
        } catch (ShellError e) {
            // A full disk keeps what fits, and it tries again at the next start.
            return;
        }
    }

    /** What a file of the system should say, or null for other files. */
    static String original(String path, Disk disk) {
        if (path.startsWith("bin/")) return PROGRAMS.contains(path.substring(4)) ? PROGRAM + path.substring(4) + "\n" : null;
        return path.equals(FILE) || path.equals(SETTINGS) || path.equals(VERSION_FILE) ? system(disk.kind.fixed()).get(path) : null;
    }

    /** The value of one boot setting. */
    static String setting(String settings, String name, String otherwise) {
        return settings.lines().filter(line -> line.startsWith(name + "=")).map(line -> line.substring(name.length() + 1).strip()).findFirst().orElse(otherwise);
    }

    /** Sets the password of the owner. */
    public static void lock(Disk disk, String password) { disk.fill(Map.of(PASSWORD, scramble(password) + "\n")); }

    /** What is saved instead of a password. */
    static String scramble(String password) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(("lodestar" + password).getBytes(StandardCharsets.UTF_8)), 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Moves the files of a computer from before it needed a system onto a disk that has one. Such a computer had its own files and
     * reached its disks at {@code /disk}, {@code /disk2} and so on.
     *
     * @param own its own files
     * @param old what was in its disk slots, or null for an empty one
     * @param boot the disk with the system, which can be one of them
     */
    public static void move(Map<String, String> own, List<Disk> old, Disk boot) {
        fill(boot, rename(own, old, boot));
        boot.fill(Map.of(SETTINGS, system(true).get(SETTINGS).replace("folder=/home", "folder=/")));
    }

    /** Puts files on a disk with the system. The boot script and the greeting of a simple computer go where the system looks for them. */
    public static void fill(Disk boot, Map<String, String> files) {
        Map<String, String> moved = new HashMap<>();
        files.forEach((path, text) -> {
            if (!path.startsWith("bin/") || !PROGRAMS.contains(path.substring(4))) moved.put(path.equals(Computer.BOOT) ? STARTUP : path.equals(Computer.GREETING) ? GREETING : path, text);
        });
        boot.fill(moved);
    }

    /** Labels disks so that they get a folder in /media with the name they used to have, and returns the files with that folder in their text. */
    public static Map<String, String> rename(Map<String, String> files, List<Disk> old, Disk boot) {
        Map<String, String> renamed = new HashMap<>(files);
        for (int i = 0; i < old.size(); i++) {
            Disk disk = old.get(i);
            if (disk == null || disk == boot) continue;
            if (disk.label().isEmpty()) disk.label(slot(i));
            String pattern = "(?<![\\w/])/" + slot(i) + "(?![\\w-])", now = "/" + Computer.MEDIA + "/" + slot(i);
            renamed.replaceAll((path, text) -> text == null ? null : text.replaceAll(pattern, now));
        }
        return renamed;
    }

    /** The folder in /media of each disk, named after its label. */
    public static TreeMap<String, Disk> folders(List<Disk> disks) {
        TreeMap<String, Disk> folders = new TreeMap<>();
        for (Disk disk : disks) {
            String name = disk.label().isEmpty() ? disk.kind.folder : disk.label(), free = name;
            for (int i = 2; folders.containsKey(free); i++) free = name + i;
            folders.put(free, disk);
        }
        return folders;
    }

    /** What the folder of a disk was called, by its slot. */
    static String slot(int slot) { return slot == 0 ? "disk" : "disk" + (slot + 1); }

    /** Moves what is on an old disk into the folder where scripts look for it, to make place for the system. */
    public static void makeRoom(Disk disk, int slot) {
        Map<String, String> before = disk.contents(), after = new HashMap<>();
        before.forEach((path, text) -> after.put(slot(slot) + "/" + path, text));
        disk.replace(after);
    }

    /** Programs on a disk or computer, by path. */
    static List<String> programs(Volume from) throws ShellError {
        List<String> found = new ArrayList<>();
        if (from.kind("bin") == Volume.Kind.FOLDER) for (String name : from.list("bin")) if (PROGRAMS.contains(name) && from.kind("bin/" + name) == Volume.Kind.FILE) found.add("bin/" + name);
        return found;
    }
}
