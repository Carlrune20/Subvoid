package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/** A removable disk. Each kind fails in its own way. */
public final class Disk {
    public enum Kind {
        /** Cheap and slow, holds a lot, and shrugs off electromagnetic pulses. */
        TAPE(262_144, 32),
        /** Shocks and blasts damage parts of it. A pulse wipes parts of it too. */
        HDD(131_072, 1024),
        /** Fast, but whatever was not yet stored is damaged when the power fails. */
        SSD(65_536, 8192),
        /** Small and dear. Corrects its own errors, so nothing here damages it. */
        FLASH(16_384, 2048);

        public final int capacity;
        /** Letters it reads or writes each tick. */
        public final int speed;

        Kind(int capacity, int speed) {
            this.capacity = capacity;
            this.speed = speed;
        }
    }

    /** Stands where letters were lost. */
    public static final char LOST = '\u2592';
    private static final int SECTOR = 32, SETTLE_TICKS = 60;

    public final Kind kind;
    private final Store files;
    /** Files written so recently that a solid state disk still holds them in its cache, with ticks left. */
    private final Map<String, Integer> unsettled = new HashMap<>();
    private Runnable onChange = () -> {};

    private final class Store extends Files {
        Store(int capacity) { super(capacity); }

        @Override
        public void write(String path, String text) throws ShellError {
            super.write(path, text);
            unsettled.put(path, SETTLE_TICKS);
            onChange.run();
        }

        @Override
        public void makeFolder(String path) throws ShellError {
            super.makeFolder(path);
            onChange.run();
        }

        @Override
        public void remove(String path) throws ShellError {
            super.remove(path);
            unsettled.keySet().removeIf(p -> kind(p) == null);
            onChange.run();
        }

        @Override
        public int delay(int letters) { return letters / Disk.this.kind.speed; }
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

    /** Puts files on it, whatever its limits. */
    public void fill(Map<String, String> contents) {
        files.entries().putAll(contents);
        onChange.run();
    }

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
    public void shock(double strength, RandomGenerator random) { if (kind == Kind.HDD) scatter(strength, random); }

    /** An electromagnetic pulse. Strength works as for {@link #shock}. */
    public void pulse(double strength, RandomGenerator random) { if (kind == Kind.HDD || kind == Kind.SSD) scatter(strength, random); }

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
        int to = (int) Math.min((long) from + length, text.length());
        StringBuilder out = new StringBuilder(text);
        // Line breaks survive, so what is left stays readable.
        for (int i = from; i < to; i++) if (out.charAt(i) != '\n') out.setCharAt(i, LOST);
        files.entries().put(path, out.toString());
        onChange.run();
    }
}
