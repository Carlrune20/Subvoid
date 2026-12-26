package subvoid.mod.places;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * What people left on a computer that has no codes: their mail, a log, and the papers of whatever they did there. Every computer has other files, and the same ones whenever it
 * is asked for. It also has a service that sends a short report to the {@link #GATE} of its level, which keeps all of them.
 */
final class Desk {
    /** In front of the name of the job in the {@code archive} setting of a computer. */
    static final String WORK = "work_";
    /** The computer of each level that collects reports. The number of the level follows. */
    static final String GATE = "gate-";
    /** The job of that computer. */
    static final String GATEKEEPER = "gate";

    private static final int LETTERS = 16, DAYS = 12, LINES = 8, PAPERS = 12;

    /** @param folder where its papers are, under {@code /home} */
    private record Job(String folder, List<String> events, List<String> letters, List<String> papers) {}

    private static final List<String> SMALL_TALK = List.of("Is the heating on your level too? Ours stopped on day %d.", "%q borrowed my chair again.", "The form you sent was the old form. Send the new one.", "Lunch is soup. Come early.", "Somebody keeps turning off the lamp in the corridor.",
            "I counted the stairs. There were %d more going down than going up.", "Please label your things in the cold room.", "Your turn with the coffee machine is on day %d.", "They moved the meeting to the lower level. I will not go.", "Did you hear it too, last night?");

    private static final Map<String, Job> JOBS = Map.of(
            "office", new Job("forms", List.of("%d letters came, %d answered", "%p asked for order %n again", "stamped %d pages", "nobody at the window", "cabinet %d is full", "budget sent back, no reason given", "printer out of paper"),
                    List.of("Order %n was approved, but not by me.", "We are %d people on the list and %d in the building.", "Do not promise anyone a window.", "Your request for more wire is on my desk, under the others."),
                    List.of("Order %n    approved by %p", "Order %n    refused, no reason", "Order %n    waits since day %d", "%p    %d days of leave, not taken", "Level pass %n    lost", "Budget line %n    %d percent used")),
            "front", new Job("visitors", List.of("%p came in", "%p went out", "visitor without a badge, sent away", "phone rang, nobody there", "badge %n found on the stairs", "bag of %p looked through, nothing", "door stuck again"),
                    List.of("If someone asks for %q, they are not here.", "Badge %n does not open anything anymore. Please hand it in.", "The visitor from day %d has still not signed out.", "Whoever answers the phone: do not say the name of this place."),
                    List.of("%p    badge %n    in %h", "%p    badge %n    out %h", "guest of %p    badge %n    in %h", "guest of %p    badge %n    did not come back", "delivery for %q    %d boxes")),
            "kitchen", new Job("stock", List.of("%d portions of soup", "%d cups missing", "cold room at %d degrees, too warm", "%p had a second plate", "opened can %n, threw it away", "no bread today", "the knife is back"),
                    List.of("We have flour for %d more days.", "Whoever eats at night: write it down at least.", "Someone set a place for one more again.", "Can %n was swollen. Do not open the others from that box."),
                    List.of("beans    %d cans", "flour    %d bags", "water    %n liters", "coffee    %d spoons", "soup powder    %d boxes", "cups    %d", "sugar    none since day %d")),
            "science", new Job("runs", List.of("run %n started", "run %n stopped by hand", "run %n repeated, same result", "sample %n moved to the cold room", "scale shows %d grams more than yesterday", "%p left early, headache", "glove torn, reported"),
                    List.of("Run %n gives the same number every time. Nothing in nature does that.", "Sample %n is not where I put it.", "Please stop talking to the samples. You know who you are.", "I would like to work on another level. Any other level."),
                    List.of("run %n    %d.%d    normal", "run %n    %d.%d    normal", "run %n    %d.%d    high", "run %n    no value, instrument off", "sample %n    %d g", "sample %n    %d g, moved by itself")),
            "machines", new Job("readings", List.of("pump %d is loud", "changed the bearing of fan %d", "valve %n is stuck, left it", "battery room checked, dry", "pressure at %d, normal", "%p fixed the lamp", "smell of smoke, found nothing"),
                    List.of("Pump %d stops at the same minute every night.", "Do not oil valve %n. It is not a valve.", "We need %d meters of red wire and get none.", "If the lights go, count to %d. They come back."),
                    List.of("pump %d    %d bar", "fan %d    %n turns", "battery %d    %d percent", "valve %n    open", "valve %n    shut", "meter %d    %n W", "meter %d    no needle")),
            "guards", new Job("rounds", List.of("round done, %d minutes", "door %d was open, shut it", "steps behind the wall, no door there", "%p relieved %q", "%d rounds of ammunition counted", "lamp %d dark", "all quiet"),
                    List.of("Nobody goes down alone anymore.", "%q says the stairs were unlocked. They were not.", "New orders on day %d. Burn the old ones.", "Whoever whistles on the night shift, stop."),
                    List.of("%h    corridor    clear", "%h    stairs    locked", "%h    stairs    locked, checked twice", "%h    lower door    warm", "%h    %p    asleep", "%h    hall    clear")),
            "medical", new Job("patients", List.of("%d patients", "%p came with a headache", "%p came with a headache again", "gave out %d bandages", "slept %d hours", "counted the pills, %d short", "bed %d is free"),
                    List.of("That makes %d people with the same dream.", "%q should not work on the lower levels for some days.", "We are out of painkillers. Sleep helps, a little.", "Please send the patient from bed %d back. They walked off."),
                    List.of("%p    headache    %d pills", "%p    no sleep    since day %d", "%p    burn, left hand    bandage", "%p    hears a pump    nothing found", "%p    healthy", "%q    does not answer questions")),
            GATEKEEPER, new Job("wires", List.of("%d computers answered", "%d computers answered, one more than there are", "router to the next level restarted by itself", "restarted, %d seconds", "load at %d percent", "wrong password, %d times", "nothing to report"),
                    List.of("Something on the next level answers before we ask it. Leave that router alone.", "Every computer here sends its report to this one. Look in /home/inbox.", "Please do not switch this off. %q cries every time.", "%d reports came last night. We have fewer computers."),
                    List.of("line %d    in use", "line %d    free", "line %d    cut on day %d", "line %d    in use, by nobody we know", "port %n    shut")));

    /** The first lines of what some of them share, which help whoever looks around. */
    private static final Map<String, String> SHARED = Map.of(
            GATEKEEPER, "networks shows all levels that answer. ssh and fetch take a name with its level, as in fetch gate-2.level2 notes.\n",
            "front", "Visitors get no codes. The code for the stores is on paper, in somebody's locker.\n",
            "office", "Do not send codes by mail. Whoever keeps the list of them has it on their own computer, between a thousand other lines. Use grep.\n",
            "guards", "The stairs further down are locked. It is the same code as for the stores.\n");

    private final Story story;
    private final long seed;

    Desk(Story story, long seed) {
        this.story = story;
        this.seed = seed;
    }

    static List<String> jobs() { return JOBS.keySet().stream().sorted().toList(); }

    /**
     * All files, by their path.
     *
     * @param job one of {@link #jobs}
     * @param name of the computer
     * @param level how many levels it is under the ground
     */
    Map<String, String> files(String job, String name, int level) {
        Job work = JOBS.get(job);
        if (work == null) throw new IllegalArgumentException("Nobody has the job " + job);
        Random random = new Random(seed * 31 + name.hashCode());
        Map<String, String> files = new TreeMap<>();
        for (int i = 1; i <= LETTERS; i++) files.put("/home/mail/%03d".formatted(i), lines(5, line -> switch (line) {
            case 0 -> "To: " + person(random);
            case 1 -> sentence(work.letters, random);
            case 2 -> sentence(SMALL_TALK, random);
            case 3 -> sentence(random.nextBoolean() ? work.letters : SMALL_TALK, random);
            default -> "  " + person(random);
        }));
        for (int day = 1; day <= DAYS; day++) files.put("/home/log/day-%02d".formatted(day), lines(LINES, line -> "%02d%02d  ".formatted(6 + 2 * line, random.nextInt(60)) + sentence(work.events, random)));
        for (int i = 1; i <= PAPERS; i++) files.put("/home/" + work.folder + "/" + "%04d".formatted(1000 + random.nextInt(9000)), lines(LINES, line -> sentence(work.papers, random)));
        // Anyone who can reach the computer may fetch these, also from another place
        files.put("/share/notes", SHARED.getOrDefault(job, "") + lines(3, line -> sentence(line == 0 ? work.letters : work.papers, random)));
        // Reports stay on their level, and on the ground nobody collects anything
        if (level > 0) files.put("/etc/service/report", job.equals(GATEKEEPER) ? collect() : report(level));
        return files;
    }

    private static String report(int level) {
        return """
                # Tells the computer that collects reports that this one still works
                while true; do
                  sleep $((40 + RANDOM %% 40))
                  echo "$HOSTNAME  $(ls /home/mail | wc -l) letters  $((SECONDS / 60)) min" > /tmp/$HOSTNAME
                  scp /tmp/$HOSTNAME %s%d:/home/inbox/$HOSTNAME
                done
                """.formatted(GATE, level);
    }

    private static String collect() {
        return """
                # Puts all reports into one file
                while true; do
                  sleep 60
                  cat /home/inbox/* | grep letters > /home/reports
                done
                """;
    }

    private static String lines(int count, IntFunction<String> line) { return IntStream.range(0, count).mapToObj(line).collect(Collectors.joining("\n", "", "\n")); }

    private String sentence(List<String> from, Random random) {
        String text = from.get(random.nextInt(from.size()));
        List<String> parts = new ArrayList<>();
        for (int at = 0; at < text.length(); at++) {
            if (text.charAt(at) != '%') {
                parts.add(text.substring(at, at + 1));
                continue;
            }
            parts.add(switch (text.charAt(++at)) {
                case 'n' -> String.valueOf(1000 + random.nextInt(9000));
                case 'd' -> String.valueOf(2 + random.nextInt(26));
                case 'h' -> String.format(Locale.ROOT, "%02d:%02d", random.nextInt(24), random.nextInt(60));
                default -> person(random);
            });
        }
        return String.join("", parts);
    }

    private String person(Random random) { return story.fill("{name:" + (char) ('a' + random.nextInt(12)) + "}"); }
}
