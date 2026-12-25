package subvoid.sim.shell;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Colors of the screen, and of words on it. A mark in the text says where a color starts. It takes no room on the screen. */
public enum Ink {
    WHITE(0xD8DCD6), GRAY(0x8A8F8A), RED(0xFF5A4F), ORANGE(0xFFA63D), YELLOW(0xF2DE5C), GREEN(0x4BE36B), CYAN(0x57E0E8), BLUE(0x6FA0FF), PURPLE(0xC58BFF);

    /** Marks where the color of the screen comes back. Those of the colors follow it. */
    static final char END = '\uE010';
    private static final Ink[] ALL = values();

    public final int rgb;

    Ink(int rgb) { this.rgb = rgb; }

    private char mark() { return (char) (END + 1 + ordinal()); }

    /** The color with this name, or null. */
    static Ink named(String name) { return Arrays.stream(ALL).filter(ink -> ink.toString().equals(name)).findFirst().orElse(null); }

    static List<String> names() { return Arrays.stream(ALL).map(Ink::toString).toList(); }

    @Override public String toString() { return name().toLowerCase(Locale.ROOT); }

    /** Colors each line of a text by itself, so that commands can pick lines from it. Words that have a color keep it. */
    String paint(String text) { return mark() + text.replace(END, mark()).replace("\n", END + "\n" + mark()) + END; }

    public static boolean marks(char c) { return c >= END && c <= END + ALL.length; }

    /** The color after a mark, where {@code screen} is that of the screen. */
    public static int after(char mark, int screen) { return mark == END ? screen : ALL[mark - END - 1].rgb; }

    /** The last mark in a text, or {@link #END}. */
    static char last(CharSequence text) {
        for (int i = text.length() - 1; i >= 0; i--) if (marks(text.charAt(i))) return text.charAt(i);
        return END;
    }

    /** How many letters can be seen. */
    public static int length(CharSequence text) { return (int) text.chars().filter(c -> !marks((char) c)).count(); }

    /** Text without its colors. */
    public static String plain(String text) { return only(text, false); }

    /** Text with a sign for each mark, for an editor, where every letter needs its place. */
    public static String shown(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toCharArray()) out.append(marks(c) ? '\u00A4' : c);
        return out.toString();
    }

    /** Cuts letters off the start. The others keep their color. */
    public static String skip(String text, int letters) {
        int at = 0;
        for (int left = letters; at < text.length() && left > 0; at++) if (!marks(text.charAt(at))) left--;
        return only(text.substring(0, at), true) + text.substring(at);
    }

    private static String only(String text, boolean marks) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toCharArray()) if (marks(c) == marks) out.append(c);
        return out.toString();
    }
}
