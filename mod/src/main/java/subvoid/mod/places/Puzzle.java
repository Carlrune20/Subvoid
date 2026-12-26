package subvoid.mod.places;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * How people find the codes of a building. All of them are on its computers, between a lot of other files. The stronger the building, the more there is between
 * them and the code:
 *
 * <ol>
 * <li>The computer is open. One line in its files has the code.
 * <li>A note in a locker has the password of the computer. The code changed a few times, and only the last one works.
 * <li>The password is on two notes in two lockers, that of the computer upstairs is in the files of the one downstairs, and the codes are written in halves or backwards.
 * <li>The same, with codes that are written in halves and backwards.
 * </ol>
 */
final class Puzzle {
    static final int EASIEST = 1, HARDEST = 4;
    private static final int CHANGED = 2, PARTS = 3;
    /** Computers and what is behind them. The words are what people have to look for. */
    static final String CAGE = "cage", SAFE = "safe", STORE = "store", VAULT = "vault";
    /** What the site calls a note, before the name of the computer that it is for. */
    static final String NOTE = "note_";

    private static final int DAYS = 28, LETTERS = 22, LISTS = 14, LINES = 11, CHANGES = 3;
    private static final List<String> WORDS = List.of("kestrel", "lantern", "granite", "harbor", "walnut", "copper", "meadow", "falcon", "anchor", "saddle", "winter", "marble", "thistle", "beacon", "cobalt", "juniper", "ferry", "candle", "raven", "timber");
    private static final List<String> EVENTS = List.of("gate closed behind the convoy", "yard clear, nothing on the road", "hall clear", "lamp over the racks flickers again", "truck %n unloaded, %d crates", "truck %n waits outside, no papers",
            "fence checked, %d posts loose", "breaker held, load is fine", "wind from the ridge, nobody hears anything", "%p took over from %q", "%p is late again", "crate %n opened and counted, all there", "rounds done, %d minutes",
            "door to the office was open, closed it", "someone left a wrench on the stairs", "noise behind the containers, only the wind", "%d liters of water left", "pallet %n moved to the back", "%q found the missing drive chain",
            "lights off in the hall for an hour", "crate %n has no label, asked %p", "counted the bolts in crate %n, %d short", "radio is quiet on all channels", "swept the yard with %q");
    private static final List<String> LETTER = List.of("The convoy is late, so nobody gets fresh water before the weekend.", "Please stop stacking crates in front of the switch.", "If you borrow my gloves, bring back both of them.", "Whoever fed the thing behind the fence: do not.",
            "We need more red wire and less paper.", "The count was wrong again. I did it twice.", "They want the list by tomorrow, all %d pages.", "Truck %n leaves with the second shift.", "Can someone look at the fan in the end wall? It howls.",
            "I will be at the depot until the %dth.", "There is soup. It is not good soup.", "Nobody signs for anything here anymore.", "Tell %q that the ladder is not a coat rack.", "Order %n is on hold until they answer us.");
    private static final List<String> GOODS = List.of("steel plate", "corrugated steel", "siding, ochre", "siding, slate", "red wire", "data wire", "cable tray", "pipe", "bearings", "drive chain", "light rods", "canned food", "water", "bandages", "gears, small", "shafts", "boards", "floodlights");

    private final Story story;
    private final long seed;
    private final int strength;

    Puzzle(Story story, long seed, int strength) {
        this.story = story;
        this.seed = seed;
        this.strength = strength;
    }

    /** The password of a computer, or nothing if anyone may use it. */
    String password(String computer) { return strength == EASIEST ? "" : word(computer) + number(computer); }

    private String word(String computer) { return WORDS.get(random("word").nextInt(WORDS.size() / 2) * 2 + (first(computer) ? 0 : 1)); }

    private int number(String computer) { return 10 + random("number " + first(computer)).nextInt(90); }

    /** Whether people get to this one first. The others can depend on what is on it. */
    private static boolean first(String computer) { return !computer.equals(SAFE) && !computer.equals(VAULT); }

    /** What to write on paper for the lockers near a computer. There can be nothing. */
    List<String> notes(String computer) {
        String word = word(computer), number = String.valueOf(number(computer)), a = story.fill("{name:a}"), b = story.fill("{name:b}"), c = story.fill("{name:c}");
        if (strength == EASIEST || strength >= PARTS && !first(computer)) return List.of();
        if (strength >= PARTS) return List.of(b + ",\nI am not writing all of it on one piece of paper. The computer wants a word and then a number.\nThe word is " + word + ". " + a + " has the number.\n" + c,
                a + ",\nkeep this away from " + b + "'s half.\nThe number is " + number + ".\n" + c);
        return List.of(switch (random("note " + computer).nextInt(3)) {
            case 0 -> "New password for the computer:\n\n" + word + number + "\n\nLearn it and burn this. " + c;
            case 1 -> a + ",\nyou keep asking, so here it is one last time. " + word + ", then " + number + ", no space between them.\n" + b;
            default -> "Things to do\n- count the crates again\n- tell " + b + " that the password is " + word + number + " now\n- find out who eats my food";
        });
    }

    /** All files of a computer that has the code of something, by their path. */
    Map<String, String> files(String computer) {
        Map<String, List<String>> files = new TreeMap<>();
        Random random = random("files " + computer);
        for (int day = 1; day <= DAYS; day++) files.put(day(day), IntStream.range(0, LINES).mapToObj(i -> 2 * i + 1).map(hour -> "%02d%02d  ".formatted(hour, random.nextInt(60)) + sentence(EVENTS, random)).collect(Collectors.toCollection(ArrayList::new)));
        for (int i = 1; i <= LETTERS; i++) {
            List<String> letter = new ArrayList<>(List.of("To: " + person(random)));
            for (int line = 0; line < 3; line++) letter.add(sentence(LETTER, random));
            letter.add("  " + person(random));
            files.put(letter(i), letter);
        }
        for (int i = 1; i <= LISTS; i++) files.put("/home/lists/list-%02d".formatted(i), IntStream.range(0, 8).mapToObj(line -> "%04d  %3d  ".formatted(1000 + random.nextInt(9000), 1 + random.nextInt(200)) + GOODS.get(random.nextInt(GOODS.size()))).collect(Collectors.toCollection(ArrayList::new)));
        hide(files, computer, story.fill("{code:" + (computer.equals(CAGE) ? "armory" : computer) + "}"), random);
        if (strength >= PARTS && computer.equals(CAGE)) insert(files.get(letter(1 + random.nextInt(LETTERS))), "The password of the computer upstairs is " + password(SAFE) + " from today.", random);
        return files.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, file -> String.join("\n", file.getValue()) + "\n"));
    }

    private void hide(Map<String, List<String>> files, String what, String code, Random random) {
        // Nobody finds a code by looking for the word alone
        insert(files.get(day(1 + random.nextInt(DAYS))), "0640  counted what is in the " + what + ", nothing is missing", random);
        insert(files.get(letter(1 + random.nextInt(LETTERS))), "Who left the light on in front of the " + what + "?", random);
        if (strength == EASIEST) {
            insert(files.get(day(1 + random.nextInt(DAYS))), "1215  the " + what + " opens with " + code + " now", random);
            return;
        }
        if (strength == CHANGED) {
            for (int i = 0; i < CHANGES; i++) insert(files.get(day(3 + i * (DAYS - 3) / CHANGES + random.nextInt((DAYS - 3) / CHANGES))), "1215  new code for the " + what + ": " + (i == CHANGES - 1 ? code : other(code, random)), random);
            return;
        }
        boolean backwards = strength == HARDEST || random.nextBoolean(), halves = strength == HARDEST || !backwards;
        String written = backwards ? new StringBuilder(code).reverse().toString() : code;
        int half = written.length() / 2;
        if (backwards) insert(files.get(letter(1 + random.nextInt(LETTERS))), "From now on every code for the " + what + " is written down backwards. Read it from the end.", random);
        insert(files.get(day(1 + random.nextInt(DAYS))), "1215  code for the " + what + (halves ? " starts with " + written.substring(0, half) + ", the rest is in the mail" : ": " + written), random);
        if (halves) insert(files.get(letter(1 + random.nextInt(LETTERS))), "The code for the " + what + " ends with " + written.substring(half) + ". You know where the start is.", random);
    }

    /** Not as the first line, which says who a letter is for, and not under the name of who wrote it. */
    private static void insert(List<String> lines, String line, Random random) { lines.add(1 + random.nextInt(lines.size() - 1), line); }

    private static String other(String code, Random random) {
        String other = String.valueOf(1000 + random.nextInt(9000));
        return other.equals(code) ? other(code, random) : other;
    }

    private String sentence(List<String> from, Random random) {
        return from.get(random.nextInt(from.size())).replace("%n", String.valueOf(1000 + random.nextInt(9000))).replace("%d", String.valueOf(4 + random.nextInt(24))).replace("%p", person(random)).replace("%q", person(random));
    }

    private String person(Random random) { return story.fill("{name:" + (char) ('a' + random.nextInt(6)) + "}"); }

    private static String day(int day) { return String.format(Locale.ROOT, "/home/log/day-%02d", day); }

    private static String letter(int number) { return String.format(Locale.ROOT, "/home/mail/%03d", number); }

    private Random random(String what) { return new Random(seed * 31 + what.hashCode()); }
}
