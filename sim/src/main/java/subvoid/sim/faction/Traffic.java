package subvoid.sim.faction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Everything that the members of one group write to each other. It follows from the seed of the group and the time alone, so nobody has to send anything while no one is
 * there to read it, and the past of a place is as full as its present. Only what happens in the world itself comes on top: see {@link Alarm}. Safe to use from any thread.
 */
public final class Traffic {
    private static final int ARCS = 1, SINGLES = 2, REPORTS = 3, ALARMS = 4, NOTICES = 5;
    private static final List<Script> STORIES = Script.read("arcs"), LETTERS = Script.read("singles"), NOTES = Script.read("notices"), STATUS = Script.read("status"), ALARM = Script.read("alarm");
    /** How many stories begin each day, how many days the longest goes on, and how many other mails there are for each site. */
    private static final int STARTS = 2, LONGEST = 5, EACH = 2;
    private static final int WIDTH = 68, KEPT = 24;
    /** The faction counts days from long before the world began. */
    private static final int CYCLE = 7300;
    /** Ticks in a day, and from midnight to the first morning. */
    public static final int DAY = Script.DAY, MORNING = 6000;

    /**
     * An attack on a site, from the first shot.
     *
     * @param where the part of the site, in words
     * @param by the number of whoever raised the alarm, in the list of the site
     * @param lost how many members it lost in the end, or -1 while nobody knows
     */
    public record Alarm(long time, long site, String where, int by, int lost) {}

    private final Formation group;
    private final Map<Long, List<Mail>> days = new ConcurrentHashMap<>();

    public Traffic(Formation group) { this.group = group; }

    public Formation group() { return group; }

    /** All mails from a time up to another one, without the second itself, and without alarms. */
    public List<Mail> between(long from, long to) {
        List<Mail> found = new ArrayList<>();
        for (long day = Math.floorDiv(from, Script.DAY); day <= Math.floorDiv(to - 1, Script.DAY); day++) for (Mail mail : day(day)) if (mail.time() >= from && mail.time() < to) found.add(mail);
        return found;
    }

    /** The last mails that a computer got before a time, from the oldest to the newest. */
    public List<Mail> last(long site, Set<Duty> duties, long before, int count) {
        List<Mail> found = new ArrayList<>();
        for (long day = Math.floorDiv(before, Script.DAY), first = day - KEPT; day > first && found.size() < count; day--)
            found.addAll(0, day(day).stream().filter(mail -> mail.time() < before && mail.in(site, duties)).toList());
        return found.subList(Math.max(0, found.size() - count), found.size());
    }

    private List<Mail> day(long day) {
        List<Mail> known = days.get(day);
        if (known != null) return known;
        // Only the last days are asked for again
        if (days.size() > 2 * KEPT) days.clear();
        List<Mail> mails = new ArrayList<>();
        for (long start = day - LONGEST; start <= day; start++) for (int i = 0; i < STARTS; i++) add(mails, STORIES, ARCS, start * STARTS + i, start, null);
        int letters = EACH * group.sites().size();
        for (int i = 0; i < letters; i++) add(mails, LETTERS, SINGLES, day * letters + i, day, null);
        add(mails, NOTES, NOTICES, day, day, null);
        for (int i = 0; i < group.sites().size(); i++) if (!group.sites().get(i).head()) add(mails, STATUS, REPORTS + 10 * (i + 1), day, day, group.sites().get(i));
        mails.removeIf(mail -> Math.floorDiv(mail.time(), Script.DAY) != day);
        List<Mail> sorted = mails.stream().sorted(Mail.ORDER).toList();
        days.put(day, sorted);
        return sorted;
    }

    /** Takes the next script from a shuffled pile, which starts again only when all of it was used. */
    private void add(List<Mail> mails, List<Script> pile, int kind, long number, long day, Garrison self) {
        int size = pile.size();
        List<Script> shuffled = new ArrayList<>(pile);
        java.util.Collections.shuffle(shuffled, Seeds.random(group.seed(), kind, Math.floorDiv(number, size)));
        Random random = Seeds.random(group.seed(), kind, number, 7);
        mails.addAll(play(shuffled.get(Math.floorMod(number, size)), day * Script.DAY + random.nextInt(Script.DAY), self, null, random));
    }

    /** What goes around because of an alarm. It is complete only when it is known how the attack ended. */
    public List<Mail> about(Alarm alarm) {
        Garrison site = group.site(alarm.site);
        if (site == null) return List.of();
        List<Mail> mails = new ArrayList<>();
        Random random = Seeds.random(group.seed(), ALARMS, alarm.time, alarm.site);
        int said = random.nextInt(2);
        for (String name : List.of("report", "answer", "neighbor", "neighbor", "over")) {
            List<Script> all = ALARM.stream().filter(script -> script.name().equals(name)).toList();
            // The two neighbors should not say the same
            Script script = name.equals("neighbor") ? all.get(said++ % all.size()) : all.get(random.nextInt(all.size()));
            List<Mail> written = play(script, alarm.time, site, alarm, random);
            if (!name.equals("over") || alarm.lost >= 0) mails.addAll(written);
        }
        return mails.stream().sorted(Mail.ORDER).toList();
    }

    /** Nothing if the group has no sites for it. */
    private List<Mail> play(Script script, long start, Garrison self, Alarm alarm, Random random) {
        Map<String, Garrison> places = new HashMap<>();
        Map<String, Member> cast = new HashMap<>();
        if (alarm != null) {
            places.put("q", self);
            places.put("h", group.head());
            cast.put("a", self.members().get(Math.clamp(alarm.by, 0, self.members().size() - 1)));
        }
        for (Script.Place place : script.places()) {
            List<Garrison> fit = group.sites().stream().filter(site -> place.kinds().stream().anyMatch(kind -> switch (kind) {
                case Script.HEAD -> site.head();
                case Script.SELF -> site == self;
                case Script.ANY -> true;
                default -> site.kind().equals(kind);
            })).filter(site -> place.kinds().contains(Script.HEAD) || !places.containsValue(site)).toList();
            if (fit.isEmpty()) return List.of();
            places.put(place.name(), Seeds.pick(fit, random));
        }
        for (Script.Role role : script.cast()) {
            List<Member> able = places.get(role.place()).on(role.duty()).stream().filter(member -> !cast.containsValue(member)).toList();
            // The warden may have to do everything in a small place
            if (able.isEmpty()) able = places.get(role.place()).members().stream().filter(member -> !cast.containsValue(member)).toList();
            if (able.isEmpty()) return List.of();
            cast.put(role.name(), Seeds.pick(able, random));
        }
        Map<String, String> known = new HashMap<>();
        places.forEach((name, site) -> known.put(name, site.name()));
        cast.forEach((name, member) -> known.put(name, member.handle()));
        known.put("group", group.name());
        if (alarm != null) {
            known.put("where", alarm.where);
            known.put("outcome", outcome(alarm, self));
        }
        List<Mail> mails = new ArrayList<>();
        long time = start;
        for (Script.Part part : script.parts()) {
            time += part.least() + random.nextInt(part.most() - part.least() + 1);
            known.put(Phrases.NOW, clock(time));
            Member from = cast.get(part.from()), to = cast.get(part.to());
            Garrison site = to == null && !part.to().equals("@*") ? places.get(part.to().substring(1)) : null;
            String whom = to != null ? to.handle() + ", " + to.rank().title : site != null ? "all at " + site.name() : "all sites of " + group.name();
            String subject = Phrases.fill(part.subject(), known, name -> null, random), text = Phrases.fill(part.text(), known, name -> null, random);
            mails.add(new Mail(time, from, to != null ? to.site() : site != null ? site.id() : Mail.ALL, to == null ? null : to.duty(), whom,
                    "To: " + whom + "\nSubject: " + subject + "\n\n" + Phrases.wrap(text, WIDTH) + "\n\n" + from.handle() + "\n" + from.rank().code + " " + from.rank().title + ", " + group.site(from.site()).title() + "\n"));
        }
        return mails;
    }

    private static String outcome(Alarm alarm, Garrison site) {
        if (alarm.lost == 0) return site.name() + " reports no losses. The intruder is gone. Nobody saw how.";
        if (alarm.lost >= site.members().size() / 2) return site.name() + " does not answer. Losses are at least " + alarm.lost + ". The site is regarded as lost, and it stays on the list so that the numbers are not read wrongly.";
        return site.name() + " holds. Losses: " + alarm.lost + ". Their handles are not given to anyone else.";
    }

    /** The date as the faction writes it. */
    public static String when(long time) {
        return "Cycle " + cycle(time) + " " + clock(time);
    }

    /** The day as the faction counts it. */
    public static long cycle(long time) { return CYCLE + Math.floorDiv(time + MORNING, (long) Script.DAY) + 1; }

    /** The time of day. */
    public static String clock(long time) {
        long minutes = Math.floorMod(time + MORNING, Script.DAY) * 1440L / Script.DAY;
        return String.format(java.util.Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
    }

    /** All scripts, to see if they work. */
    static Stream<Script> all() { return Stream.of(STORIES, LETTERS, NOTES, STATUS, ALARM).flatMap(List::stream); }
}
