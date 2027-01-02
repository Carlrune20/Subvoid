package subvoid.sim.shell;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;
import subvoid.api.Frame;
import subvoid.sim.chart.Chart;
import subvoid.sim.net.Address;
import subvoid.sim.net.Firewall;
import subvoid.sim.net.Ip;
import subvoid.sim.net.Net;

/**
 * A small computer that runs shell scripts, a fixed number of steps each tick. Everything it can reach is in memory: the files
 * of the disk it started from, other disks in {@code /media}, and machines on its data network in {@code /dev}. A simple one
 * keeps its files itself and needs no disk. Several shells share its steps, so a busy computer gets slower.
 * It counts as a monitor itself, for computers with a screen of their own.
 */
public final class Computer extends Seat {
    /** The size of a terminal's screen, in letters. */
    public static final int COLUMNS = 56, ROWS = 18;
    /** Longest text the editor opens. A client can send this much in one packet, whatever the letters. */
    public static final int MAX_EDIT = 10_000;
    /** On a computer that needs no disk, the script that runs when it starts and the text it shows first. */
    public static final String BOOT = "boot", GREETING = "motd";
    /** The name of whoever uses a computer that has no other users. */
    public static final String OWNER = User.OWNER.name();
    /** The file with the radio channel on a computer that needs no disk. */
    private static final String CHANNEL = "channel";
    /** The same for the address that someone chose. */
    private static final String ADDRESS = "ip";
    /** The same for the color of the screen. */
    private static final String COLOR = "color";
    /** Where it was when it last knew that, as a line with a name, x and z. */
    static final String POSITION = "etc/position";
    static final String MEDIA = "media", DEV = "dev";
    static final int TICKS = 20;
    /** What the screen says when there is nothing to start from. */
    private static final String NOTHING = "No bootable device\nPut in a disk with a system, or an install disk.\nPress Enter to look again.\n";

    private static final int MAX_SHELLS = 16, MAX_INBOX = 64;
    /** Handling this many letters counts as one step. */
    private static final int LETTERS_PER_STEP = 64;
    /** Ticks and minutes of a day, and the tick at which a day starts, which is in the morning. */
    private static final int DAY = 24_000, MINUTES = 1440, MORNING = 6000;

    /** A file open in the editor. */
    public record Edit(String path, String text) {}

    /** Files that a computer without a disk keeps itself. Null in the others. */
    private final Files own;
    /** Its top folder. Null while there is nothing to start from. */
    private Volume root;
    /** The disk that it runs from, or null. */
    private Disk system;
    /** Other disks, by their name in /media. */
    private TreeMap<String, Disk> mounts = new TreeMap<>();
    /** Disks that someone gave another folder in /media, or none at all. */
    private final Map<Disk, String> moved = new IdentityHashMap<>();
    private final Volume media = new Media();
    private final Devices devices;
    final Supplier<String> hardware;
    /** Goes up each time a screen changes. */
    private long versions;
    /** Its first session, where the startup script runs. */
    private final Console console = new Console(this, null, 1, COLUMNS, ROWS);
    /** Other sessions, by their number. */
    private final TreeMap<Integer, Console> more = new TreeMap<>();
    private final List<Seat> monitors = new ArrayList<>();
    private int ttys = 1;
    /** Everything that runs. The one of its first session comes first. */
    private final List<Shell> shells = new ArrayList<>();
    /** Services that were started, also those that stopped by themselves. */
    final TreeMap<String, Shell> services = new TreeMap<>();
    final Accounts accounts = new Accounts(this);
    final Log log = new Log(this);
    final Wire wire;
    /** Its place in the networks, which reach further than its own wires. */
    public final Net net;
    private Net.Line line;
    /** What it last read about its networks. */
    private String subnets, rules, chosen;
    private int leaseChanges;
    private final Deque<Frame> inbox = new ArrayDeque<>();
    private List<Drive> drives = List.of();
    /** The name of the drive to start from next, or null for the first that works. */
    private String wanted;
    private boolean on, restart;
    private int stepsPerTick, budget;
    /** Letters that scripts can hold in variables, or in one text on its way between commands. */
    int memory;
    private double used;
    private long uptime, time;

    /** What is in /media: a folder for each disk. */
    private final class Media implements Volume {
        @Override public Kind kind(String path) { return path.isEmpty() ? Kind.FOLDER : null; }
        @Override public Collection<String> list(String folder) { return mounts.keySet(); }
        @Override public String read(String path) throws ShellError { throw new ShellError("/media/" + path + ": no such file"); }
        @Override public void write(String path, String text) throws ShellError { makeFolder(path); }
        @Override public void makeFolder(String path) throws ShellError { throw new ShellError("/media/" + path + ": there is no such disk"); }
        @Override public void remove(String path) throws ShellError { makeFolder(path); }
    }

    /**
     * @param storage most letters it keeps itself, or 0 if it starts from a disk
     * @param network takes the frames it sends
     * @param hardware describes its parts
     */
    public Computer(int storage, int stepsPerTick, int memory, Consumer<Frame> network, Supplier<String> hardware) {
        own = storage > 0 ? new Files(storage + Files.NAME_COST) : null;
        root = own;
        this.stepsPerTick = stepsPerTick;
        this.memory = memory;
        this.hardware = hardware;
        net = new Net((port, frame) -> { if (line == null) network.accept(frame); else line.send(port, frame); }, frame -> { if (inbox.size() < MAX_INBOX) inbox.add(frame); });
        devices = new Devices(net::send);
        wire = new Wire(this, net::send);
        net.log(log::add);
    }

    /** Makes it a router. @param line sends frames from its ports */
    public void router(List<String> ports, Net.Line line) {
        this.line = line;
        net.router(ports);
    }

    /** What is wrong with a script, or null if it can run. */
    public static String mistake(String script) {
        try {
            Script.parse(script);
            return null;
        } catch (ShellError e) {
            return e.getMessage();
        }
    }

    // What the machine around it uses.

    /** Whether it keeps its files itself. */
    public boolean simple() { return own != null; }

    /** The files of a simple computer, where folders map to null. */
    public Map<String, String> files() { return new LinkedHashMap<>(own.entries()); }

    public void files(Map<String, String> files) {
        own.entries().clear();
        own.entries().putAll(files);
    }

    /** Goes up each time the files of a simple computer change. */
    public int fileChanges() { return own == null ? 0 : own.changes; }

    public void address(String address) {
        devices.self = address;
        net.self(address);
    }

    /** Sets its clock, in ticks since the first morning. */
    public void time(long time) { this.time = time; }

    public boolean on() { return on; }

    /** Whether a script is running, rather than waiting for a command. Services do not count. */
    public boolean busy() { return shells.stream().anyMatch(shell -> shell.console != null && !shell.idle()); }

    /** How much of its steps it used in the last tick, from 0 to 1. */
    public double used() { return used; }

    /** Changes how fast it is, and how much it can hold. */
    public void limits(int stepsPerTick, int memory) {
        this.stepsPerTick = stepsPerTick;
        this.memory = memory;
    }

    public List<Drive> drives() { return drives; }

    /** Disks in its drives. */
    public List<Disk> disks() { return drives.stream().map(Drive::disk).filter(Objects::nonNull).toList(); }

    /** The disk that it runs from, or null. */
    public Disk system() { return system; }

    /** Changes the drives and what is in them. A computer that loses the disk it runs from starts again. */
    public void drives(List<Drive> drives) {
        this.drives = List.copyOf(drives);
        TreeMap<String, Drive> named = new TreeMap<>();
        for (Drive drive : drives) {
            int number = 0;
            while (named.containsKey(drive.type() + number)) number++;
            named.put(drive.type() + number, drive);
        }
        devices.drives(named);
        moved.keySet().retainAll(disks());
        mount();
        if (own == null && on && (system == null || !disks().contains(system))) {
            system = null;
            root = null;
            restart = true;
        }
    }

    /** Gives each disk but its own a folder in /media. */
    void mount() {
        mounts = Lodestar.folders(disks().stream().filter(disk -> disk != system && !moved.containsKey(disk)).distinct().toList());
        moved.forEach((disk, name) -> { if (!name.isEmpty() && disk != system) mounts.put(name, disk); });
        redraw();
    }

    /** Changes where a disk is. @param name its folder in /media, nothing for none, or null for the usual one */
    void mount(Disk disk, String name) throws ShellError {
        if (disk == system) throw new ShellError("the computer runs from it");
        if (name != null && mounts.containsKey(name) && mounts.get(name) != disk) throw new ShellError("/" + MEDIA + "/" + name + ": already exists");
        if (name == null) moved.remove(disk);
        else moved.put(disk, name);
        mount();
    }

    /** Places where it can reach the firmware of a microcontroller. */
    public void programmers(List<Programmer> programmers) { devices.programmers(programmers); }

    private Chart chart;

    /** What its maps show. @param chart null if nobody knows the land here */
    public void chart(Chart chart) { this.chart = chart; }

    Chart chart() { return chart; }

    /** Writes down where it is, for a computer that only learns that now and then. */
    public void position(String from, int x, int z) {
        if (system == null) return;
        try {
            String line = from + " " + x + " " + z + "\n";
            if (!line.equals(line(POSITION) + "\n")) system.volume().write(POSITION, line);
        } catch (ShellError e) {
            log.add("/" + POSITION + ": " + e.getMessage());
        }
    }

    Volume root() { return root; }

    Map<String, Disk> mounted() { return mounts; }

    Map<String, Drive> named() { return devices.drives(); }

    Drive drive(String name) throws ShellError { return devices.drive(name); }

    Devices devices() { return devices; }

    /** What it calls itself, or nothing. */
    public String name() {
        String name = own != null ? "" : line(Lodestar.NAME);
        return name.matches(Disk.NAME) ? name : "";
    }

    /** The radio channel it wants, or 0 if it does not say. */
    public int channel() {
        String channel = line(channelFile());
        return channel.matches("[0-9]{1,3}") ? Integer.parseInt(channel) : 0;
    }

    /** An access point that its radio hears. */
    public record Station(String name, boolean locked, int distance) {}

    private List<Station> stations = List.of();
    private String linked = "";

    /** Takes note of the access points near its radio. @param linked the name of the one that it is connected to, or nothing */
    public void stations(List<Station> near, String linked) {
        stations = List.copyOf(near);
        this.linked = linked;
    }

    List<Station> stations() { return stations; }

    String linked() { return linked; }

    String wifiFile() { return own != null ? "wifi" : Lodestar.WIFI; }

    /** The name and the key of the wireless network it wants, or null. */
    public String[] wifi() {
        String[] words = line(wifiFile()).split("\\s+");
        return words[0].isEmpty() ? null : new String[] {words[0], words.length > 1 ? words[1] : ""};
    }

    /** What it shares with everyone, by the path in that folder. */
    public Map<String, String> shared() { return system == null ? Map.of() : Post.shared(this); }

    /** Everyone who has a mailbox on it. */
    public List<String> mailboxes() { return Stream.concat(Stream.of(User.OWNER.name()), accounts.all().stream().map(line -> line[0])).toList(); }

    /** The names in a file with users, and the owner. */
    public static List<String> mailboxes(String users) { return Stream.concat(Stream.of(User.OWNER.name()), Accounts.lines(users).map(line -> line[0])).toList(); }

    /** The rules of a router about who may talk to whom. */
    public String guards() { return line(Lodestar.FIREWALL); }

    /** Puts a letter into the mailbox of someone. Returns whether that worked. */
    public boolean deliver(String user, String from, String when, String text) {
        try {
            Post.deliver(this, user, from, when, text);
            return true;
        } catch (ShellError e) {
            log.add("mail from " + from + ": " + e.getMessage());
            return false;
        }
    }

    /** Adds text to the end of a file, or starts one. Nothing happens if the disk is full or damaged. */
    public void append(String path, String text) {
        String file = path.replaceFirst("^/", ""), folder = file.contains("/") ? file.substring(0, file.lastIndexOf('/')) : "";
        try {
            if (kind(folder) == null) makeFolder(folder);
            write(file, (kind(file) == null ? "" : read(file)) + text);
        } catch (ShellError e) {
            log.add(path + ": " + e.getMessage());
        }
    }

    /** Throws the oldest letters of a user away if there are more than so many. */
    public void tidy(String user, int most) {
        try {
            Post.tidy(this, user, most);
        } catch (ShellError e) {
            log.add("mail for " + user + ": " + e.getMessage());
        }
    }

    /** Reads the files about its networks, if someone changed them, and writes down whom a router gave an address. */
    private void network() {
        if (!net.router()) {
            String now = line(addressFile());
            if (now.equals(chosen)) return;
            chosen = now;
            net.choose(Address.parse(now));
            return;
        }
        if (system == null) return;
        if (subnets == null) for (String line : line(Lodestar.LEASES).lines().toList()) {
            String[] words = line.split(" ");
            if (words.length == 3 && Ip.parse(words[2]) != null) net.leases().put(words[0] + " " + words[1], new Net.Lease(words[1], Ip.parse(words[2])));
        }
        String nets = line(Lodestar.SUBNETS), guards = line(Lodestar.FIREWALL);
        if (!nets.equals(subnets)) for (String mistake : net.subnets(nets)) log.add("/" + Lodestar.SUBNETS + ": " + mistake + "?");
        if (!nets.equals(subnets) || !guards.equals(rules)) {
            Firewall firewall = new Firewall(guards, net::area);
            net.firewall(firewall);
            for (String mistake : firewall.mistakes) log.add("/" + Lodestar.FIREWALL + ": " + mistake + "?");
        }
        subnets = nets;
        rules = guards;
        if (leaseChanges == net.leaseChanges()) return;
        leaseChanges = net.leaseChanges();
        StringBuilder text = new StringBuilder();
        net.leases().forEach((key, lease) -> text.append(key).append(' ').append(lease.ip()).append('\n'));
        try {
            system.volume().write(Lodestar.LEASES, text.toString());
        } catch (ShellError e) {
            log.add("/" + Lodestar.LEASES + ": " + e.getMessage());
        }
    }

    String addressFile() { return own != null ? ADDRESS : Lodestar.ADDRESS; }

    /** The color someone chose for its screen, or null. */
    public Ink color() { return Ink.named(line(colorFile())); }

    String colorFile() { return own != null ? COLOR : Lodestar.COLOR; }

    /** Shows its screens in another color. */
    void recolor() { redraw(); }

    String channelFile() { return own != null ? CHANNEL : Lodestar.CHANNEL; }

    /** What stands in one of its own files, or nothing. */
    private String line(String path) {
        Volume files = own != null ? own : system == null ? null : system.volume();
        try {
            return files == null || files.kind(path) != Volume.Kind.FILE ? "" : files.read(path).strip();
        } catch (ShellError e) {
            return "";
        }
    }

    /** Its name for people. One without a name is only known by its place, which says nothing. */
    public String host() { return address().isEmpty() || address().contains(",") ? "localhost" : address(); }

    // Sessions. Each has a screen of its own, and all of them share everything else.

    @Override Computer computer() { return this; }

    Console first() { return console; }

    /** A new monitor for it. */
    public Seat monitor() {
        Seat seat = new Seat() {
            @Override Computer computer() { return Computer.this; }
        };
        monitors.add(seat);
        return seat;
    }

    /** Takes a monitor away. What its session does goes on. */
    public void remove(Seat monitor) { monitors.remove(monitor); }

    /** How many sessions it can have. */
    public int ttys() { return ttys; }

    /** Changes how many sessions it can have. Monitors with one that is gone show the first. */
    public void ttys(int count) {
        if (count == ttys) return;
        ttys = count;
        seats().filter(seat -> seat.tty() > count).forEach(seat -> seat.show(1));
        for (Console gone : List.copyOf(more.tailMap(count + 1).values())) {
            close(gone);
            more.remove(gone.number);
        }
    }

    private Stream<Seat> seats() { return Stream.concat(Stream.of(this), monitors.stream()); }

    /** Whether a session was used since the computer started. */
    boolean used(int tty) { return tty == 1 || more.containsKey(tty); }

    /** A session, which starts if it was not used yet. */
    Console tty(int number) {
        if (number == 1) return console;
        Console found = more.get(number);
        if (found == null) {
            found = new Console(this, null, number, console.columns(), console.rows());
            more.put(number, found);
            if (on) open(found);
        }
        return found;
    }

    /** Shows another session on the monitor where someone types, or on all that show this one if nobody does. */
    void show(Console from, int number) {
        if (from.typist() != null) from.typist().show(number);
        else seats().filter(seat -> seat.tty() == from.number).toList().forEach(seat -> seat.show(number));
    }

    private void open(Console session) {
        session.reset(null);
        try {
            welcome(session, "tty" + session.number);
            session.print("tty" + session.number + "\n");
            if (own == null && system == null) session.print(NOTHING);
            else {
                greet(session, own != null ? GREETING : Lodestar.GREETING);
                session.open(null);
            }
        } catch (ShellError e) {
            session.print(e.getMessage() + "\n");
        }
    }

    /** Gives a new console its shell. */
    void welcome(Console console, String title) throws ShellError {
        Shell shell = add(console, null, title, User.OWNER);
        console.reset(shell);
        shell.folder = startFolder();
    }

    void greet(Console console, String greeting) throws ShellError { if (kind(greeting) == Volume.Kind.FILE) console.print(read(greeting).stripTrailing() + "\n"); }

    /** Ends a session and all it runs. */
    private void close(Console session) {
        if (!on) return;
        stopJobs(session, null);
        drop(session.shell());
    }

    /** A number that no screen had before. */
    long nextVersion() { return ++versions; }

    private void redraw() {
        console.changed();
        more.values().forEach(Console::changed);
    }

    public void start() {
        String from = wanted;
        on = true;
        reset();
        shells.add(new Shell(this, console, null, 1, "shell", User.OWNER));
        console.reset(shells.getFirst());
        try {
            if (own == null) start(from);
            else {
                begin(BOOT, GREETING);
                console.open(null);
            }
        } catch (ShellError e) {
            console.print(e.getMessage() + "\n");
        }
        // Only sessions that someone sees start again.
        more.values().removeIf(session -> seats().noneMatch(seat -> seat.tty() == session.number));
        more.values().forEach(this::open);
    }

    /** Shows the greeting and runs the script, where they exist. */
    private void begin(String script, String greeting) throws ShellError {
        greet(console, greeting);
        if (kind(script) == Volume.Kind.FILE) console.shell().script(console.shell().read(script), List.of("/" + script), Shell.Io.SCREEN);
    }

    /** Starts the system on this drive, or on the first that has one. Install disks come last. */
    private void start(String from) throws ShellError {
        List<Disk> able = new ArrayList<>(disks());
        able.removeIf(disk -> !Lodestar.starts(disk));
        able.sort(Comparator.comparing(Lodestar::installer));
        Drive chosen = from == null ? null : named().get(from);
        system = chosen != null && able.contains(chosen.disk()) ? chosen.disk() : able.isEmpty() ? null : able.getFirst();
        root = system == null ? null : system.volume();
        moved.clear();
        mount();
        if (system == null) {
            firmware();
            return;
        }
        Shell shell = console.shell();
        shell.read(Lodestar.FILE);
        boolean installer = Lodestar.installer(system);
        if (!installer) {
            Lodestar.update(system);
            tidy();
            log.start();
            serve();
        }
        String settings = settings();
        shell.folder = installer ? "" : startFolder();
        try {
            begin(shell.resolve(Lodestar.setting(settings, "startup", "/" + Lodestar.STARTUP)), shell.resolve(Lodestar.setting(settings, "greeting", "/" + Lodestar.GREETING)));
        } catch (ShellError e) {
            shell.fail(e);
        }
        console.open(null);
    }

    /** Where whoever logs in starts, unless they have their own folder. */
    String startFolder() {
        String folder = Lodestar.setting(settings(), "folder", "/").replaceAll("^/+|/+$", "");
        return kind(folder) == Volume.Kind.FOLDER ? folder : "";
    }

    /** What stands in the boot settings. */
    String settings() {
        try {
            return kind(Lodestar.SETTINGS) == Volume.Kind.FILE ? read(Lodestar.SETTINGS) : "";
        } catch (ShellError e) {
            return "";
        }
    }

    /** Throws away temporary files, and writes down what it found. A full disk is no reason not to start. */
    private void tidy() {
        try {
            if (root.kind(Lodestar.TEMPORARY) == Volume.Kind.FOLDER) for (String name : List.copyOf(root.list(Lodestar.TEMPORARY))) root.remove(Lodestar.TEMPORARY + "/" + name);
            if (root.kind(Lodestar.FOUND.substring(0, Lodestar.FOUND.lastIndexOf('/'))) == Volume.Kind.FOLDER) root.write(Lodestar.FOUND, inventory());
        } catch (ShellError e) {
            console.print(e.getMessage() + "\n");
        }
    }

    /** What the firmware finds. */
    private String inventory() {
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "%-9s %d steps a tick\n%-9s %d bytes\n", "cpu", stepsPerTick, "memory", memory));
        named().forEach((name, drive) -> out.append(String.format(Locale.ROOT, "%-9s %-17s %s\n", name, drive.title(), drive.state())));
        return out.toString();
    }

    /** Says what is there, when there is nothing to start from. */
    private void firmware() {
        console.print("FIRMWARE\n\n" + inventory() + "\n" + NOTHING);
    }

    /** Stops at once, as in a power cut. */
    public void stop() {
        reset();
        console.reset(null);
        more.values().forEach(session -> session.reset(null));
        on = false;
    }

    /** Ends what it was doing and stores everything, before someone switches it off. */
    public void shutDown() {
        if (!on) return;
        log.add(Log.OFF);
        log.save();
        disks().forEach(Disk::settle);
        stop();
    }

    private void reset() {
        shells.clear();
        services.clear();
        inbox.clear();
        wire.reset();
        net.reset();
        subnets = rules = chosen = null;
        log.forget();
        devices.forget();
        taps.clear();
        wanted = null;
        restart = false;
        uptime = 0;
    }

    /** @param from the name of a drive to start from, or null */
    void restart(String from) {
        wanted = from;
        restart = true;
    }

    long uptime() { return uptime; }

    long time() { return time; }

    /** Day and time, as in "Day 3 14:05". */
    String clock() { return clock(time); }

    /** The same for this many ticks since the first morning. */
    public static String clock(long time) {
        long now = time + MORNING, minutes = Math.floorMod(now, DAY) * (long) MINUTES / DAY;
        return String.format(Locale.ROOT, "Day %d %02d:%02d", Math.floorDiv(now, DAY) + 1, minutes / 60, minutes % 60);
    }

    /** Takes a frame from the network. */
    public void heard(Frame frame) { heard(net.ports().getFirst(), frame); }

    /** @param port where it came in */
    public void heard(String port, Frame frame) {
        if (!on) return;
        net.meet(port, frame.from());
        if (frame.topic().equals(Frame.STATE)) devices.heard(frame);
        else if (frame.topic().equals(Frame.PIN)) devices.plugged(frame);
        else if (frame.topic().equals(Frame.SET)) overheard(frame);
        else if (Net.TOPICS.contains(frame.topic())) net.heard(port, frame);
        else if (Wire.TOPICS.contains(frame.topic()) && !frame.from().equals(address()) && inbox.size() < MAX_INBOX) inbox.add(frame);
    }

    /** Hears an order that is for another machine, if someone listens. */
    public void overheard(Frame frame) { if (on && frame.topic().equals(Frame.SET)) taps.forEach(tap -> tap.accept(frame)); }

    /** Those who listen to what goes past on the wires. */
    final List<Consumer<Frame>> taps = new ArrayList<>();

    // Work.

    public void tick() {
        used = 0;
        time++;
        if (!on) return;
        uptime++;
        devices.tick();
        if (uptime % TICKS == 1) network();
        net.tick();
        for (Disk disk : disks()) disk.tick();
        if (restart) {
            log.add(Log.RESTARTING);
            log.save();
            start();
        }
        for (Frame frame = inbox.poll(); frame != null; frame = inbox.poll()) wire.heard(frame);
        shells.forEach(Shell::wake);
        budget = stepsPerTick;
        boolean worked = true;
        // Each shell gets a step in turn. Those that start on the way join in.
        while (worked && budget > 0 && !restart) {
            worked = false;
            for (int i = 0; i < shells.size() && budget > 0 && !restart; i++) {
                Shell shell = shells.get(i);
                if (!shell.ready()) continue;
                int before = budget--;
                shell.step();
                shell.taken += before - budget;
                worked = true;
            }
        }
        used = Math.clamp(1 - (double) budget / Math.max(1, stepsPerTick), 0, 1);
        for (Shell shell : shells) shell.used((double) shell.taken / Math.max(1, stepsPerTick));
        wire.tick();
        for (Shell shell : List.copyOf(shells)) if (shell.idle() && !shell.waits()) end(shell);
        log.tick();
    }

    private void end(Shell shell) {
        shells.remove(shell);
        if (shell.announced) shell.console.print("[" + shell.id + "] " + (shell.status == 0 ? "done" : "ended with " + shell.status) + "  " + shell.title + "\n");
        if (services.get(shell.title) == shell) log.add(shell.title + (shell.status == 0 ? ": ended" : ": ended with " + shell.status));
    }

    void spend(int steps) { budget -= steps; }

    void spendLetters(int letters) { budget -= letters / LETTERS_PER_STEP; }

    // What runs.

    List<Shell> shells() { return shells; }

    /** Letters that all scripts hold in variables. */
    int held() { return shells.stream().mapToInt(Shell::held).sum(); }

    private int free() {
        int id = 1;
        for (boolean taken = true; taken; ) {
            int wanted = id;
            taken = shells.stream().anyMatch(shell -> shell.id == wanted);
            if (taken) id++;
        }
        return id;
    }

    private Shell add(Console console, Consumer<String> sink, String title, User user) throws ShellError {
        if (shells.size() >= MAX_SHELLS + more.size()) throw new ShellError("too much is running already");
        Shell shell = new Shell(this, console, sink, free(), title, user);
        shells.add(shell);
        return shell;
    }

    /** A shell that does something in the background and knows what this one knows. */
    Shell job(Shell from, String text) throws ShellError {
        if (held() + from.held() > memory) throw new ShellError("out of memory");
        Shell shell = add(from.console, from.sink, text, from.user);
        shell.copy(from);
        return shell;
    }

    /** A shell for someone on another computer. @param console their screen, or null if they only want the output */
    Shell visit(Console console, Consumer<String> sink, String title, User user) throws ShellError { return add(console, sink, title, user); }

    /** Gives a console a new shell. */
    Shell replace(Shell old, Console console, User user) {
        Shell shell = new Shell(this, console, null, old.id, old.title, user);
        shells.set(shells.indexOf(old), shell);
        old.stop(0);
        return shell;
    }

    /** Stops everything on a screen but the shell itself. @param user whose, or null for everyone's */
    void stopJobs(Console console, User user) { for (Shell shell : List.copyOf(shells)) if (shell.console == console && shell != console.shell() && (user == null || shell.user.equals(user))) drop(shell); }

    /** Stops a shell for good, without a word. */
    void drop(Shell shell) {
        shell.stop(143);
        shells.remove(shell);
    }

    // Services. Each is a script in /etc/service, and one that ends in .off waits until someone starts it.

    private void serve() {
        if (kind(Lodestar.SERVICES) != Volume.Kind.FOLDER) return;
        for (String name : list(Lodestar.SERVICES)) {
            if (name.startsWith(".") || name.endsWith(Lodestar.DISABLED) || kind(Lodestar.SERVICES + "/" + name) != Volume.Kind.FILE) continue;
            try {
                serve(name);
            } catch (ShellError e) {
                log.add(name + ": " + e.getMessage());
            }
        }
    }

    boolean serving(String name) { return services.containsKey(name) && shells.contains(services.get(name)); }

    /** The file of a service, or null. */
    String service(String name) {
        String path = Lodestar.SERVICES + "/" + name;
        return kind(path) == Volume.Kind.FILE ? path : kind(path + Lodestar.DISABLED) == Volume.Kind.FILE ? path + Lodestar.DISABLED : null;
    }

    void serve(String name) throws ShellError {
        String path = service(name);
        if (path == null) throw new ShellError(name + ": no such service");
        if (serving(name)) throw new ShellError(name + ": is running already");
        String text = read(path);
        StringBuilder line = new StringBuilder();
        Shell shell = add(null, output -> {
            line.append(output);
            for (int end = line.indexOf("\n"); end >= 0; end = line.indexOf("\n")) {
                log.add(name + ": " + line.substring(0, end));
                line.delete(0, end + 1);
            }
        }, name, User.OWNER);
        services.put(name, shell);
        try {
            shell.script(text, List.of("/" + path), Shell.Io.SCREEN);
        } catch (ShellError e) {
            shells.remove(shell);
            shell.status = 1;
            throw e;
        }
    }

    /** Runs a line of a script for someone who knows the password. It runs in the background while the screen asks for that. */
    public void order(String text) {
        if (!on) return;
        if (simple() || console.user() != null) {
            type(text);
            return;
        }
        try {
            Shell shell = add(null, output -> {}, "order", User.OWNER);
            shell.script(text, List.of("order"), Shell.Io.SCREEN);
        } catch (ShellError e) {
            log.add("order: " + e.getMessage());
        }
    }

    // Files.

    private record Place(Volume volume, String path) {}

    private Place place(String path) {
        int slash = path.indexOf('/');
        String top = slash < 0 ? path : path.substring(0, slash), rest = slash < 0 ? "" : path.substring(slash + 1);
        if (top.equals(DEV)) return new Place(devices, rest);
        if (!top.equals(MEDIA)) return new Place(root == null ? new Files(0) : root, path);
        Disk disk = mounts.get(rest.contains("/") ? rest.substring(0, rest.indexOf('/')) : rest);
        return disk == null ? new Place(media, rest) : new Place(disk.volume(), rest.contains("/") ? rest.substring(rest.indexOf('/') + 1) : "");
    }

    Volume.Kind kind(String path) {
        Place place = place(path);
        return place.volume.kind(place.path);
    }

    List<String> list(String path) {
        Place place = place(path);
        TreeSet<String> names = new TreeSet<>(place.volume.list(place.path));
        if (path.isEmpty()) names.addAll(List.of(DEV, MEDIA));
        return List.copyOf(names);
    }

    String read(String path) throws ShellError {
        Place place = place(path);
        String text = place.volume.read(place.path);
        spendLetters(text.length());
        return text;
    }

    /** What can be saved of a scratched file. */
    String recover(String path) throws ShellError {
        Place place = place(path);
        String text = place.volume.recover(place.path);
        spendLetters(text.length());
        return text;
    }

    /** Ticks that reading or writing this many letters takes. */
    int delay(String path, int letters) { return place(path).volume.delay(letters); }

    /** Ticks that recovering this many letters takes. */
    int patience(String path, int letters) { return place(path).volume.patience(letters); }

    int size(String path) throws ShellError {
        Place place = place(path);
        return place.volume.size(place.path);
    }

    void write(String path, String text) throws ShellError {
        Place place = place(path);
        if (place.path.isEmpty()) throw new ShellError("/" + path + ": is a folder");
        place.volume.write(place.path, text);
        spendLetters(text.length());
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

    int ownUsed() { return own.used(); }

    int ownSize() { return own.capacity; }
}
