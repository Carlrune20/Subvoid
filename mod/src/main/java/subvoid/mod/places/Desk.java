package subvoid.mod.places;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import subvoid.sim.faction.Journal;
import subvoid.sim.faction.Mail;
import subvoid.sim.faction.Traffic;

/**
 * What people left on a computer that has no codes: their mail, a log, and the papers of whatever they did there. Every computer has other files, and the same ones whenever it
 * is asked for at the same time. What they write is up to {@link Traffic} and {@link Journal}. It also has a service that sends a short report to the {@link #GATE} of its level, which keeps all of them.
 */
final class Desk {
    /** In front of the name of the job in the {@code archive} setting of a computer. */
    static final String WORK = "work_";
    /** The computer of each level that collects reports. The number of the level follows. */
    static final String GATE = "gate-";
    /** The job of that computer. */
    static final String GATEKEEPER = "gate";

    private static final int LETTERS = 18, DAYS = 12, LINES = 8, PAPERS = 12;

    /** Where each of them keeps its papers, under {@code /home}. */
    private static final Map<String, String> FOLDERS = Map.of("office", "forms", "front", "visitors", "kitchen", "stock", "science", "runs", "machines", "readings", "guards", "rounds", "medical", "patients", GATEKEEPER, "wires");

    /** The first lines of what some of them share, which help whoever looks around. */
    private static final Map<String, String> SHARED = Map.of(
            GATEKEEPER, "networks shows all levels that answer. ssh and fetch take a name with its level, as in fetch gate-2.level2 notes.\n",
            "front", "Visitors are given no codes. The code for the stores exists on paper, in a locker, and the owner of the locker knows that this is forbidden.\n",
            "office", "Codes are not sent by mail. Whoever keeps them has them on their own computer, between a thousand other lines. Use grep.\n",
            "guards", "The stairs further down are locked. The code is the one for the stores.\n");

    private final Home home;

    Desk(Home home) { this.home = home; }

    static List<String> jobs() { return FOLDERS.keySet().stream().sorted().toList(); }

    /**
     * All files, by their path.
     *
     * @param job one of {@link #jobs}
     * @param name of the computer
     * @param level how many levels it is under the ground
     */
    Map<String, String> files(String job, String name, int level) {
        if (!FOLDERS.containsKey(job)) throw new IllegalArgumentException("Nobody has the job " + job);
        Journal journal = home.journal(job, name.hashCode());
        Random random = new Random(home.site().id() * 31 + name.hashCode());
        Map<String, String> files = new TreeMap<>();
        letters(home, job, LETTERS).forEach((path, lines) -> files.put(path, text(lines)));
        for (long day = home.today() - DAYS + 1; day <= home.today(); day++) files.put(LOG + Journal.name(day), text(journal.day(day, LINES, home.now())));
        for (int i = 1; i <= PAPERS; i++) files.put("/home/" + FOLDERS.get(job) + "/" + (1000 + random.nextInt(9000)), text(journal.paper(i, LINES)));
        // Anyone who can reach the computer may fetch these, also from another place
        files.put("/share/notes", SHARED.getOrDefault(job, "") + text(journal.paper(0, 3)));
        // Reports stay on their level, and on the ground nobody collects anything
        if (level > 0) files.put("/etc/service/report", job.equals(GATEKEEPER) ? collect() : report(level));
        return files;
    }

    static final String LOG = "/home/log/", MAIL = "/home/mail/";
    /** Lines of a mail up to its subject, and the empty one behind that. */
    static final int HEADER = 6;

    /** The last mails that a computer got, by their path. */
    static Map<String, List<String>> letters(Home home, String job, int count) {
        Map<String, List<String>> files = new TreeMap<>();
        for (Mail mail : home.traffic().last(home.site().id(), home.duties(job), home.now(), count)) {
            List<String> lines = new ArrayList<>(List.of("From: " + mail.from().handle(), Traffic.when(mail.time()), ""));
            mail.text().lines().forEach(lines::add);
            files.put(String.format(Locale.ROOT, MAIL + "%03d", files.size() + 1), lines);
        }
        return files;
    }

    static String text(List<String> lines) { return lines.isEmpty() ? "" : String.join("\n", lines) + "\n"; }

    private static String report(int level) {
        return """
                # Tells the computer that collects reports that this one still works
                while true; do
                  sleep $((40 + RANDOM %% 40))
                  echo "$HOSTNAME $(ls /home/mail | wc -l) letters $((SECONDS / 60)) min" > /tmp/$HOSTNAME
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
}
