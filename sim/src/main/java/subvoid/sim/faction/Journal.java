package subvoid.sim.faction;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** What the people in one room write down: a log for each day, and the papers of their work. The texts are in {@code subvoid/mail/logs.txt}. */
public final class Journal {
    private static final Map<String, List<String>> LINES = read();
    private static final int JOURNAL = 301, PAPER = 302;
    /** One line in this many is about no work in particular. And how many mails a log mentions. */
    private static final int COMMON = 3, MENTIONED = 3;
    private static final String WHO = "ab";

    private final Traffic traffic;
    private final Garrison site;
    private final String job;
    private final Set<Duty> duties;
    private final long seed;

    /** @param job one of {@link #jobs}
     * @param room a number that no other computer of the site has
     */
    public Journal(Traffic traffic, Garrison site, String job, Set<Duty> duties, long room) {
        if (!jobs().contains(job)) throw new IllegalArgumentException("Nobody has the job " + job);
        this.traffic = traffic;
        this.site = site;
        this.job = job;
        this.duties = duties;
        seed = traffic.group().seed() ^ Seeds.mix(site.id() * 31 + room);
    }

    public static Set<String> jobs() { return LINES.keySet().stream().map(name -> name.split(" ")[0]).filter(name -> !name.equals("common")).collect(Collectors.toUnmodifiableSet()); }

    private static Map<String, List<String>> read() {
        try (InputStream in = Journal.class.getResourceAsStream("/subvoid/mail/logs.txt")) {
            Map<String, List<String>> all = new HashMap<>();
            List<String> now = null;
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList()) {
                if (line.startsWith("== ")) all.put(line.substring(3), now = new ArrayList<>());
                else if (now != null && !line.isBlank()) now.add(line);
            }
            return all;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The log of one day, in order.
     *
     * @param day counted from the first one of the world
     * @param until a time of the world. What happens later is not in it yet
     */
    public List<String> day(long day, int lines, long until) {
        Random random = Seeds.random(seed, JOURNAL, day);
        // Days begin at midnight, and the world began in the morning
        long midnight = day * Script.DAY - Traffic.MORNING;
        List<Map.Entry<Long, String>> entries = new ArrayList<>();
        List<Long> times = IntStream.range(0, lines).mapToObj(i -> midnight + (long) ((i + random.nextDouble()) * Script.DAY / lines)).toList();
        List<String> texts = some("log", day, times, random);
        for (int i = 0; i < lines; i++) entries.add(Map.entry(times.get(i), texts.get(i)));
        List<Mail> mails = new ArrayList<>(traffic.between(midnight, midnight + Script.DAY).stream().filter(mail -> mail.in(site.id(), duties)).toList());
        Collections.shuffle(mails, random);
        for (Mail mail : mails.subList(0, Math.min(MENTIONED, mails.size()))) {
            boolean own = mail.from().site() == site.id();
            String subject = mail.text().lines().filter(line -> line.startsWith("Subject: ")).findFirst().orElse("").substring(9);
            entries.add(Map.entry(mail.time(), own ? "sent: " + subject : "mail from " + mail.from().handle() + ": " + subject));
        }
        return entries.stream().filter(entry -> entry.getKey() < until).sorted(Map.Entry.comparingByKey()).map(entry -> Traffic.clock(entry.getKey()).replace(":", "") + "  " + entry.getValue()).toList();
    }

    public List<String> paper(int number, int lines) {
        Random random = Seeds.random(seed, PAPER, number);
        return some(LINES.containsKey(job + " paper") ? "paper" : "log", number, Collections.nCopies(lines, null), random);
    }

    /**
     * Lines that are all different, if there are enough. Others come on the next pages until all were used.
     *
     * @param page the number of the day or the paper
     * @param times when each was written. They can be null
     */
    private List<String> some(String kind, long page, List<Long> times, Random random) {
        int other = times.size() / COMMON;
        List<String> texts = new ArrayList<>(page(job + " " + kind, page, times.size() - other));
        texts.addAll(page("common " + kind, page, other));
        Collections.shuffle(texts, random);
        return IntStream.range(0, times.size()).mapToObj(i -> Phrases.fill(texts.get(i), people(times.get(i), random), name -> null, random)).toList();
    }

    /** Goes through all lines of a list in some order before it begins again in another. */
    private List<String> page(String list, long page, int count) {
        List<String> all = new ArrayList<>(LINES.get(list));
        int pages = Math.max(1, all.size() / Math.max(1, count));
        Collections.shuffle(all, Seeds.random(seed, list.hashCode(), Math.floorDiv(page, (long) pages)));
        int first = Math.floorMod(page, pages) * count;
        return IntStream.range(first, first + count).mapToObj(i -> all.get(i % all.size())).toList();
    }

    private Map<String, String> people(Long time, Random random) {
        List<Member> all = new ArrayList<>(site.members());
        Collections.shuffle(all, random);
        Map<String, String> known = new HashMap<>();
        for (int i = 0; i < WHO.length(); i++) known.put(WHO.substring(i, i + 1), all.get(i % all.size()).handle());
        known.put("q", site.name());
        if (time != null) known.put(Phrases.NOW, Traffic.clock(time));
        return known;
    }

    /** What the file of a day is called. */
    public static String name(long day) { return String.format(Locale.ROOT, "cycle-%d", Traffic.cycle(day * Script.DAY)); }
}
