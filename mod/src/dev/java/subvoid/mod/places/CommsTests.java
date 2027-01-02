package subvoid.mod.places;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biomes;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import subvoid.dev.BusTests;
import subvoid.mod.Subvoid;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Content;
import subvoid.mod.content.Dish;
import subvoid.mod.content.Terminal;
import subvoid.mod.guard.Guard;
import subvoid.mod.guard.Guards;
import subvoid.sim.faction.Formation;
import subvoid.sim.faction.Mail;
import subvoid.sim.faction.Traffic;

/** The names of the places in the world, who is there, and what they write while people play. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class CommsTests {
    private static final Logger LOG = LoggerFactory.getLogger(CommsTests.class);

    private CommsTests() {}

    /** A group of sites that are on no map. Each test has its own. */
    private static Groups.Place place(GameTestHelper t, int number) {
        List<Formation.Post> posts = IntStream.range(0, 5).mapToObj(i -> new Formation.Post(number * 10L + i, List.of("outpost", "base", "plant", "station", "warehouse").get(i), "Delta79-Des", "Delta79", 2, i == 1)).toList();
        Traffic traffic = new Traffic(Formation.of(number, posts));
        for (var site : traffic.group().sites()) Groups.of(t.getLevel()).others.put(site.id(), new Groups.Place(number, traffic, site));
        return Groups.of(t.getLevel()).place(number * 10L);
    }

    /** Every place of our planet has people and a name, and nothing has to be loaded for that. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void everyPlaceHasAName(GameTestHelper t) {
        Atlas atlas = AtlasTests.atlas(t, 1);
        var biome = t.getLevel().registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.DESERT);
        Groups groups = new Groups(atlas, 1, pos -> biome);
        Set<String> names = new HashSet<>();
        for (Atlas.Group group : atlas.groupsNear(BlockPos.ZERO, 900)) {
            for (Atlas.Site site : group.sites()) {
                Groups.Place place = groups.place(site.id());
                t.assertTrue(place != null && place.site().id() == site.id() && place.site().kind().equals(site.kind()) && place.site().head() == site.equals(group.head()), "Wrong names for " + site);
                t.assertTrue(groups.at(site.center(), 0).equals(place), "Nobody is at " + site);
                names.add(place.traffic().group().name() + place.site().name());
                t.assertTrue(new Story(1, 1, place(groups, site), 0, 0).fill("{area}").endsWith("-Dsrt"), "It is somewhere else: " + site);
            }
            LOG.info("COMMS {}: {}", groups.place(group.head().id()).traffic().group().name(), group.sites().stream().map(site -> groups.place(site.id()).site().title() + " in " + groups.place(site.id()).site().area()).toList());
        }
        t.assertTrue(names.size() == atlas.groupsNear(BlockPos.ZERO, 900).stream().mapToInt(group -> group.sites().size()).sum(), "Two places have the same name");
        t.succeed();
    }

    private static Home place(Groups groups, Atlas.Site site) { return groups.home(site.id(), 1, site.kind(), 0); }

    /** Nobody is two people, and who died is not in the next mail. */
    @GameTest(template = "empty", batch = "comms_guards")
    public static void guardsAreFromTheList(GameTestHelper t) {
        Groups.Place place = place(t, 901);
        BusTests.floor(t);
        for (int i = 0; i < 4; i++) Guard.post(t.getLevel(), t.absolutePos(new BlockPos(3 + 2 * i, 2, 8)), i == 2, place.site().id());
        t.startSequence().thenIdle(10).thenExecute(() -> {
            List<Guard> all = t.getEntities(Guards.GUARD.get());
            t.assertValueEqual(all.size(), 4, "guards");
            t.assertValueEqual((int) all.stream().map(Guard::member).distinct().count(), 4, "different people");
            for (Guard guard : all) {
                var who = place.site().member(guard.member());
                t.assertTrue(guard.rank() == who.rank() && guard.getDisplayName().getString().equals(who.rank().title + " " + who.handle()), "They are called " + guard.getDisplayName().getString());
            }
        }).thenSucceed();
    }

    /** When guards meet an enemy, the rest of their group hears of it once, however many of them call it in. */
    @GameTest(template = "empty", batch = "comms_alarm", timeoutTicks = 600)
    public static void guardsTellTheGroup(GameTestHelper t) {
        Groups.Place place = place(t, 903);
        BusTests.floor(t);
        var level = t.getLevel();
        for (int i = 0; i < 2; i++) Guard.post(level, t.absolutePos(new BlockPos(4 + 6 * i, 2, 3)), true, place.site().id());
        Guard.post(level, t.absolutePos(new BlockPos(7, 2, 13)), false, Guard.NOWHERE);
        t.getEntities(Guards.GUARD.get()).stream().filter(guard -> guard.site() == Guard.NOWHERE).forEach(guard -> guard.faction("others"));
        // They may all look the other way at first
        t.runAfterDelay(20, () -> {
            List<Guard> all = t.getEntities(Guards.GUARD.get());
            Guard enemy = all.stream().filter(guard -> guard.site() == Guard.NOWHERE).findFirst().orElseThrow();
            all.stream().filter(guard -> guard != enemy).forEach(guard -> guard.hurt(t.getLevel().damageSources().mobAttack(enemy), 1));
        });
        t.onEachTick(() -> t.getEntities(Guards.GUARD.get()).forEach(guard -> guard.setHealth(guard.getMaxHealth())));
        t.startSequence().thenWaitUntil(() -> t.assertTrue(!Comms.of(level).alarms(place.group(), level.getDayTime()).isEmpty(), "Nobody hears of it")).thenIdle(100).thenExecute(() -> {
            List<Traffic.Alarm> alarms = Comms.of(level).alarms(place.group(), level.getDayTime());
            t.assertTrue(alarms.size() == 1 && alarms.getFirst().site() == place.site().id(), "They heard of " + alarms);
            t.getEntities(Guards.GUARD.get()).forEach(Guard::discard);
        }).thenSucceed();
    }

    /** What the group wrote since the computer was made is on it a little later, and the rest of the group hears of an attack. */
    @GameTest(template = "empty", batch = "comms_mail", timeoutTicks = 1000)
    public static void mailKeepsComing(GameTestHelper t) {
        place(t, 902);
        Groups.Place place = Groups.of(t.getLevel()).place(9021), other = Groups.of(t.getLevel()).place(9022);
        BusTests.floor(t);
        BusTests.generator(t);
        var level = t.getLevel();
        long now = level.getDayTime(), since = now - Traffic.DAY;
        Comms.of(level).alarm(level, other, "the north gate", 1, now - Traffic.DAY / 2);
        CompoundTag saved = BusTests.settings("disk", "hdd", "name", "desk", ComputerMachine.POST, new Comms.Box(place.site().id(), "store", 1, since).toString());
        Terminal terminal = BusTests.terminal(t, new BlockPos(8, 2, 12), saved);
        t.startSequence().thenWaitUntil(() -> t.assertTrue(Comms.Box.read(terminal.setting(ComputerMachine.POST)).since() >= now, "No mail came")).thenExecute(() -> {
            List<Mail> sent = place.traffic().between(since, now).stream().filter(mail -> mail.in(place.site().id(), Home.duties(place.site(), "store"))).toList();
            t.assertTrue(!sent.isEmpty(), "Nobody wrote anything for a day");
            terminal.act(ComputerMachine.Action.TYPE, "clear; ls /home/log; cat /home/mail/* | grep -c 'north gate'; ls /home/mail | tail -2; echo done");
        }).thenWaitUntil(() -> {
            String shown = String.join("\n", terminal.current().lines());
            if (shown.contains("done") && shown.contains("\n0\n")) terminal.act(ComputerMachine.Action.TYPE, "clear; ls /home/log; cat /home/mail/* | grep -c 'north gate'; ls /home/mail | tail -2; echo done");
            t.assertTrue(shown.contains("cycle-") && shown.contains("done") && !shown.contains("\n0\n"), "Nobody wrote a log, or nobody heard about the attack: " + shown);
        }).thenSucceed();
    }

    /** Every place has one dish, on the network of its group. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void everyPlaceHasADish(GameTestHelper t) {
        for (long seed = 0; seed < 6; seed++) {
            for (Plan.Kind kind : Plan.Kind.values()) for (int size = Plan.FEWEST; size <= Plan.MOST; size++) dish(t, kind + " of " + size, Plan.warehouse(kind, size, RandomSource.create(seed)));
            for (CompoundKind kind : CompoundKind.values()) dish(t, kind.getSerializedName(), kind.plan(kind.largest, RandomSource.create(seed)));
        }
        t.succeed();
    }

    private static void dish(GameTestHelper t, String where, Plan plan) {
        List<String> networks = plan.spots().stream().flatMap(spot -> Part.get(spot.part()).blocks().stream()).filter(block -> block.state().is(Content.DISH.get())).map(block -> block.settings() == null ? "" : block.settings().getString(Dish.NETWORK)).toList();
        t.assertValueEqual(networks, List.of("{group}"), "dishes of a " + where);
    }

    /** Reports say where something happened. */
    @GameTest(template = "empty")
    public static void attacksHaveAPlace(GameTestHelper t) {
        t.assertValueEqual(Comms.where(new BlockPos(3, 1, -4)), "the center", "the middle");
        t.assertValueEqual(Comms.where(new BlockPos(2, 1, -40)), "the north side", "the north");
        t.assertValueEqual(Comms.where(new BlockPos(40, 3, 1)), "the east side", "the east");
        t.assertValueEqual(Comms.where(new BlockPos(-30, 3, 30)), "the southwest side", "the southwest");
        t.assertValueEqual(Comms.where(new BlockPos(0, 1 - 2 * Deep.LEVEL, 30)), "level 2", "two levels down");
        t.succeed();
    }
}
