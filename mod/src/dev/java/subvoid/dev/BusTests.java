package subvoid.dev;

import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.api.Frame;
import subvoid.api.Gear;
import subvoid.api.PortKey;
import subvoid.api.Wire;
import subvoid.blueprint.Area;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Content;
import subvoid.mod.content.Disks;
import subvoid.mod.content.GearCase;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Terminal;
import subvoid.mod.wiring.Welds;
import subvoid.mod.wiring.WireStorage;
import subvoid.mod.wiring.Wiring;
import subvoid.sim.BusNetwork;
import subvoid.sim.hardware.Part;
import subvoid.sim.shell.Disk;

/** The bus network running in a real world. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class BusTests {
    private static final BlockPos SOURCE = new BlockPos(2, 2, 2), LAMP = new BlockPos(12, 3, 9);
    /** Long enough for a switch's once-a-second message to arrive. */
    private static final int SETTLE = 25;

    private BusTests() {}

    @GameTest(template = "empty")
    public static void generatorLightsLamp(GameTestHelper t) {
        lampAndGenerator(t);
        t.startSequence().thenIdle(3).thenExecute(() -> active(t, LAMP, true))
                .thenExecute(() -> machine(t, SOURCE).use()).thenIdle(3).thenExecute(() -> active(t, LAMP, false)).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void wireGoesThroughATrenchAndIsCutAtABuriedPort(GameTestHelper t) {
        lampAndGenerator(t);
        t.startSequence().thenIdle(3).thenExecute(() -> active(t, LAMP, true)).thenExecute(() -> {
            for (int x = 0; x < 16; x++) for (int z = 4; z < 8; z++) t.setBlock(x, 1, z, Blocks.AIR);
        }).thenIdle(3).thenExecute(() -> active(t, LAMP, true)).thenExecute(() -> bury(t, Content.CONCRETE.get())).thenIdle(3).thenExecute(() -> {
            active(t, LAMP, false);
            t.assertTrue(wires(t).size() == 1 && wires(t).getFirst().b().port().isEmpty(), "The end at the generator should be left: " + wires(t));
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void wireMovesAsideForABlock(GameTestHelper t) {
        lampAndGenerator(t);
        t.startSequence().thenIdle(3).thenExecute(() -> {
            var cells = wires(t).getFirst().cells();
            t.getLevel().setBlockAndUpdate(Convert.pos(cells.get(cells.size() / 2).block()), Content.CONCRETE.get().defaultBlockState());
        }).thenIdle(3).thenExecute(() -> active(t, LAMP, true)).thenExecute(() -> {
            // It stays connected when the block goes away again too. Something on its port cuts it.
            var cells = wires(t).getFirst().cells();
            t.getLevel().setBlockAndUpdate(Convert.pos(cells.get(cells.size() / 2).block()).above(), Blocks.AIR.defaultBlockState());
            bury(t, Content.CONCRETE.get());
        }).thenIdle(3).thenExecute(() -> active(t, LAMP, false)).thenSucceed();
    }

    /** Orders that come at any moment, faster than the door can follow. It must always end where it belongs. */
    @GameTest(template = "empty", timeoutTicks = 1000)
    public static void doorEndsWhereItShould(GameTestHelper t) {
        BlockPos drive = new BlockPos(8, 5, 8);
        floor(t);
        generator(t);
        // Four blocks wide, with the drive above the second. It opens to the west, seen from the south.
        for (int x = 7; x <= 10; x++) for (int y = 2; y <= 4; y++) t.setBlock(x, y, 8, Content.STEEL_PLATE.get());
        Welds.add(t.getLevel(), Area.between(Convert.key(t.absolutePos(new BlockPos(7, 2, 8))), Convert.key(t.absolutePos(new BlockPos(10, 4, 8)))));
        // The wall above, and beside the space that the door needs. The wire may run along the door at first, and then has to move.
        for (int x = 0; x < 16; x++) for (int y = 2; y <= 6; y++) if (y >= 5 || x < 2 || x > 10) t.setBlock(x, y, 8, Content.CONCRETE.get());
        t.setBlock(drive, Content.DOOR_DRIVE.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.SOUTH));
        connect(t, SOURCE, "power", drive, "power", 2_000_000);
        Random random = new Random(4);
        GameTestSequence s = t.startSequence().thenIdle(15);
        for (int i = 0; i < 40; i++) {
            String on = String.valueOf(random.nextInt(2));
            s.thenExecute(() -> machine(t, drive).receive("data", new Frame("test", "door", Frame.SET, on))).thenIdle(1 + random.nextInt(12));
        }
        for (String on : List.of("1", "0", "1")) s.thenExecute(() -> machine(t, drive).receive("data", new Frame("test", "door", Frame.SET, on))).thenIdle(80).thenExecute(() -> {
            t.assertTrue(machine(t, drive).reading().equals(on.equals("1") ? "open" : "closed"), "The door is " + machine(t, drive).reading());
            for (int x = 1; x < 15; x++) t.assertTrue(t.getBlockState(new BlockPos(x, 3, 8)).is(Content.STEEL_PLATE.get()) == (on.equals("1") ? x >= 3 && x <= 6 : x >= 7 && x <= 10), "Order " + on + ", wrong at " + x);
        });
        s.thenSucceed();
    }

    @GameTest(template = "empty")
    public static void switchControlsLampOverDataWire(GameTestHelper t) {
        BlockPos button = new BlockPos(12, 3, 3);
        lampAndGenerator(t);
        onWall(t, button, Content.SWITCH.get());
        connect(t, button, "data", LAMP, "data", 256);
        t.startSequence().thenIdle(SETTLE).thenExecute(() -> active(t, LAMP, false))
                .thenExecute(() -> machine(t, button).use()).thenIdle(3).thenExecute(() -> active(t, LAMP, true)).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void batteryKeepsLampLit(GameTestHelper t) {
        BlockPos battery = new BlockPos(6, 2, 2);
        lampAndGenerator(t);
        t.setBlock(battery, Content.BATTERY.get().defaultBlockState());
        connect(t, SOURCE, "power", battery, "power", 2_000_000);
        t.startSequence().thenIdle(20).thenExecute(() -> machine(t, SOURCE).use())
                .thenIdle(20).thenExecute(() -> active(t, LAMP, true)).thenSucceed();
    }

    /** A player fills a gear case with clicks, and gets everything back. */
    @GameTest(template = "empty")
    public static void gearsGoOnPinsByHand(GameTestHelper t) {
        BlockPos at = new BlockPos(8, 2, 8);
        t.setBlock(at, Content.GEAR_CASE.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.EAST));
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        Gear large = Gear.of("basic_large"), small = Gear.of("military_small");
        GearCase gears = (GearCase) machine(t, at);
        t.startSequence().thenExecute(() -> {
            click(t, player, at, 4, Content.gear(large));
            click(t, player, at, 5, Content.gear(small));
            t.assertTrue(player.getMainHandItem().isEmpty(), "The gear is still in the hand");
            t.assertTrue(gears.joins().stream().anyMatch(join -> join.b().equals("right") && join.ratio() == -2), "The gears make " + gears.joins());
            // No room for more large ones on this pin than one in front. Then the pin is full.
            click(t, player, at, 5, Content.gear(large));
            click(t, player, at, 5, Content.gear(large));
            t.assertTrue(player.getMainHandItem().getCount() == 1 && gears.gear(5, 1).gear.equals(large), "A third gear went on the pin");
            for (int i = 0; i < 2; i++) click(t, player, at, 5, ItemStack.EMPTY);
            click(t, player, at, 4, ItemStack.EMPTY);
            t.assertTrue(gears.joins().size() == 1, "Some gears are left: " + gears.joins());
            for (Gear gear : List.of(large, small)) t.assertTrue(player.getInventory().contains(Content.gear(gear)), "There is no " + gear.id());
        }).thenSucceed();
    }

    /** Clicks on a pin of a gear case that faces east. */
    private static void click(GameTestHelper t, Player player, BlockPos at, int pin, ItemStack hand) {
        // Whatever the player has goes to the back of the inventory, and the item goes into the hand.
        ItemStack before = player.getMainHandItem();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        int free = 9;
        while (!player.getInventory().getItem(free).isEmpty()) free++;
        player.getInventory().setItem(free, before);
        player.setItemInHand(InteractionHand.MAIN_HAND, hand);
        BlockPos world = t.absolutePos(at);
        // The left of the case as people see it is the south.
        Vec3 pinAt = new Vec3(world.getX() + 1, world.getY() + GearCase.y(pin) / 16, world.getZ() + GearCase.x(pin) / 16);
        player.setPos(pinAt.x + 2, pinAt.y - player.getEyeHeight(), pinAt.z);
        BlockHitResult hit = new BlockHitResult(pinAt, Direction.EAST, world, false);
        BlockState state = t.getLevel().getBlockState(world);
        if (!hand.isEmpty()) state.useItemOn(hand, t.getLevel(), player, InteractionHand.MAIN_HAND, hit);
        else state.useWithoutItem(t.getLevel(), player, hit);
    }

    /** Gears on shafts keep their wear when the world is saved, and drop when the shaft breaks. */
    @GameTest(template = "empty")
    public static void shaftsKeepTheirGears(GameTestHelper t) {
        BlockPos at = new BlockPos(8, 2, 8);
        BlockState shaft = Content.SHAFT.get().defaultBlockState();
        t.setBlock(at, shaft);
        ItemStack worn = Content.gear(Gear.of("basic_medium"));
        worn.setDamageValue(40);
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        t.startSequence().thenExecute(() -> {
            machine(t, at).insert(player, worn);
            t.assertTrue(worn.isEmpty() && !machine(t, at).accepts(Content.gear(Gear.of("basic_small"))), "The gear is not on the shaft");
            CompoundTag saved = machine(t, at).saveWithFullMetadata(t.getLevel().registryAccess());
            machine(t, at).loadWithComponents(saved, t.getLevel().registryAccess());
            t.assertTrue(machine(t, at).reading().endsWith("basic medium gear 40% worn"), "The shaft says " + machine(t, at).reading());
            // A large one does not fit beside a medium one.
            t.setBlock(at.east(), shaft);
            ItemStack large = Content.gear(Gear.of("basic_large"));
            machine(t, at.east()).insert(player, large);
            t.assertTrue(large.getCount() == 1, "The gears overlap");
            t.setBlock(at, Blocks.AIR);
            t.assertItemEntityPresent(Content.gear(Gear.of("basic_medium")).getItem(), at, 2);
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void motorTurnsFanThroughShaftAndGearbox(GameTestHelper t) {
        floor(t);
        generator(t);
        BlockPos motor = new BlockPos(4, 2, 8);
        BlockState east = Content.MOTOR.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.EAST);
        t.setBlock(motor, east);
        t.setBlock(motor.east(1), Content.SHAFT.get().defaultBlockState().setValue(MachineBlock.Shaft.AXIS, Direction.Axis.X));
        t.setBlock(motor.east(2), Content.GEARBOX.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.EAST));
        t.setBlock(motor.east(3), Content.FAN.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.EAST));
        connect(t, SOURCE, "power", motor, "power", 2_000_000);
        t.startSequence().thenIdle(5).thenExecute(() -> {
            active(t, motor.east(3), true);
            String fan = machine(t, motor.east(3)).reading(), shaft = machine(t, motor.east(1)).reading();
            t.assertTrue(shaft.startsWith("180 rpm") && fan.startsWith("360 rpm"), "Shaft " + shaft + ", fan " + fan);
        }).thenExecute(() -> t.setBlock(motor.east(1), Blocks.AIR)).thenIdle(3).thenExecute(() -> active(t, motor.east(3), false)).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void weakWireDimsTheMotorAndBurns(GameTestHelper t) {
        BlockPos motor = new BlockPos(12, 2, 9);
        floor(t);
        generator(t);
        t.setBlock(motor, Content.MOTOR.get().defaultBlockState());
        connect(t, SOURCE, "power", motor, "power", 100_000);
        t.startSequence().thenIdle(3).thenExecute(() ->
                t.assertTrue(machine(t, motor).reading().startsWith("100 W of 400 W"), machine(t, motor).reading()))
                .thenIdle(BusNetwork.BURN_TICKS + 5).thenExecute(() -> t.assertTrue(machine(t, motor).reading().startsWith("0 W of 400 W"), "The wire did not burn through: " + machine(t, motor).reading())).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void wiresSurviveSaving(GameTestHelper t) {
        lampAndGenerator(t);
        List<Wire> wires = wires(t);
        var saved = WireStorage.CODEC.encodeStart(NbtOps.INSTANCE, wires).getOrThrow();
        t.assertTrue(WireStorage.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow().equals(wires), "Wires changed when saved");
        // Older worlds do not say what color a wire has.
        ((ListTag) saved).forEach(wire -> ((CompoundTag) wire).remove("type"));
        t.assertTrue(WireStorage.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow().equals(wires), "Wires without a color were lost");
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void batteryMakesUpForUnloadedTime(GameTestHelper t) {
        BlockPos battery = new BlockPos(6, 2, 2);
        lampAndGenerator(t);
        t.setBlock(battery, Content.BATTERY.get().defaultBlockState());
        machine(t, battery).configure("charge", "50");
        MachineBlockEntity[] loaded = {machine(t, battery)};
        connect(t, battery, "power", LAMP, "power", 2_000_000);
        t.startSequence().thenExecute(() -> machine(t, SOURCE).use()).thenIdle(2).thenExecute(() -> {
            // Loads the battery as if its chunk had been gone for 2,000 ticks.
            var saved = loaded[0].saveWithFullMetadata(t.getLevel().registryAccess());
            saved.remove("stored");
            saved.putLong("seen", t.getLevel().getGameTime() - 2000);
            loaded[0].loadWithComponents(saved, t.getLevel().registryAccess());
            loaded[0].onLoad();
        }).thenIdle(60).thenExecute(() -> {
            // The lamp takes 60 W for 100 seconds, which is 6 kJ of the 100 kJ.
            String reading = loaded[0].reading();
            t.assertTrue(reading.startsWith("93 of 200 kJ"), reading);
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void aNewWireReplacesLooseEnds(GameTestHelper t) {
        lampAndGenerator(t);
        t.startSequence().thenIdle(2).thenExecute(() -> bury(t, Content.CONCRETE.get())).thenIdle(2).thenExecute(() -> {
                    active(t, LAMP, false);
                    bury(t, Blocks.AIR);
                    connect(t, SOURCE, "power", LAMP, "power", 2_000_000);
                    t.assertTrue(wires(t).size() == 1, "Wires at the generator: " + wires(t).size());
                }).thenIdle(2).thenExecute(() -> active(t, LAMP, true)).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void blastsDamageHardDisksOnly(GameTestHelper t) {
        floor(t);
        generator(t);
        BlockPos hard = new BlockPos(6, 2, 8), tape = new BlockPos(10, 2, 8);
        for (BlockPos at : List.of(hard, tape)) {
            t.setBlock(at, Content.TERMINAL.get().defaultBlockState());
            CompoundTag settings = new CompoundTag(), all = new CompoundTag();
            settings.putString("disk", at == hard ? "hdd" : "tape");
            settings.putString(at == hard ? "/home/log" : "/media/tape/log", "0123456789 ".repeat(20));
            all.put("settings", settings);
            machine(t, at).loadWithComponents(all, t.getLevel().registryAccess());
            connect(t, SOURCE, "power", at, "power", 2_000_000);
        }
        Vec3 between = t.absolutePos(new BlockPos(8, 3, 8)).getCenter();
        t.startSequence().thenIdle(3).thenExecute(() -> t.getLevel().explode(null, between.x, between.y, between.z, 3, Level.ExplosionInteraction.NONE)).thenExecute(() -> {
            t.assertTrue(damaged(disk(t, hard, Disk.Kind.HDD)), "The hard disk survived");
            t.assertTrue(!damaged(disk(t, tape, Disk.Kind.TAPE)), "The tape was damaged");
        }).thenSucceed();
    }

    private static Disk disk(GameTestHelper t, BlockPos at, Disk.Kind kind) { return ((ComputerMachine) machine(t, at)).disks().stream().filter(d -> d.kind == kind).findFirst().orElseThrow(); }

    private static boolean damaged(Disk disk) { return disk.contents().values().stream().anyMatch(text -> text != null && text.indexOf(Disk.LOST) >= 0); }

    /** Puts a terminal with power here, set up from saved data. */
    private static Terminal terminal(GameTestHelper t, BlockPos at, CompoundTag saved) {
        t.setBlock(at, Content.TERMINAL.get().defaultBlockState());
        machine(t, at).loadWithComponents(saved, t.getLevel().registryAccess());
        connect(t, SOURCE, "power", at, "power", 2_000_000);
        return (Terminal) machine(t, at);
    }

    private static CompoundTag settings(String... pairs) {
        CompoundTag settings = new CompoundTag(), all = new CompoundTag();
        for (int i = 0; i < pairs.length; i += 2) settings.putString(pairs[i], pairs[i + 1]);
        all.put("settings", settings);
        return all;
    }

    private static void shows(GameTestHelper t, Terminal terminal, String text) {
        List<String> lines = terminal.current().lines();
        t.assertTrue(String.join("|", lines).contains(text) || text.equals(terminal.current().prompt()), "It shows " + lines + " and " + terminal.current().prompt() + ", not " + text);
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aTerminalInstallsItsSystem(GameTestHelper t) {
        floor(t);
        generator(t);
        Terminal terminal = terminal(t, new BlockPos(6, 2, 8), settings("system", "none", "disk", "hdd floppy:install"));
        GameTestSequence s = t.startSequence().thenWaitUntil(() -> shows(t, terminal, "Drive [disk0]: "));
        for (String answer : List.of("", "lab", "")) s.thenExecute(() -> terminal.act(Terminal.Action.TYPE, answer)).thenIdle(3);
        s.thenWaitUntil(() -> shows(t, terminal, "Done. Type reboot")).thenExecute(() -> terminal.act(Terminal.Action.TYPE, "eject floppy0"));
        s.thenWaitUntil(() -> t.assertItemEntityPresent(Content.disk(Disk.Kind.FLOPPY).getItem(), new BlockPos(6, 2, 8), 3));
        s.thenWaitUntil(() -> shows(t, terminal, "admin@lab:~$ ")).thenIdle(2).thenExecute(() -> t.assertTrue(terminal.address().equals("lab"), "Its name is " + terminal.address())).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void terminalsNeedASystem(GameTestHelper t) {
        floor(t);
        generator(t);
        BlockPos at = new BlockPos(6, 2, 8);
        t.setBlock(at, Content.TERMINAL.get().defaultBlockState());
        connect(t, SOURCE, "power", at, "power", 2_000_000);
        t.startSequence().thenWaitUntil(() -> shows(t, (Terminal) machine(t, at), "No bootable device")).thenSucceed();
    }

    /** Terminals from older worlds had files of their own, and a disk at /disk. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void oldTerminalsKeepWorking(GameTestHelper t) {
        floor(t);
        generator(t);
        CompoundTag old = settings("name", "gate"), files = new CompoundTag();
        for (String[] file : new String[][] {{"boot", "patrol; ls /disk"}, {"bin/patrol", "echo on patrol"}}) {
            ListTag text = new ListTag();
            text.add(StringTag.valueOf(file[1]));
            files.put(file[0], text);
        }
        old.put("files", files);
        NonNullList<ItemStack> items = NonNullList.of(ItemStack.EMPTY, Content.part(Part.BASIC_PROCESSOR), Content.part(Part.BASIC_MEMORY), ItemStack.EMPTY, Content.disk(Disk.Kind.TAPE));
        Disks.of(t.getLevel(), items.get(3)).fill(Map.of("list", "a"));
        ContainerHelper.saveAllItems(old, items, t.getLevel().registryAccess());
        Terminal terminal = terminal(t, new BlockPos(6, 2, 8), old);
        t.startSequence().thenWaitUntil(() -> shows(t, terminal, "on patrol|list")).thenExecute(() -> {
            t.assertTrue(terminal.address().equals("gate"), "Its name is " + terminal.address());
            var saved = terminal.saveWithFullMetadata(t.getLevel().registryAccess());
            terminal.loadWithComponents(saved, t.getLevel().registryAccess());
            t.assertTrue(terminal.disks().size() == 2 && terminal.saveWithFullMetadata(t.getLevel().registryAccess()).equals(saved), "It changed when saved again");
        }).thenIdle(20).thenExecute(() -> shows(t, terminal, "on patrol|list")).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void drivesWorkOverUsb(GameTestHelper t) {
        floor(t);
        generator(t);
        BlockPos box = new BlockPos(10, 2, 8);
        Terminal terminal = terminal(t, new BlockPos(6, 2, 8), settings("disk", "hdd"));
        t.setBlock(box, Content.EXTERNAL_DRIVES.getFirst().get().defaultBlockState());
        machine(t, box).loadWithComponents(settings("disk", "floppy", "label", "notes", "/todo", "sleep"), t.getLevel().registryAccess());
        t.startSequence().thenIdle(5).thenExecute(() -> Wiring.connect(t.getLevel(), new PortKey(Convert.key(terminal.getBlockPos()), "usb"), new PortKey(Convert.key(t.absolutePos(box)), "usb"), List.of(), "subvoid:usb_cable", 1))
                .thenIdle(15).thenExecute(() -> terminal.act(Terminal.Action.TYPE, "cat /media/notes/todo; echo hi > /media/notes/new; label floppy0 plans"))
                .thenWaitUntil(() -> shows(t, terminal, "sleep")).thenWaitUntil(() -> t.assertTrue(machine(t, box).reading().equals("floppy disk plans"), machine(t, box).reading()))
                .thenExecute(() -> Wiring.cutAt(t.getLevel(), t.absolutePos(box), null)).thenIdle(15).thenExecute(() -> terminal.act(Terminal.Action.TYPE, "clear; ls /media; ls /dev"))
                .thenIdle(5).thenExecute(() -> t.assertTrue(String.join("|", terminal.current().lines()).equals("disk0  null"), "It shows " + terminal.current().lines())).thenSucceed();
    }

    private static void lampAndGenerator(GameTestHelper t) {
        floor(t);
        generator(t);
        onWall(t, LAMP, Content.LAMP.get());
        connect(t, SOURCE, "power", LAMP, "power", 2_000_000);
    }

    /** Hangs a block one above the floor on a small wall, because its ports are underneath. */
    private static void onWall(GameTestHelper t, BlockPos at, Block block) {
        t.setBlock(at.south(), Content.CONCRETE.get());
        t.setBlock(at.south().below(), Content.CONCRETE.get());
        t.setBlock(at, block);
    }

    private static void floor(GameTestHelper t) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) t.setBlock(x, 1, z, Content.CONCRETE.get());
    }

    /** Fills the space under the lamp, where its wire ends, so that there is no way around. */
    private static void bury(GameTestHelper t, Block block) { t.setBlock(LAMP.below(), block); }

    private static void generator(GameTestHelper t) {
        t.setBlock(SOURCE, Content.GENERATOR.get().defaultBlockState());
        machine(t, SOURCE).use();
    }

    private static void connect(GameTestHelper t, BlockPos a, String portA, BlockPos b, String portB, long capacity) {
        Wiring.Outcome outcome = Wiring.connect(t.getLevel(), new PortKey(Convert.key(t.absolutePos(a)), portA),
                new PortKey(Convert.key(t.absolutePos(b)), portB), List.of(), "subvoid:red_wire", capacity);
        t.assertTrue(outcome == Wiring.Outcome.CONNECTED, "Wire: " + outcome);
    }

    private static List<Wire> wires(GameTestHelper t) { return t.getLevel().getChunkAt(t.absolutePos(SOURCE)).getData(WireStorage.WIRES).stream()
            .filter(w -> w.a().block().equals(Convert.key(t.absolutePos(SOURCE)))).toList(); }

    private static MachineBlockEntity machine(GameTestHelper t, BlockPos at) { return t.getBlockEntity(at); }

    private static void active(GameTestHelper t, BlockPos at, boolean active) {
        Block block = t.getBlockState(at).getBlock();
        t.assertBlockState(at, s -> s.getValue(MachineBlock.Facing.ACTIVE) == active, () -> block.getDescriptionId() + " should be " + (active ? "on" : "off"));
    }
}
