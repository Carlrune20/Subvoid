package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;
import subvoid.sim.hardware.Part;
import subvoid.sim.hardware.Socket;

/** Something that stores files: a drive inside a computer, or a disk that people carry around. Each kind fails in its own way. */
public final class Disk {
    public enum Kind {
        /** Slowest of all, holds the most, and nothing hurts it. For backups. */
        TAPE("magnetic tape", "tape", Socket.MEDIA, 262_144, 32, 5, 0, Part.TAPE_DRIVE),
        /** Holds a lot for a drive. Blasts and pulses damage parts of it. */
        HDD("hard disk", "disk", Socket.SATA, 131_072, 1024, 0, 4),
        /** Fast, but a pulse damages it, and so does a power cut while it still has files to store. */
        SSD("solid state disk", "disk", Socket.SATA, 65_536, 8192, 0, 2),
        /** Flash memory in a stick. Corrects its own errors, so nothing here damages it. */
        FLASH("flash drive", "flash", Socket.USB, 32_768, 1024, 0, 0),
        /** Fastest of all. Nothing damages it, but it makes the computer warm. */
        NVME("NVMe drive", "nvme", Socket.M2, 98_304, 32_768, 0, 8),
        /** Tiny and very slow. A pulse wipes parts of it. */
        FLOPPY("floppy disk", "floppy", Socket.MEDIA, 4096, 64, 2, 0, Part.FLOPPY_DRIVE),
        /** Each file on it is written once. Pulses do nothing, but a blast scratches it. */
        CD("CD", "cd", Socket.MEDIA, 49_152, 256, 1, 0, Part.CD_DRIVE, Part.BLURAY_DRIVE),
        /** Like a CD, with room for a whole archive. */
        BLURAY("Blu-ray disk", "bluray", Socket.MEDIA, 196_608, 1024, 1, 0, Part.BLURAY_DRIVE);

        public final String title;
        /** Where it is mounted if it has no label. */
        final String folder;
        public final Socket socket;
        public final int capacity;
        /** Letters it reads or writes each tick. */
        public final int speed;
        /** Ticks it takes to find a file. */
        final int seek;
        public final int watts;
        private final List<Part> drives;

        Kind(String title, String folder, Socket socket, int capacity, int speed, int seek, int watts, Part... drives) {
            this.title = title;
            this.folder = folder;
            this.socket = socket;
            this.capacity = capacity;
            this.speed = speed;
            this.seek = seek;
            this.watts = watts;
            this.drives = List.of(drives);
        }

        /** Whether a computer can keep its system on it. The others only start an installer. */
        public boolean fixed() { return socket == Socket.SATA || socket == Socket.M2; }

        /** Whether this drive takes it. */
        public boolean fits(Part drive) { return drives.contains(drive); }

        /** The drive made for it, or null if it needs none. */
        public Part drive() { return drives.isEmpty() ? null : drives.getFirst(); }

        /** Whether what is written stays for good. */
        public boolean once() { return this == CD || this == BLURAY; }

        /** Whether it can have scratches. */
        public boolean scratches() { return once() || this == FLOPPY; }
    }

    /** Stands where letters were lost. */
    public static final char LOST = '\u2592';
    private static final int SECTOR = 32, SETTLE_TICKS = 60, ALL = 100;
    /** How many of 100 scratched places can still be saved, how much longer that takes, and how much a blast scratches. */
    private static final int SAVED = 70, PATIENCE = 20, BLAST_SCRATCHES = 40;
    /** What a label or the name of a computer looks like. */
    public static final String NAME = "[A-Za-z0-9_-]{1,24}";

    public final Kind kind;
    private final Store files;
    /** Files written so recently that a solid state disk still holds them in its cache, with ticks left. */
    private final Map<String, Integer> unsettled = new HashMap<>();
    private Runnable onChange = () -> {};
    private String label = "";
    private boolean locked;
    /** How many of 100 places on it are scratched. */
    private int scratches;

    private final class Store extends Files {
        Store(int capacity) { super(capacity); }

        /** Whether nothing stands in the way of a change. */
        private void change(String path, boolean existing) throws ShellError {
            if (locked) throw new ShellError("the disk is write-protected");
            if (existing && Disk.this.kind.once()) throw new ShellError(path + ": is written for good");
        }

        @Override
        public String read(String path) throws ShellError {
            String text = super.read(path);
            for (int at = 0; at < text.length(); at += SECTOR) if (scratched(path, at)) throw new ShellError(path + ": is scratched. Try recover");
            return text;
        }

        @Override
        public String recover(String path) throws ShellError {
            StringBuilder text = new StringBuilder(super.read(path));
            for (int at = 0; at < text.length(); at += SECTOR) if (scratched(path, at) && luck(path, at, 1) >= SAVED) blank(text, at, SECTOR);
            return text.toString();
        }

        @Override
        public int size(String path) throws ShellError { return super.read(path).length(); }

        @Override
        public void write(String path, String text) throws ShellError {
            change(path, kind(path) != null);
            super.write(path, text);
            unsettled.put(path, SETTLE_TICKS);
            onChange.run();
        }

        @Override
        public void makeFolder(String path) throws ShellError {
            change(path, false);
            super.makeFolder(path);
            onChange.run();
        }

        @Override
        public void remove(String path) throws ShellError {
            change(path, true);
            super.remove(path);
            unsettled.keySet().removeIf(p -> kind(p) == null);
            onChange.run();
        }

        @Override
        public int delay(int letters) { return Disk.this.kind.seek + letters / Disk.this.kind.speed; }

        @Override
        public int patience(int letters) { return PATIENCE + letters * PATIENCE / Disk.this.kind.speed; }
    }

    /** @param contents text by path, where folders have no text */
    public Disk(Kind kind, Map<String, String> contents) {
        this.kind = kind;
        files = new Store(kind.capacity);
        files.entries().putAll(contents);
    }

    public void onChange(Runnable listener) { onChange = listener; }

    /** Text by path, where folders map to null. */
    public Map<String, String> contents() { return new LinkedHashMap<>(files.entries()); }

    /** Puts files on it, whatever its limits, with the folders they are in. */
    public void fill(Map<String, String> contents) {
        contents.forEach((path, text) -> {
            for (int slash = path.indexOf('/'); slash >= 0; slash = path.indexOf('/', slash + 1)) files.entries().putIfAbsent(path.substring(0, slash), null);
            files.entries().put(path, text);
        });
        onChange.run();
    }

    /** Puts these files in place of everything on it. */
    void replace(Map<String, String> contents) {
        files.entries().clear();
        fill(contents);
    }

    public boolean blank() { return files.entries().isEmpty(); }

    /** Erases everything on it but its label. */
    void format() throws ShellError {
        if (locked) throw new ShellError("the disk is write-protected");
        if (kind.once() && !blank()) throw new ShellError("a " + kind.title + " is written for good");
        files.entries().clear();
        unsettled.clear();
        onChange.run();
    }

    /** What people wrote on it, or nothing. */
    public String label() { return label; }

    public void label(String label) {
        this.label = label;
        onChange.run();
    }

    /** Whether its tab protects it from changes. */
    public boolean locked() { return locked; }

    public void locked(boolean locked) { this.locked = locked; }

    public int scratches() { return scratches; }

    /** Scratches it, if it is a kind that can be. */
    public void scratch(int amount) {
        if (!kind.scratches() || amount <= 0) return;
        scratches = Math.min(scratches + amount, ALL);
        onChange.run();
    }

    /** The same place on a disk always has the same luck, so trying again does not help. */
    private static int luck(String path, int at, int turn) { return Math.floorMod((path.hashCode() * 31 + at / SECTOR + turn * 7919) * 0x9E3779B1 >>> 8, ALL); }

    private boolean scratched(String path, int at) { return scratches > 0 && luck(path, at, 0) < scratches; }

    Volume volume() { return files; }

    int used() { return files.used(); }

    void tick() { unsettled.entrySet().removeIf(e -> e.setValue(e.getValue() - 1) <= 1); }

    /** Finishes storing everything, so a power cut can do no harm. */
    public void settle() { unsettled.clear(); }

    public void powerLost(RandomGenerator random) {
        if (kind == Kind.SSD) for (String path : List.copyOf(unsettled.keySet())) damage(path, random.nextInt(Math.max(files.entries().get(path).length(), 1)), Integer.MAX_VALUE);
        unsettled.clear();
    }

    /** @param strength 0 for nothing, 1 for a blast right next to it */
    public void shock(double strength, RandomGenerator random) {
        if (kind == Kind.HDD) scatter(strength, random);
        if (kind.once()) scratch((int) Math.ceil(strength * BLAST_SCRATCHES));
    }

    /** An electromagnetic pulse. Strength works as for {@link #shock}. */
    public void pulse(double strength, RandomGenerator random) { if (kind == Kind.HDD || kind == Kind.SSD || kind == Kind.FLOPPY) scatter(strength, random); }

    /** Loses up to half of all sectors, picked at random, and always at least one. */
    private void scatter(double strength, RandomGenerator random) {
        List<Runnable> hits = new ArrayList<>(), missed = new ArrayList<>();
        files.entries().forEach((path, text) -> {
            if (text == null) return;
            for (int at = 0; at < text.length(); at += SECTOR) {
                int from = at;
                (random.nextDouble() < strength / 2 ? hits : missed).add(() -> damage(path, from, SECTOR));
            }
        });
        if (hits.isEmpty() && !missed.isEmpty() && strength > 0) hits.add(missed.get(random.nextInt(missed.size())));
        hits.forEach(Runnable::run);
    }

    private void damage(String path, int from, int length) {
        String text = files.entries().get(path);
        StringBuilder out = new StringBuilder(text);
        blank(out, from, length);
        files.entries().put(path, out.toString());
        onChange.run();
    }

    /** Loses letters. Line breaks survive, so what is left stays readable. */
    private static void blank(StringBuilder text, int from, int length) {
        int to = (int) Math.min((long) from + length, text.length());
        for (int i = from; i < to; i++) if (text.charAt(i) != '\n') text.setCharAt(i, LOST);
    }
}
