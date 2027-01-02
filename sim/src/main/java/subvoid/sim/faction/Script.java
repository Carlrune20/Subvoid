package subvoid.sim.faction;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Mails that belong together, as they stand in {@code subvoid/mail}:
 *
 * <pre>
 * = name
 * site p plant          p is a site of this kind. Kinds are parted by |. There are also head, self and any
 * cast a systems p      a is someone at p with this duty
 * - 2h-5h a>b | Subject  a writes to b, two to five hours after the last one. @p is everyone at p, and @* the whole group
 * The text, up to the next line like these.
 * </pre>
 *
 * In texts, {@code {a}} is the name of someone and {@code {p}} that of a site. See {@link Phrases} for the rest.
 */
record Script(String name, List<Place> places, List<Role> cast, List<Part> parts) {
    static final String HEAD = "head", SELF = "self", ANY = "any";

    record Place(String name, List<String> kinds) {}

    record Role(String name, Duty duty, String place) {}

    /** @param least ticks after the one before, and most of them */
    record Part(int least, int most, String from, String to, String subject, String text) {}

    private static final Pattern PART = Pattern.compile("- (\\S+) (\\w+)>(@?[\\w*]+) \\| (.+)"), SPAN = Pattern.compile("(\\d+)([mhd]?)");
    /** Ticks in an hour and in a day of the world. */
    static final int HOUR = 1000, DAY = 24_000;

    static List<Script> read(String file) {
        try (InputStream in = Script.class.getResourceAsStream("/subvoid/mail/" + file + ".txt")) {
            return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static List<Script> parse(String text) {
        List<Script> all = new ArrayList<>();
        Matcher head = null;
        StringBuilder body = new StringBuilder();
        for (String line : (text + "\n= end").lines().toList()) {
            boolean next = line.startsWith("= ");
            Matcher part = PART.matcher(line);
            if (next || part.matches()) {
                if (head != null) all.getLast().parts.add(new Part(span(head.group(1), false), span(head.group(1), true), head.group(2), head.group(3), head.group(4), body.toString().strip()));
                head = next ? null : part;
                body.setLength(0);
                if (next) all.add(new Script(line.substring(2), new ArrayList<>(), new ArrayList<>(), new ArrayList<>()));
            } else if (head != null) {
                if (!line.startsWith("# ")) body.append(line).append('\n');
            } else if (!line.isBlank() && !line.startsWith("#")) {
                String[] words = line.split(" ");
                if (words.length == 3 && words[0].equals("site")) all.getLast().places.add(new Place(words[1], List.of(words[2].split("\\|"))));
                else if (words.length == 4 && words[0].equals("cast")) all.getLast().cast.add(new Role(words[1], Duty.of(words[2]), words[3]));
                else throw new IllegalArgumentException("This says nothing: " + line);
            }
        }
        all.removeLast();
        return List.copyOf(all);
    }

    private static int span(String text, boolean most) {
        String[] ends = text.split("-");
        Matcher span = SPAN.matcher(ends[most ? ends.length - 1 : 0]);
        if (!span.matches()) throw new IllegalArgumentException("This is no time: " + text);
        int count = Integer.parseInt(span.group(1));
        return switch (span.group(2)) {
            case "d" -> count * DAY;
            case "h" -> count * HOUR;
            default -> count * HOUR / 60;
        };
    }
}
