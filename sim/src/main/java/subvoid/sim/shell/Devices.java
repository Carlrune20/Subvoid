package subvoid.sim.shell;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import subvoid.api.Frame;

/** Machines on the data network and the computer's own drives, as files. Reading one gives its last report, and writing to one tells it what to do. */
final class Devices implements Volume {
    /** Machines report every second. One that misses three reports is gone. */
    private static final int SILENCE = 70;

    private static final class Device {
        final String address, kind;
        String value;
        int silent;

        Device(String address, String kind) {
            this.address = address;
            this.kind = kind;
        }
    }

    /** One pin of a data switch, and what is plugged into it. */
    private static final class Pin {
        final String box, number;
        String address;
        int silent;

        Pin(String box, String number) {
            this.box = box;
            this.number = number;
        }
    }

    private final Consumer<Frame> network;
    /** Pins in use, by the name of their switch, a dot, their face, a dot and their number. */
    private final TreeMap<String, Pin> pins = new TreeMap<>();
    private final TreeMap<String, Device> devices = new TreeMap<>();
    private final Map<String, String> names = new HashMap<>();
    /** Sockets for microcontrollers, by name. */
    private final TreeMap<String, Programmer> programmers = new TreeMap<>();
    /** Drives of the computer itself, by name. */
    private Map<String, Drive> drives = Map.of();
    String self = "";

    Devices(Consumer<Frame> network) { this.network = network; }

    void heard(Frame frame) {
        String[] report = frame.body().split(" ", 2);
        if (report.length != 2) return;
        String name = names.computeIfAbsent(frame.from(), from -> {
            // Named machines go by their name. The others are numbered in the order they are heard.
            if (!from.contains(",")) return from.replace('/', '_');
            int number = 0;
            while (names.containsValue(report[0] + number)) number++;
            return report[0] + number;
        });
        Device device = devices.computeIfAbsent(name, n -> new Device(frame.from(), report[0]));
        device.value = report[1];
        device.silent = 0;
    }

    /** Hears what is plugged into a data switch. */
    void plugged(Frame frame) {
        String[] report = frame.body().split(" ", 2);
        String box = names.get(frame.from());
        if (report.length != 2 || box == null) return;
        Pin pin = pins.computeIfAbsent(box + "." + report[0], name -> new Pin(frame.from(), report[0]));
        pin.address = report[1];
        pin.silent = 0;
    }

    void tick() {
        devices.values().removeIf(d -> ++d.silent > SILENCE);
        pins.values().removeIf(p -> ++p.silent > SILENCE);
    }

    /** Pins of data switches with something in them. */
    Collection<String> pins() { return pins.keySet(); }

    /** What a pin leads to, by the name that this computer has for it. */
    private String target(Pin pin) { return names.getOrDefault(pin.address, pin.address); }

    void forget() {
        devices.clear();
        pins.clear();
        names.clear();
    }

    void drives(Map<String, Drive> drives) { this.drives = drives; }

    Map<String, Drive> drives() { return drives; }

    void programmers(List<Programmer> found) {
        programmers.clear();
        for (Programmer programmer : found) programmers.put("prog" + programmers.size(), programmer);
    }

    TreeMap<String, Programmer> programmers() { return programmers; }

    /** The drive that a word means, which may start with /dev/. */
    Drive drive(String name) throws ShellError {
        Drive drive = drives.get(name.startsWith("/dev/") ? name.substring(5) : name);
        if (drive == null) throw new ShellError(name + ": no such drive. Type df for a list");
        return drive;
    }

    /** Where a machine is on the network. A name that nobody reported may still be right. */
    String address(String name) {
        String plain = name.startsWith("/dev/") ? name.substring(5) : name;
        return devices.containsKey(plain) ? devices.get(plain).address : plain;
    }

    /** What this computer calls the machine at an address. */
    String name(String address) { return names.getOrDefault(address, address); }

    /** Machines on the network, without the drives. */
    Collection<String> machines() { return devices.keySet(); }

    String describe(String name) { return programmers.containsKey(name) ? "programmer" : drives.containsKey(name) ? drives.get(name).title() : devices.containsKey(name) ? devices.get(name).kind : pins.containsKey(name) ? target(pins.get(name)) : "null"; }

    @Override
    public Kind kind(String path) { return path.isEmpty() ? Kind.FOLDER : path.equals("null") || programmers.containsKey(path) || drives.containsKey(path) || devices.containsKey(path) || pins.containsKey(path) ? Kind.FILE : null; }

    @Override
    public Collection<String> list(String folder) {
        TreeSet<String> all = new TreeSet<>(devices.keySet());
        all.addAll(pins.keySet());
        all.addAll(programmers.keySet());
        all.addAll(drives.keySet());
        all.add("null");
        return all;
    }

    @Override
    public String read(String path) throws ShellError {
        if (programmers.containsKey(path)) return Flasher.read(programmers.get(path));
        if (!devices.containsKey(path) && pins.containsKey(path)) {
            Device there = devices.get(target(pins.get(path)));
            return (there == null ? "" : there.value) + "\n";
        }
        return path.equals("null") ? "" : (drives.containsKey(path) ? drives.get(path).state() : device(path).value) + "\n";
    }

    @Override
    public void write(String path, String text) throws ShellError {
        if (path.equals("null")) return;
        if (programmers.containsKey(path)) {
            Flasher.write(programmers.get(path), text, false);
            return;
        }
        if (drives.containsKey(path)) throw new ShellError("/dev/" + path + ": is a drive. Its files are in /media");
        if (!devices.containsKey(path) && pins.containsKey(path)) {
            Pin pin = pins.get(path);
            network.accept(new Frame(self, pin.box, Frame.SET, pin.number + " " + text.strip()));
            return;
        }
        Device device = device(path);
        network.accept(new Frame(self, device.address, Frame.SET, text.strip()));
    }

    private Device device(String path) throws ShellError {
        Device device = devices.get(path);
        if (device == null && path.matches(".+\\.[1-6]\\.[1-9]") && devices.containsKey(path.substring(0, path.length() - 4))) throw new ShellError("/dev/" + path + ": nothing is plugged into that pin");
        if (device == null) throw new ShellError("/dev/" + path + ": no such device");
        return device;
    }

    @Override
    public void makeFolder(String path) throws ShellError { throw new ShellError("/dev is read-only"); }

    @Override
    public void remove(String path) throws ShellError { throw new ShellError("/dev is read-only"); }
}
