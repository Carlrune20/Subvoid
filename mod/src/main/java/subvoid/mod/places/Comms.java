package subvoid.mod.places;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import subvoid.mod.Subvoid;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Dish;
import subvoid.sim.faction.Garrison;
import subvoid.sim.faction.Journal;
import subvoid.sim.faction.Mail;
import subvoid.sim.faction.Member;
import subvoid.sim.faction.Traffic;

/**
 * Keeps mail and logs coming while people play, and remembers what happened to the groups: who was seen where, who died, and which sites were attacked. What they write is
 * put together on a thread of its own. The server only puts the finished text on the disks.
 */
public final class Comms extends SavedData {
    /**
     * What a computer gets, as it is kept in its settings.
     *
     * @param job see {@link Journal}
     * @param room tells it from the others of its site
     * @param since until when it has everything
     */
    record Box(long site, String job, long room, long since) {
        @Override public String toString() { return site + " " + job + " " + room + " " + since; }

        static Box read(String text) {
            String[] words = text.split(" ");
            return new Box(Long.parseLong(words[0]), words[1], Long.parseLong(words[2]), Long.parseLong(words[3]));
        }
    }

    /** What a computer gets next. */
    private record Batch(List<Mail> mails, Map<String, List<String>> logs) {}

    private static final Logger LOG = LoggerFactory.getLogger(Comms.class);
    /** One is enough, because most of what it puts together is used by many computers. */
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Subvoid comms");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    /** The most mails that arrive at once after a computer was off for a long time, the most that it keeps, and how many lines a log has each day. */
    private static final int WAITING = 16, KEPT = 60, LINES = 8;
    /** Ticks in which a site tells of an attack only once, and after which it is known how it ended. */
    private static final int ONCE = 6000, OVER = 4000;
    private static final int ALARMS = 24;
    /** Blocks under the floor where the levels begin, and from the middle of a site where its sides do. */
    private static final int ABOVE = 4, MIDDLE = 10;
    private static final List<String> SIDES = List.of("south", "southwest", "west", "northwest", "north", "northeast", "east", "southeast");
    /** How far from its ground the dish of a site can be. */
    private static final int AROUND = 16;

    private final Map<Long, List<Traffic.Alarm>> alarms = new HashMap<>();
    /** Numbers of members who walk around somewhere, by their site. */
    private final Map<Long, Set<Integer>> present = new HashMap<>();
    /** When members died, by their site and number. */
    private final Map<Long, Map<Integer, Long>> dead = new HashMap<>();
    /** The dish that each site talks to the others with. */
    private final Map<Long, BlockPos> dishes = new HashMap<>();
    private final Set<BlockPos> busy = new HashSet<>();

    public static Comms of(ServerLevel level) { return level.getDataStorage().computeIfAbsent(new Factory<>(Comms::new, Comms::load), Subvoid.ID + "_comms"); }

    // People

    /** Finds out which member of a site someone is. Nobody is two people. Returns a number in the list of the site, or one behind its end if all are taken. */
    public int enlist(Garrison site, boolean leads) {
        Set<Integer> taken = present.computeIfAbsent(site.id(), id -> new HashSet<>());
        int number = site.members().stream().filter(member -> member.rank().leads() == leads && !taken.contains(member.number())).mapToInt(Member::number).findFirst().orElse(-1);
        for (int next = site.members().size(); number < 0; next++) if (!taken.contains(next)) number = next;
        taken.add(number);
        setDirty();
        return number;
    }

    /** Someone died. They write no more. */
    public void lost(ServerLevel level, long site, int number) {
        dead.computeIfAbsent(site, id -> new HashMap<>()).put(number, level.getDayTime());
        setDirty();
    }

    /** Whether someone was alive at a time. */
    private boolean alive(Member member, long time) { return dead.getOrDefault(member.site(), Map.of()).getOrDefault(member.number(), Long.MAX_VALUE) > time; }

    // Attacks

    /**
     * Someone saw an enemy at their site, and tells the rest of the group. It can be called as often as they see one.
     *
     * @param site theirs, as in {@link Atlas.Site#id}. Nothing happens if it is none
     * @param member their number in the list of the site
     * @param pos where the enemy is
     */
    public static void report(ServerLevel level, long site, int member, BlockPos pos) {
        Groups.Place place = Groups.of(level).place(site);
        if (place != null) of(level).alarm(level, place, where(pos.subtract(Groups.of(level).center(site, pos))), member);
    }

    /** Where something is, in words. @param from the middle of the site to there */
    static String where(Vec3i from) {
        if (from.getY() < -ABOVE) return "level " + (1 + (-from.getY() - 1) / Deep.LEVEL);
        if (Math.hypot(from.getX(), from.getZ()) < MIDDLE) return "the center";
        // South is 0, and a side is an eighth of the way around
        return "the " + SIDES.get(Math.floorMod(Math.round(Math.atan2(-from.getX(), from.getZ()) / (Math.PI / 4)), SIDES.size())) + " side";
    }

    /**
     * Tells the other sites of a group that one is under attack. They only hear about it, and nobody comes. Nothing leaves a site whose dish does not work.
     *
     * @param where in words
     * @param by the number of whoever tells them
     */
    public void alarm(ServerLevel level, Groups.Place place, String where, int by) { alarm(level, place, where, by, level.getDayTime()); }

    void alarm(ServerLevel level, Groups.Place place, String where, int by, long now) {
        long site = place.site().id();
        List<Traffic.Alarm> all = alarms.computeIfAbsent(place.group(), id -> new ArrayList<>());
        if (all.stream().anyMatch(alarm -> alarm.site() == site && Math.abs(now - alarm.time()) < ONCE) || !connected(level, site)) return;
        all.add(new Traffic.Alarm(now, site, where, by, -1));
        if (all.size() > ALARMS) all.removeFirst();
        setDirty();
    }

    /** What is known about the attacks on a group by now. */
    private List<Traffic.Alarm> alarms(long group, long now) {
        return alarms.getOrDefault(group, List.of()).stream().map(alarm -> now - alarm.time() < OVER ? alarm : new Traffic.Alarm(alarm.time(), alarm.site(), alarm.where(), alarm.by(),
                (int) dead.getOrDefault(alarm.site(), Map.of()).values().stream().filter(time -> time >= alarm.time() && time < alarm.time() + OVER).count())).toList();
    }

    // Mail

    /** Looks after one computer of a site. It gets everything since the last time. What others wrote to a site that is cut off is lost. */
    static void visit(ServerLevel level, ComputerMachine computer) {
        Box box = Box.read(computer.setting(ComputerMachine.POST));
        BlockPos pos = computer.getBlockPos();
        Comms comms = of(level);
        long now = level.getDayTime();
        // Someone turned the clock back
        if (box.since > now) computer.post(new Box(box.site, box.job, box.room, now).toString());
        if (box.since >= now || comms.busy.contains(pos)) return;
        Groups.Place place = Groups.of(level).place(box.site);
        if (place == null) return;
        List<Traffic.Alarm> alarms = comms.alarms(place.group(), now);
        comms.busy.add(pos);
        CompletableFuture.supplyAsync(() -> batch(new Home(place.traffic(), place.site(), now), box, alarms), WORKER).whenCompleteAsync((batch, error) -> {
            comms.busy.remove(pos);
            if (error != null) LOG.warn("No mail for the computer at {}", pos, error);
            else if (level.isLoaded(pos) && level.getBlockEntity(pos) == computer && computer.works()) comms.deliver(level, computer, new Box(box.site, box.job, box.room, now), batch);
        }, level.getServer());
    }

    private static Batch batch(Home home, Box box, List<Traffic.Alarm> alarms) {
        List<Mail> mails = new ArrayList<>(home.traffic().between(box.since, home.now()));
        for (Traffic.Alarm alarm : alarms) for (Mail mail : home.traffic().about(alarm)) if (mail.time() >= box.since && mail.time() < home.now()) mails.add(mail);
        List<Mail> own = mails.stream().filter(mail -> mail.in(box.site, home.duties(box.job))).sorted(Mail.ORDER).toList();
        Map<String, List<String>> logs = new HashMap<>();
        Journal journal = home.journal(box.job, box.room);
        // After a long time only the last days count
        for (long day = Math.max(new Home(home.traffic(), home.site(), box.since).today(), home.today() - 3); day <= home.today(); day++) {
            List<String> lines = journal.day(day, LINES, home.now());
            int known = journal.day(day, LINES, box.since).size();
            if (lines.size() > known) logs.put(Desk.LOG + Journal.name(day), lines.subList(known, lines.size()));
        }
        return new Batch(own, logs);
    }

    private void deliver(ServerLevel level, ComputerMachine computer, Box next, Batch batch) {
        List<Mail> mails = batch.mails.stream().filter(mail -> alive(mail.from(), mail.time()) && (mail.from().site() == next.site || connected(level, next.site) && connected(level, mail.from().site()))).toList();
        for (Mail mail : mails.subList(Math.max(0, mails.size() - WAITING), mails.size())) computer.mail(mail.from().handle(), Traffic.when(mail.time()), mail.text());
        // Codes that someone may still look for are in the old ones of these
        if (!next.job.equals("store")) computer.tidy(KEPT);
        batch.logs.forEach((path, lines) -> computer.write(path, Desk.text(lines)));
        computer.post(next.toString());
    }

    /** Whether a site can reach the others. Those without a dish use the lines of the power grid. */
    private boolean connected(ServerLevel level, long site) {
        BlockPos dish = dishes.get(site);
        return dish == null || !level.isLoaded(dish) || level.getBlockEntity(dish) instanceof Dish working && working.works();
    }

    /** A dish works. If it stands at a site and is on the network of the group, the site needs it from now on. */
    static void dish(ServerLevel level, BlockPos pos) {
        Groups.Place place = Groups.of(level).at(pos, AROUND);
        if (place == null || !(level.getBlockEntity(pos) instanceof Dish dish) || !dish.network().equals(place.traffic().group().name())) return;
        Comms comms = of(level);
        BlockPos before = comms.dishes.get(place.site().id());
        if (pos.equals(before) || before != null && comms.connected(level, place.site().id())) return;
        comms.dishes.put(place.site().id(), pos.immutable());
        comms.setDirty();
    }

    // Saving

    private static Comms load(CompoundTag tag, HolderLookup.Provider registries) {
        Comms comms = new Comms();
        for (Tag each : tag.getList("alarms", Tag.TAG_COMPOUND)) {
            CompoundTag alarm = (CompoundTag) each;
            comms.alarms.computeIfAbsent(alarm.getLong("group"), id -> new ArrayList<>()).add(new Traffic.Alarm(alarm.getLong("time"), alarm.getLong("site"), alarm.getString("where"), alarm.getInt("by"), -1));
        }
        for (Tag each : tag.getList("sites", Tag.TAG_COMPOUND)) {
            CompoundTag site = (CompoundTag) each;
            long id = site.getLong("id");
            Set<Integer> present = new HashSet<>();
            for (int number : site.getIntArray("present")) present.add(number);
            comms.present.put(id, present);
            Map<Integer, Long> dead = new HashMap<>();
            int[] numbers = site.getIntArray("dead");
            long[] times = site.getLongArray("died");
            for (int i = 0; i < numbers.length; i++) dead.put(numbers[i], times[i]);
            comms.dead.put(id, dead);
            if (site.contains("dish")) comms.dishes.put(id, BlockPos.of(site.getLong("dish")));
        }
        return comms;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag told = new ListTag();
        alarms.forEach((group, all) -> all.forEach(alarm -> {
            CompoundTag saved = new CompoundTag();
            saved.putLong("group", group);
            saved.putLong("time", alarm.time());
            saved.putLong("site", alarm.site());
            saved.putString("where", alarm.where());
            saved.putInt("by", alarm.by());
            told.add(saved);
        }));
        tag.put("alarms", told);
        Set<Long> ids = new HashSet<>(present.keySet());
        ids.addAll(dead.keySet());
        ids.addAll(dishes.keySet());
        ListTag sites = new ListTag();
        for (long id : ids) {
            CompoundTag saved = new CompoundTag();
            saved.putLong("id", id);
            saved.putIntArray("present", present.getOrDefault(id, Set.of()).stream().mapToInt(Integer::intValue).toArray());
            List<Map.Entry<Integer, Long>> died = List.copyOf(dead.getOrDefault(id, Map.of()).entrySet());
            saved.putIntArray("dead", died.stream().mapToInt(Map.Entry::getKey).toArray());
            saved.putLongArray("died", died.stream().mapToLong(Map.Entry::getValue).toArray());
            if (dishes.containsKey(id)) saved.putLong("dish", dishes.get(id).asLong());
            sites.add(saved);
        }
        tag.put("sites", sites);
        return tag;
    }
}
