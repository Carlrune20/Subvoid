package subvoid.sim;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The numbers that open a lock. They are a line in the script of its microcontroller, such as {@code code 4821}, so whoever reads the chip knows them. */
public final class KeyLock {
    public static final int SHORTEST = 4, LONGEST = 8;
    /** Ticks after a wrong code in which it listens to nobody. Trying every code of four numbers takes hours. */
    public static final int WAIT = 60;
    private static final Pattern LINE = Pattern.compile("(?m)^[ \\t]*code[ \\t]+([0-9]{" + SHORTEST + "," + LONGEST + "})[ \\t]*$");

    /** What came of a code. */
    public enum Answer { RIGHT, WRONG, BUSY }

    private int wait;

    /** The code in a script, or nothing. The first one counts. */
    public static String code(String script) {
        Matcher line = LINE.matcher(script);
        return line.find() ? line.group(1) : "";
    }

    /** The same script with another code. */
    public static String with(String script, String code) {
        Matcher line = LINE.matcher(script);
        if (line.find()) return script.substring(0, line.start(1)) + code + script.substring(line.end(1));
        return script + (script.isEmpty() || script.endsWith("\n") ? "" : "\n") + "code " + code + "\n";
    }

    /** Whether this can be a code. */
    public static boolean valid(String code) { return code.matches("[0-9]{" + SHORTEST + "," + LONGEST + "}"); }

    public void tick() { if (wait > 0) wait--; }

    public boolean busy() { return wait > 0; }

    /** Compares what someone entered with the code. */
    public Answer enter(String entered, String code) {
        if (busy()) return Answer.BUSY;
        if (!code.isEmpty() && code.equals(entered)) return Answer.RIGHT;
        wait = WAIT;
        return Answer.WRONG;
    }
}
