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

    private final Consumer<Frame> network;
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

    void tick() { devices.values().removeIf(d -> ++d.silent > SILENCE); }

    void forget() {
        devices.clear();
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

    /** Machines on the network, without the drives. */
    Collection<String> machines() { return devices.keySet(); }

    String describe(String name) { return programmers.containsKey(name) ? "programmer" : drives.containsKey(name) ? drives.get(name).title() : devices.containsKey(name) ? devices.get(name).kind : "null"; }

    @Override
    public Kind kind(String path) { return path.isEmpty() ? Kind.FOLDER : path.equals("null") || programmers.containsKey(path) || drives.containsKey(path) || devices.containsKey(path) ? Kind.FILE : null; }

    @Override
    public Collection<String> list(String folder) {
        TreeSet<String> all = new TreeSet<>(devices.keySet());
        all.addAll(programmers.keySet());
        all.addAll(drives.keySet());
        all.add("null");
        return all;
    }

    @Override
    public String read(String path) throws ShellError {
        if (programmers.containsKey(path)) return Flasher.read(programmers.get(path));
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
        Device device = device(path);
        network.accept(new Frame(self, device.address, Frame.SET, text.strip()));
    }

    private Device device(String path) throws ShellError {
        Device device = devices.get(path);
        if (device == null) throw new ShellError("/dev/" + path + ": no such device");
        return device;
    }

    @Override
    public void makeFolder(String path) throws ShellError { throw new ShellError("/dev is read-only"); }

    @Override
    public void remove(String path) throws ShellError { throw new ShellError("/dev is read-only"); }
}
