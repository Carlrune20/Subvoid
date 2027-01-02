package subvoid.dev;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Bullets;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Mods;
import subvoid.mod.arms.Past;
import subvoid.mod.content.Arms;
import subvoid.mod.content.Content;
import subvoid.mod.content.Terminal;
import subvoid.mod.content.Building;
import subvoid.mod.content.Structures.ContainerDoor;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.guard.AlarmEvent;
import subvoid.mod.guard.Guard;
import subvoid.mod.guard.Guards;
import subvoid.sim.arms.Gun;
import subvoid.sim.arms.Mod;

/** Guards and what they do. Each test has a batch of its own, because guards see and hear those of the tests next to them. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class GuardTests {
    private static final BlockPos FAR = new BlockPos(5, 2, 14);

    private GuardTests() {}

    /** Someone who looks to the north, where the player is. */
    private static Guard guard(GameTestHelper t, BlockPos at, boolean leader) {
        Guard guard = t.spawn(Guards.GUARD.get(), at);
        guard.lead(leader);
        guard.outfit("rifleman");
        guard.home(t.absolutePos(at));
        guard.setYRot(180);
        guard.setYBodyRot(180);
        guard.setYHeadRot(180);
        return guard;
    }

    private static String speech(Guard guard) { return guard.speech() instanceof Component words && words.getContents() instanceof TranslatableContents said ? said.getKey().replace("subvoid.guard.call.", "").replaceAll("\\.\\d", "") : ""; }

    /** Builds a wall across, two blocks high. */
    private static void wall(GameTestHelper t, int z, int from, int to, int high) { for (int x = from; x <= to; x++) for (int y = 0; y < high; y++) t.setBlock(x, 2 + y, z, Content.CONCRETE.get()); }

    @GameTest(template = "empty", batch = "guard_sees", timeoutTicks = 400)
    public static void aGuardCallsOutAndShoots(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Guard guard = guard(t, FAR, false);
        TreeSet<String> said = new TreeSet<>();
        t.onEachTick(() -> said.add(speech(guard)));
        t.assertTrue(guard.mood().equals("calm"), "It starts out " + guard.mood());
        t.succeedWhen(() -> {
            t.assertTrue(said.contains("contact"), "It said " + said);
            t.assertTrue(player.getHealth() < 100, "Nobody was hit, and the guard is " + guard.mood());
            BodyTests.leave(player);
        });
    }

    @GameTest(template = "empty", batch = "guard_behind")
    public static void nobodySeesBehindTheirBack(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Guard guard = guard(t, FAR, false);
        guard.setNoAi(true);
        guard.setYRot(0);
        guard.setYBodyRot(0);
        guard.setYHeadRot(0);
        t.runAfterDelay(1, () -> guard.setNoAi(false));
        t.runAfterDelay(40, () -> {
            t.assertTrue(guard.mood().equals("calm"), "It is " + guard.mood());
            BodyTests.leave(player);
            t.succeed();
        });
    }

    /** A mate behind a wall sees nothing, but hears where the enemy is. */
    @GameTest(template = "empty", batch = "guard_tells", timeoutTicks = 200)
    public static void matesHearWhereTheEnemyIs(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        for (int y = 2; y < 6; y++) for (int x = 9; x < 16; x++) for (int z = 8; z < 16; z++) if (x == 9 || x == 15 || z == 8 || z == 15) t.setBlock(x, y, z, Content.CONCRETE.get());
        Guard mate = guard(t, new BlockPos(12, 2, 12), false);
        t.runAfterDelay(30, () -> {
            t.assertTrue(mate.mood().equals("calm"), "The mate knows already");
            guard(t, FAR, false);
        });
        t.succeedWhen(() -> {
            t.assertTrue(mate.mood().equals("fighting"), "The mate is " + mate.mood());
            BodyTests.leave(player);
        });
    }

    /** There is one low wall and one high one. Behind either they cannot be seen while they hide. */
    @GameTest(template = "empty", batch = "guard_cover", timeoutTicks = 500)
    public static void guardsHideAndComeOutAgain(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Guard guard = guard(t, FAR, false);
        wall(t, 11, 2, 4, 1);
        wall(t, 11, 7, 9, 2);
        int[] hidden = {0}, out = {0}, times = {0};
        boolean[] before = {false};
        t.onEachTick(() -> {
            player.setHealth(100);
            if (!guard.mood().equals("fighting")) return;
            boolean hides = !player.hasLineOfSight(guard);
            if (hides) hidden[0]++;
            else out[0]++;
            if (hides != before[0]) times[0]++;
            before[0] = hides;
        });
        t.runAfterDelay(450, () -> {
            t.assertTrue(hidden[0] > 80 && out[0] > 80 && times[0] >= 4, "Hidden for " + hidden[0] + " ticks, out for " + out[0] + ", changed " + times[0] + " times");
            BodyTests.leave(player);
            t.succeed();
        });
    }

    @GameTest(template = "empty", batch = "guard_leader", timeoutTicks = 200)
    public static void theDeathOfTheLeaderCausesPanic(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Guard leader = guard(t, FAR, true);
        List<Guard> mates = new ArrayList<>();
        for (int x : new int[] {8, 11}) mates.add(guard(t, FAR.atY(2).east(x - 5), false));
        t.assertTrue(Arms.visor(leader.getItemBySlot(EquipmentSlot.HEAD)) == Guard.RED && leader.leader(), "The leader has no red visor");
        TreeSet<String> said = new TreeSet<>();
        t.onEachTick(() -> {
            player.setHealth(100);
            mates.forEach(mate -> said.add(speech(mate)));
        });
        t.runAfterDelay(30, () -> {
            leader.invulnerableTime = 0;
            leader.hurt(player.damageSources().playerAttack(player), 1000);
        });
        t.runAfterDelay(35, () -> {
            for (Guard mate : mates) t.assertTrue(mate.panics() && mate.mood().equals("fighting"), "A mate is " + mate.mood() + (mate.panics() ? "" : " and keeps calm"));
            t.assertTrue(said.contains("leader_down"), "They said " + said);
            BodyTests.leave(player);
            t.succeed();
        });
    }

    /** They stand in one line, and none of them is hurt by the others. */
    @GameTest(template = "empty", batch = "guard_line", timeoutTicks = 300)
    public static void guardsDoNotShootEachOther(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        List<Guard> line = List.of(guard(t, FAR, true), guard(t, FAR.north(2), false), guard(t, FAR.north(4), false));
        t.onEachTick(() -> player.setHealth(100));
        t.runAfterDelay(250, () -> {
            for (Guard guard : line) t.assertTrue(guard.getHealth() == 100, "One of them has only " + guard.getHealth());
            t.assertTrue(line.stream().mapToInt(guard -> Guns.loaded(guard.getMainHandItem()).shots()).max().orElse(0) > 0, "Nobody shoots");
            BodyTests.leave(player);
            t.succeed();
        });
    }

    @GameTest(template = "empty", batch = "guard_factions", timeoutTicks = 600)
    public static void factionsFightEachOther(GameTestHelper t) {
        BusTests.floor(t);
        Guard one = guard(t, new BlockPos(5, 2, 13), false), other = guard(t, new BlockPos(5, 2, 4), false);
        other.faction("raiders");
        t.succeedWhen(() -> t.assertTrue(!one.isAlive() || !other.isAlive(), "Both live, one is " + one.mood() + " and the other " + other.mood()));
    }

    /** In a dark hut with a lamp that is off, a guard finds the switch. */
    @GameTest(template = "empty", batch = "guard_light", timeoutTicks = 900)
    public static void guardsSwitchOnTheLight(GameTestHelper t) {
        BlockPos button = new BlockPos(12, 3, 3), lamp = new BlockPos(12, 3, 9);
        BusTests.floor(t);
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 2; y <= 6; y++) if (x == 0 || x == 15 || z == 0 || z == 15 || y == 6) t.setBlock(x, y, z, Content.CONCRETE.get());
        BusTests.generator(t);
        BusTests.onWall(t, lamp, Content.LAMP.get());
        BusTests.connect(t, new BlockPos(2, 2, 2), "power", lamp, "power", 2_000_000);
        BusTests.onWall(t, button, Content.SWITCH.get());
        BusTests.connect(t, button, "data", lamp, "data", 256);
        t.startSequence().thenIdle(25).thenExecute(() -> BusTests.active(t, lamp, false)).thenExecute(() -> guard(t, new BlockPos(6, 2, 8), false)).thenWaitUntil(() -> BusTests.active(t, lamp, true)).thenSucceed();
    }

    /** The way of the patrol leads through an iron door, which only opens with a button. */
    @GameTest(template = "empty", batch = "guard_door", timeoutTicks = 900)
    public static void guardsOpenDoorsWithButtons(GameTestHelper t) {
        BusTests.floor(t);
        for (int x = 0; x < 16; x++) for (int y = 2; y < 6; y++) t.setBlock(x, y, 8, Content.CONCRETE.get());
        BlockPos door = new BlockPos(6, 2, 8);
        t.setBlock(door, Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH));
        t.setBlock(door.above(), Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        t.setBlock(7, 3, 9, Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACING, Direction.SOUTH));
        Guard guard = guard(t, new BlockPos(6, 2, 13), false);
        guard.route(List.of(t.absolutePos(new BlockPos(6, 2, 3))));
        t.succeedWhen(() -> t.assertTrue(south(t, guard) < 7, "It is still at " + south(t, guard)));
    }

    /** The two leaves of a steel door open for a guard and shut again behind them. */
    @GameTest(template = "empty", batch = "guard_heavy_door", timeoutTicks = 900)
    public static void guardsUseContainerDoors(GameTestHelper t) {
        BusTests.floor(t);
        for (int x = 0; x < 16; x++) for (int y = 2; y < 6; y++) t.setBlock(x, y, 8, Content.CONCRETE.get());
        BlockPos door = new BlockPos(6, 2, 8);
        var leaf = Building.CONTAINER_DOOR.get().defaultBlockState();
        for (int y = 0; y < 2; y++) {
            t.setBlock(door.above(y), leaf.setValue(ContainerDoor.HINGE, DoorHingeSide.RIGHT));
            t.setBlock(door.offset(1, y, 0), leaf.setValue(ContainerDoor.HINGE, DoorHingeSide.LEFT));
        }
        Guard guard = guard(t, new BlockPos(6, 2, 13), false);
        guard.route(List.of(t.absolutePos(new BlockPos(6, 2, 3))));
        t.startSequence().thenWaitUntil(() -> t.assertTrue(t.getBlockState(door.above()).getValue(ContainerDoor.OPEN), "The door is shut"))
                .thenWaitUntil(() -> t.assertTrue(south(t, guard) < 7, "It is still at " + south(t, guard)))
                .thenWaitUntil(() -> t.assertTrue(!t.getBlockState(door.above()).getValue(ContainerDoor.OPEN), "The door is still open")).thenSucceed();
    }

    /** Nobody stays right at a wall, or their arms would stick out on the other side. */
    @GameTest(template = "empty", batch = "guard_walls")
    public static void guardsKeepAwayFromWalls(GameTestHelper t) {
        BusTests.floor(t);
        for (int z = 4; z < 12; z++) for (int y = 2; y < 5; y++) t.setBlock(6, y, z, Content.CONCRETE.get());
        Guard guard = guard(t, new BlockPos(7, 2, 8), false);
        double wall = t.absolutePos(new BlockPos(7, 2, 8)).getX();
        guard.setPos(wall + 0.3, guard.getY(), guard.getZ());
        t.startSequence().thenIdle(20).thenExecute(() -> t.assertTrue(guard.getX() - wall > 0.42, "It is " + (guard.getX() - wall) + " from the wall")).thenSucceed();
    }

    /** Whoever kneels can be hit where they are seen: in the head, but not over it or in front of it. */
    @GameTest(template = "empty", batch = "guard_kneels")
    public static void kneelingGuardsCanBeHit(GameTestHelper t) {
        BusTests.floor(t);
        Guard guard = guard(t, new BlockPos(8, 2, 8), false);
        guard.setNoAi(true);
        guard.setPose(net.minecraft.world.entity.Pose.CROUCHING);
        Gun gun = Guns.gun(new ItemStack(GunTests.item("cs_cr3")));
        t.startSequence().thenIdle(3).thenExecute(() -> {
            var player = t.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            for (double[] shot : new double[][] {{1, 0, 1}, {0.6, 0, 1}, {1.25, 0, 0}, {1, 0.6, 0}}) {
                Vec3 from = guard.position().add(-4, shot[0], shot[1]);
                boolean struck = Bullets.fly(t.getLevel(), player, gun, 1, from, new Vec3(1, 0, 0), Past.Moment::of).struck().stream().anyMatch(hit -> hit.body() == guard);
                t.assertTrue(struck == (shot[2] == 1), "A bullet " + shot[0] + " up and " + shot[1] + " aside " + (struck ? "struck" : "missed"));
            }
        }).thenSucceed();
    }

    /** Guards who come with a building are dressed and armed, and only one of them leads. */
    @GameTest(template = "empty", batch = "guard_post")
    public static void guardsComeWithBuildings(GameTestHelper t) {
        BusTests.floor(t);
        for (int i = 0; i < 5; i++) Guard.post(t.getLevel(), t.absolutePos(new BlockPos(3 + 2 * i, 2, 8)), i == 2);
        t.startSequence().thenIdle(10).thenExecute(() -> {
            List<Guard> all = t.getEntities(Guards.GUARD.get());
            t.assertTrue(all.size() == 5 && all.stream().filter(Guard::leader).count() == 1, "There are " + all.size() + " with " + all.stream().filter(Guard::leader).count() + " leaders");
            t.assertTrue(all.stream().allMatch(guard -> Guns.gun(guard.getMainHandItem()) != null && !guard.getItemBySlot(EquipmentSlot.HEAD).isEmpty()), "Someone has no gun or no helmet");
        }).thenSucceed();
    }

    /** Whoever hears the alarm runs to the terminal, which has a script for it. */
    @GameTest(template = "empty", batch = "guard_computer", timeoutTicks = 1200)
    public static void guardsRaiseTheAlarmOnComputers(GameTestHelper t) {
        BlockPos at = new BlockPos(8, 2, 12);
        BusTests.floor(t);
        BusTests.generator(t);
        Terminal terminal = BusTests.terminal(t, at, BusTests.settings("disk", "hdd", "/usr/bin/alarm", "echo ALARM IS ON"));
        Guard guard = guard(t, new BlockPos(5, 2, 12), false);
        t.startSequence().thenWaitUntil(() -> t.assertTrue(terminal.waits(), "Nobody can type on the terminal")).thenExecute(() -> t.assertTrue(guard.raiseAlarm(), "The guard finds no computer"))
                .thenWaitUntil(() -> t.assertTrue(terminal.current().lines().stream().anyMatch(line -> line.contains("ALARM IS ON")), "It shows " + terminal.current().lines())).thenSucceed();
    }

    /** What is fitted to a gun stays on it, and counts. */
    @GameTest(template = "empty", batch = "guard_mods")
    public static void whatIsFittedChangesTheGun(GameTestHelper t) {
        ItemStack gun = new ItemStack(GunTests.item("cs_cr3"));
        double before = Guns.gun(gun).aim().spread();
        Guns.fit(gun, new Mods(java.util.Set.of(Mod.LASER, Mod.SCOPE), 0xFF0000));
        t.assertTrue(Guns.gun(gun).aim().spread() < before && Guns.gun(gun).aim().zoom() == 3, "The gun is as before");
        var registries = t.getLevel().registryAccess();
        ItemStack loaded = ItemStack.parse(registries, gun.save(registries)).orElseThrow();
        t.assertTrue(Guns.mods(loaded).equals(Guns.mods(gun)) && Guns.mods(loaded).laser() == 0xFF0000, "It lost what was fitted: " + Guns.mods(loaded));
        t.succeed();
    }

    /** They come back from a save as who they were. */
    @GameTest(template = "empty", batch = "guard_saves")
    public static void guardsAreSaved(GameTestHelper t) {
        BusTests.floor(t);
        Guard guard = guard(t, FAR, true), again = Guards.GUARD.get().create(t.getLevel());
        guard.route(List.of(new BlockPos(1, 2, 3)));
        guard.visor(0x37C8FF);
        again.load(guard.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
        t.assertTrue(again.leader() && Arms.visor(again.getItemBySlot(EquipmentSlot.HEAD)) == 0x37C8FF && again.getName().equals(guard.getName()) && ItemStack.matches(again.getMainHandItem(), guard.getMainHandItem()), "It came back as someone else");
        t.assertTrue(again.saveWithoutId(new net.minecraft.nbt.CompoundTag()).contains("Route"), "It forgot its route");
        t.succeed();
    }

    /** Two closed rooms with a doorway between them. The player is in the north one. */
    private static ServerPlayer rooms(GameTestHelper t, int door) {
        ServerPlayer player = BodyTests.player(t);
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 2; y < 5; y++) if (x == 0 || x == 15 || z == 0 || z == 15 || z == 8 && (x != door || y > 3)) t.setBlock(x, y, z, Content.CONCRETE.get());
        player.moveTo(t.absoluteVec(new BlockPos(12, 2, 3).getBottomCenter()));
        return player;
    }

    /** How far south in the test someone is, whichever way the test was turned. */
    private static int south(GameTestHelper t, Guard guard) {
        BlockPos zero = t.absolutePos(BlockPos.ZERO), step = t.absolutePos(new BlockPos(0, 0, 1)).subtract(zero), way = guard.blockPosition().subtract(zero);
        return way.getX() * step.getX() + way.getZ() * step.getZ();
    }

    /** Takes away those of other tests, who would count as the same site. */
    private static void alone(GameTestHelper t) { t.getLevel().getEntitiesOfClass(Guard.class, new net.minecraft.world.phys.AABB(t.absolutePos(BlockPos.ZERO)).inflate(200)).forEach(Guard::discard); }

    private static int shots(Guard guard) { return Guns.loaded(guard.getMainHandItem()).shots(); }

    /** They know where the enemy is, but there is a wall between. */
    @GameTest(template = "empty", batch = "guard_through_walls", timeoutTicks = 400)
    public static void nobodyShootsAtWalls(GameTestHelper t) {
        alone(t);
        ServerPlayer player = rooms(t, 20);
        List<Guard> guards = List.of(guard(t, new BlockPos(12, 2, 12), true), guard(t, new BlockPos(9, 2, 12), false), guard(t, new BlockPos(5, 2, 12), false));
        t.onEachTick(() -> {
            player.setHealth(100);
            // Someone keeps calling out where they are
            if (t.getTick() % 40 == 10) for (Guard guard : guards) {
                guard.invulnerableTime = 0;
                guard.hurt(player.damageSources().playerAttack(player), 0.1f);
            }
        });
        List<Integer> before = guards.stream().map(GuardTests::shots).toList();
        t.runAfterDelay(300, () -> {
            t.assertTrue(guards.stream().anyMatch(guard -> !guard.mood().equals("calm")), "They do not know about the enemy");
            for (int i = 0; i < 3; i++) t.assertTrue(shots(guards.get(i)) == before.get(i), "Someone shot " + (shots(guards.get(i)) - before.get(i)) + " times at a wall");
            BodyTests.leave(player);
            t.succeed();
        });
    }

    /** Two of them die in a doorway. The others stay out of it. */
    @GameTest(template = "empty", batch = "guard_funnel", timeoutTicks = 700)
    public static void nobodyFollowsTheDeadThroughADoor(GameTestHelper t) {
        alone(t);
        ServerPlayer player = rooms(t, 3);
        List<Guard> mates = List.of(guard(t, new BlockPos(6, 2, 12), true), guard(t, new BlockPos(9, 2, 13), false), guard(t, new BlockPos(12, 2, 12), false));
        List<Guard> first = List.of(guard(t, new BlockPos(3, 2, 9), false), guard(t, new BlockPos(3, 2, 8), false));
        TreeSet<String> said = new TreeSet<>();
        t.onEachTick(() -> {
            player.setHealth(100);
            mates.forEach(mate -> said.add(speech(mate)));
            if (t.getTick() > 20) for (Guard mate : mates) t.assertTrue(south(t, mate) > 8, "Someone went in after " + t.getTick() + " ticks, and is " + mate.mood() + " at " + south(t, mate) + ". They said " + said);
        });
        t.runAfterDelay(15, () -> first.forEach(guard -> {
            guard.invulnerableTime = 0;
            guard.hurt(player.damageSources().playerAttack(player), 10000);
        }));
        t.runAfterDelay(560, () -> {
            t.assertTrue(said.contains("funnel"), "They said " + said);
            BodyTests.leave(player);
            t.succeed();
        });
    }

    /** Nobody has died there yet, so they go in, but not one after the other. */
    @GameTest(template = "empty", batch = "guard_push", timeoutTicks = 1200)
    public static void theyGoInTogether(GameTestHelper t) {
        alone(t);
        ServerPlayer player = rooms(t, 3);
        List<Guard> guards = List.of(guard(t, new BlockPos(12, 2, 12), true), guard(t, new BlockPos(9, 2, 13), false), guard(t, new BlockPos(6, 2, 12), false), guard(t, new BlockPos(12, 2, 10), false));
        long[] in = new long[4];
        TreeSet<String> said = new TreeSet<>();
        t.onEachTick(() -> {
            player.setHealth(100);
            guards.forEach(guard -> said.add(speech(guard)));
            for (int i = 0; i < 4; i++) if (in[i] == 0 && south(t, guards.get(i)) <= 8) in[i] = t.getTick();
        });
        t.runAfterDelay(10, () -> guards.getFirst().hurt(player.damageSources().playerAttack(player), 0.1f));
        t.succeedWhen(() -> {
            long[] inside = java.util.Arrays.stream(in).filter(tick -> tick > 0).sorted().toArray();
            t.assertTrue(inside.length >= 3, inside.length + " went in. They said " + said);
            t.assertTrue(inside[2] - inside[0] < 60, "They went in at " + java.util.Arrays.toString(inside));
            BodyTests.leave(player);
        });
    }

    /** The guard at the terminal opens and shuts a door that they are not near, when the leader asks. */
    @GameTest(template = "empty", batch = "guard_control", timeoutTicks = 2400)
    public static void someoneAtTheDeskWorksTheDoors(GameTestHelper t) {
        BlockPos at = new BlockPos(13, 2, 13), drive = new BlockPos(6, 5, 8), shift = drive.north(), motor = shift.north(), button = new BlockPos(10, 3, 9);
        alone(t);
        BusTests.floor(t);
        BusTests.generator(t);
        BusTests.terminal(t, at, BusTests.settings("disk", "hdd"));
        for (int x = 6; x <= 7; x++) for (int y = 2; y <= 4; y++) t.setBlock(x, y, 8, Content.STEEL_PLATE.get());
        subvoid.mod.wiring.Welds.add(t.getLevel(), subvoid.blueprint.Area.between(subvoid.mod.Convert.key(t.absolutePos(new BlockPos(6, 2, 8))), subvoid.mod.Convert.key(t.absolutePos(new BlockPos(7, 4, 8)))));
        t.setBlock(drive, Content.DOOR_DRIVE.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.SOUTH));
        BusTests.machine(t, drive).configure("slide", "left");
        for (int y = 2; y < motor.getY(); y++) t.setBlock(motor.atY(y), Content.CONCRETE.get());
        t.setBlock(shift, Content.GEARSHIFT.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.SOUTH));
        t.setBlock(motor, Content.MOTOR.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.SOUTH));
        BusTests.connect(t, new BlockPos(2, 2, 2), "power", motor, "power", 2_000_000);
        BusTests.onWall(t, button, Content.SWITCH.get());
        BusTests.connect(t, button, "data", shift, "data", 256);
        Guard operator = guard(t, new BlockPos(12, 2, 11), false), leader = guard(t, new BlockPos(3, 2, 13), true);
        guard(t, new BlockPos(3, 2, 11), false).route(List.of(t.absolutePos(new BlockPos(3, 2, 11))));
        boolean[] open = new boolean[2];
        t.startSequence().thenWaitUntil(() -> t.assertTrue(operator.operator(), "Nobody is at the desk. The terminal " + (((subvoid.mod.content.ComputerMachine) BusTests.machine(t, at)).waits() ? "waits" : "is busy") + ", and the guard is " + operator.mood() + " after " + operator.tickCount))
                .thenExecute(() -> open[0] = BusTests.machine(t, drive).reading().startsWith("open"))
                .thenWaitUntil(() -> t.assertTrue(open[1] |= leader.askControl(!open[0]), "Nobody answers"))
                .thenWaitUntil(() -> t.assertTrue(BusTests.machine(t, drive).reading().startsWith(open[0] ? "closed" : "open"), "The door is " + BusTests.machine(t, drive).reading())).thenSucceed();
    }

    /** One alarm for the whole site, however many of them call it in. */
    @GameTest(template = "empty", batch = "guard_alarm", timeoutTicks = 400)
    public static void theRadioRaisesOneAlarm(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        alone(t);
        List<AlarmEvent> alarms = new ArrayList<>();
        java.util.function.Consumer<AlarmEvent> listener = alarms::add;
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(AlarmEvent.class, listener);
        guard(t, FAR, true);
        guard(t, FAR.east(4), true);
        t.onEachTick(() -> player.setHealth(100));
        t.runAfterDelay(300, () -> {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);
            BodyTests.leave(player);
            t.assertTrue(alarms.size() == 1, alarms.size() + " alarms");
            t.succeed();
        });
    }

    /** A window is no wall: they see who is behind it, and shoot. Armored glass they only look through. */
    @GameTest(template = "empty", batch = "guard_windows", timeoutTicks = 500)
    public static void glassIsNoWall(GameTestHelper t) {
        alone(t);
        ServerPlayer player = rooms(t, 20);
        for (int x = 1; x < 15; x++) for (int y = 2; y < 5; y++) t.setBlock(x, y, 8, Building.WIRE_GLASS.get());
        Guard guard = guard(t, new BlockPos(12, 2, 13), false);
        int before = shots(guard);
        t.onEachTick(() -> player.setHealth(100));
        t.succeedWhen(() -> {
            t.assertTrue(guard.mood().equals("fighting") && shots(guard) > before, "It is " + guard.mood() + " and shot " + (shots(guard) - before) + " times");
            BodyTests.leave(player);
        });
    }
}
