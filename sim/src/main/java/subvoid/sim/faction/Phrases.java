package subvoid.sim.faction;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a text with choices into one of the many that it can be. {@code [one|two]} becomes one or the other. {@code {3-9}} becomes a number, and {@code {x=3-9}} one that {@code {x}} repeats
 * later. {@code {x=one|two}} does the same with words. {@code {t}} is a time
 * before now, {@code {later}} one after it, and {@code {h4}} four random digits, another one each time.
 */
final class Phrases {
    private static final Pattern CHOICE = Pattern.compile("\\[([^\\[\\]]*)]"), BLANK = Pattern.compile("\\{([^{}]+)}"), RANGE = Pattern.compile("(\\d+)-(\\d+)");

    /** The blank that has the time when the text is written, as in 08:15. Without it, times can be anything. */
    static final String NOW = "now";
    private static final int DAY = 24 * 60, SHORTLY = 8, LONG_AGO = 300;

    private Phrases() {}

    /**
     * @param known what some blanks mean. New ones are added to it
     * @param other looks up those that are not in there, and returns null if it does not know one either
     */
    static String fill(String text, Map<String, String> known, Function<String, String> other, Random random) {
        String chosen = text;
        for (Matcher choice = CHOICE.matcher(chosen); choice.find(); choice = CHOICE.matcher(chosen))
            chosen = choice.replaceFirst(found -> { String[] all = found.group(1).split("\\|", -1); return Matcher.quoteReplacement(all[random.nextInt(all.length)]); });
        return BLANK.matcher(chosen).replaceAll(found -> Matcher.quoteReplacement(blank(found.group(1), known, other, random)));
    }

    private static String blank(String name, Map<String, String> known, Function<String, String> other, Random random) {
        int is = name.indexOf('=');
        if (is > 0) {
            String value = value(name.substring(is + 1), random);
            known.put(name.substring(0, is), value);
            return value;
        }
        if (known.containsKey(name)) return known.get(name);
        if (name.equals("t") || name.equals("later")) return time(known.get(NOW), name.equals("t"), random);
        if (name.equals("h4")) return String.format(Locale.ROOT, "%04X", random.nextInt(65_536));
        if (RANGE.matcher(name).matches()) return value(name, random);
        String found = other.apply(name);
        if (found == null) throw new IllegalArgumentException("Nothing says what {" + name + "} is");
        return found;
    }

    private static String time(String now, boolean past, Random random) {
        int minutes = now == null ? random.nextInt(DAY) : Integer.parseInt(now.substring(0, 2)) * 60 + Integer.parseInt(now.substring(3)) + (past ? -1 : 1) * (SHORTLY + random.nextInt(LONG_AGO));
        return String.format(Locale.ROOT, "%02d:%02d", Math.floorMod(minutes, DAY) / 60, Math.floorMod(minutes, DAY) % 60);
    }

    private static String value(String from, Random random) {
        Matcher range = RANGE.matcher(from);
        if (range.matches()) {
            int low = Integer.parseInt(range.group(1)), high = Integer.parseInt(range.group(2));
            return String.valueOf(low + random.nextInt(high - low + 1));
        }
        return Seeds.pick(List.of(from.split("\\|")), random);
    }

    /** Breaks lines that are longer than this. Lines that start with spaces are tables, and stay. */
    static String wrap(String text, int width) {
        StringBuilder out = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            if (!out.isEmpty()) out.append('\n');
            int used = 0;
            if (line.startsWith("  ")) {
                out.append(line);
                continue;
            }
            for (String word : line.split(" ")) {
                if (used > 0 && used + 1 + word.length() > width) {
                    out.append('\n');
                    used = 0;
                } else if (used > 0) {
                    out.append(' ');
                    used++;
                }
                out.append(word);
                used += word.length();
            }
        }
        return out.toString();
    }
}
