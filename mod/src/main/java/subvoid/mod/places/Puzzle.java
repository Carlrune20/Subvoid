package subvoid.mod.places;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import subvoid.sim.faction.Journal;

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

    private static final int DAYS = 16, LETTERS = 24, LISTS = 14, LINES = 7, CHANGES = 3;
    private static final List<String> WORDS = List.of("kestrel", "lantern", "granite", "harbor", "walnut", "copper", "meadow", "falcon", "anchor", "saddle", "winter", "marble", "thistle", "beacon", "cobalt", "juniper", "ferry", "candle", "raven", "timber");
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
        Home home = story.home();
        Journal journal = home.journal("store", computer.hashCode());
        for (int day = 1; day <= DAYS; day++) files.put(day(day), new ArrayList<>(journal.day(home.today() - DAYS - 1 + day, LINES, home.now())));
        files.putAll(Desk.letters(home, "store", LETTERS));
        for (int i = 1; i <= LISTS; i++) files.put("/home/lists/list-%02d".formatted(i), IntStream.range(0, 8).mapToObj(line -> "%04d  %3d  ".formatted(1000 + random.nextInt(9000), 1 + random.nextInt(200)) + GOODS.get(random.nextInt(GOODS.size()))).collect(Collectors.toCollection(ArrayList::new)));
        hide(files, computer, story.fill("{code:" + (computer.equals(CAGE) ? "armory" : computer) + "}"), random);
        if (strength >= PARTS && computer.equals(CAGE)) write(files, "The password of the computer upstairs is " + password(SAFE) + " from today.", random);
        return files.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, file -> String.join("\n", file.getValue()) + "\n"));
    }

    private void hide(Map<String, List<String>> files, String what, String code, Random random) {
        // Nobody finds a code by looking for the word alone
        enter(files.get(day(1 + random.nextInt(DAYS))), "0640  counted what is in the " + what + ", nothing is missing");
        write(files, "Somebody left the light on in front of the " + what + ". Find out who it was, and tell me and not them.", random);
        if (strength == EASIEST) {
            enter(files.get(day(1 + random.nextInt(DAYS))), "1215  the " + what + " opens with " + code + " now");
            return;
        }
        if (strength == CHANGED) {
            for (int i = 0; i < CHANGES; i++) enter(files.get(day(3 + i * (DAYS - 3) / CHANGES + random.nextInt((DAYS - 3) / CHANGES))), "1215  new code for the " + what + ": " + (i == CHANGES - 1 ? code : other(code, random)));
            return;
        }
        boolean backwards = strength == HARDEST || random.nextBoolean(), halves = strength == HARDEST || !backwards;
        String written = backwards ? new StringBuilder(code).reverse().toString() : code;
        int half = written.length() / 2;
        if (backwards) write(files, "From now on every code for the " + what + " is written down backwards. Read it from the end.", random);
        enter(files.get(day(1 + random.nextInt(DAYS))), "1215  code for the " + what + (halves ? " starts with " + written.substring(0, half) + ", the rest is in the mail" : ": " + written));
        if (halves) write(files, "The code for the " + what + " ends with " + written.substring(half) + ". You know where the start is.", random);
    }

    /** Puts a paragraph into one of the mails, but not above its subject. */
    private static void write(Map<String, List<String>> files, String line, Random random) {
        List<String> mail = files.get(letter(1 + random.nextInt(LETTERS)));
        List<Integer> gaps = IntStream.range(Desk.HEADER, mail.size()).filter(i -> mail.get(i).isEmpty()).boxed().toList();
        mail.addAll(gaps.get(random.nextInt(gaps.size())), List.of("", line));
    }

    /** Puts a line into a log, where its time belongs. */
    private static void enter(List<String> log, String line) {
        int at = 0;
        while (at < log.size() && log.get(at).compareTo(line) < 0) at++;
        log.add(at, line);
    }

    private static String other(String code, Random random) {
        String other = String.valueOf(1000 + random.nextInt(9000));
        return other.equals(code) ? other(code, random) : other;
    }

    private String day(int day) { return Desk.LOG + Journal.name(story.home().today() - DAYS + day); }

    private static String letter(int number) { return String.format(Locale.ROOT, Desk.MAIL + "%03d", number); }

    private Random random(String what) { return new Random(seed * 31 + what.hashCode()); }
}
