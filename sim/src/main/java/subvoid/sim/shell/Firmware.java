package subvoid.sim.shell;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Everything that a microcontroller remembers.
 *
 * @param files text by path, where folders map to null. The script is one of them
 * @param locked whether nobody can read it
 */
public record Firmware(Map<String, String> files, boolean locked) {
    public static final Firmware BLANK = new Firmware(Map.of(), false);

    public Firmware {
        files = Collections.unmodifiableMap(new HashMap<>(files));
    }

    public static Firmware of(String script, boolean locked) { return new Firmware(Map.of(Computer.BOOT, script), locked); }

    /** What it runs, or nothing. */
    public String script() { return files.getOrDefault(Computer.BOOT, null) == null ? "" : files.get(Computer.BOOT); }

    public boolean blank() { return files.isEmpty(); }

    /** Letters in all its files. */
    public int letters() { return files.values().stream().mapToInt(text -> text == null ? 0 : text.length()).sum(); }
}
