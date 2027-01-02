package subvoid.dev;

import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.commands.arguments.EntityAnchorArgument;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.api.Bus;
import subvoid.api.Frame;
import subvoid.api.Gear;
import subvoid.api.Join;
import subvoid.api.NineShafts;
import subvoid.api.PortKey;
import subvoid.api.Wire;
import subvoid.blueprint.Area;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.CellBank;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Content;
import subvoid.mod.content.Disks;
import subvoid.mod.content.GearCase;
import subvoid.mod.content.GearedShaft;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.MeterItem;
import subvoid.mod.content.Pulleys;
import subvoid.mod.content.PowerCell;
import subvoid.mod.content.Terminal;
import subvoid.mod.wiring.Welds;
import subvoid.mod.wiring.WireStorage;
import subvoid.mod.wiring.Wiring;
import subvoid.sim.BusNetwork;
import subvoid.sim.hardware.Chip;
import subvoid.sim.hardware.Part;
import subvoid.sim.shell.Disk;
import subvoid.sim.shell.Firmware;
import subvoid.sim.shell.Programmer;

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

    /** Orders to its gearshift that come at any moment, faster than the door can follow. It must always end where it belongs. */
    @GameTest(template = "empty", timeoutTicks = 1000)
    public static void doorEndsWhereItShould(GameTestHelper t) {
        BlockPos drive = new BlockPos(8, 5, 8), shift = drive.north(), motor = shift.north();
        floor(t);
        generator(t);
        // Four blocks wide, with the drive above the second. It opens to the west, seen from the south.
        for (int x = 7; x <= 10; x++) for (int y = 2; y <= 4; y++) t.setBlock(x, y, 8, Content.STEEL_PLATE.get());
        Welds.add(t.getLevel(), Area.between(Convert.key(t.absolutePos(new BlockPos(7, 2, 8))), Convert.key(t.absolutePos(new BlockPos(10, 4, 8)))));
        // The wall above, and beside the space that the door needs. The wire may run along the door at first, and then has to move.
        for (int x = 0; x < 16; x++) for (int y = 2; y <= 6; y++) if (y >= 5 || x < 2 || x > 10) t.setBlock(x, y, 8, Content.CONCRETE.get());
        t.setBlock(drive, Content.DOOR_DRIVE.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.SOUTH));
        machine(t, drive).configure("slide", "left");
        for (int y = 2; y < motor.getY(); y++) t.setBlock(motor.atY(y), Content.CONCRETE.get());
        t.setBlock(shift, Content.GEARSHIFT.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.SOUTH));
        t.setBlock(motor, Content.MOTOR.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.SOUTH));
        connect(t, SOURCE, "power", motor, "power", 2_000_000);
        Random random = new Random(4);
        GameTestSequence s = t.startSequence().thenIdle(15);
        for (int i = 0; i < 40; i++) {
            String way = List.of("0", "1", "turn 0").get(random.nextInt(3));
            s.thenExecute(() -> machine(t, shift).receive("data", new Frame("test", "shift", Frame.SET, way))).thenIdle(1 + random.nextInt(12));
        }
        for (String on : List.of("1", "0", "1")) s.thenExecute(() -> machine(t, shift).receive("data", new Frame("test", "shift", Frame.SET, on))).thenIdle(80).thenExecute(() -> {
            t.assertTrue(machine(t, drive).reading().startsWith(on.equals("1") ? "open" : "closed"), "The door is " + machine(t, drive).reading());
            for (int x = 1; x < 15; x++) t.assertTrue(t.getBlockState(new BlockPos(x, 3, 8)).is(Content.STEEL_PLATE.get()) == (on.equals("1") ? x >= 3 && x <= 6 : x >= 7 && x <= 10), "Order " + on + ", wrong at " + x);
        });
        s.thenSucceed();
    }

    /** It takes its load up and down exactly as far as the shaft at its end turns, and passes the turning on. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aRopePulleyFollowsItsShaft(GameTestHelper t) {
        BlockPos pulley = new BlockPos(8, 6, 8), motor = pulley.west(3), beyond = pulley.east(), generator = motor.south(), load = pulley.atY(2);
        floor(t);
        t.setBlock(load, Content.STEEL_PLATE.get());
        // Its right end is in the west.
        t.setBlock(pulley, Content.ROPE_PULLEY.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.NORTH));
        t.setBlock(beyond, Content.SHAFT.get().defaultBlockState().setValue(MachineBlock.Shaft.AXIS, Direction.Axis.X));
        t.assertTrue(machine(t, pulley).ports().stream().allMatch(port -> port.bus() == Bus.ROTATION && port.side().dx != 0), "Its ports are " + machine(t, pulley).ports());
        t.setBlock(motor, Content.MOTOR.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.EAST));
        t.setBlock(motor.east(), Content.GEAR_CASE.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.EAST));
        // A quarter of the speed of the motor.
        machine(t, motor.east()).configure("gears", "5b:basic_small 2b:basic_large 2f:basic_small 5f:basic_large");
        t.setBlock(motor.east(2), Content.GEARSHIFT.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.EAST));
        t.setBlock(generator, Content.GENERATOR.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.WEST));
        machine(t, generator).use();
        connect(t, generator, "power", motor, "power", 2_000_000);
        double[] at = new double[2];
        t.startSequence().thenWaitUntil(() -> t.assertTrue(rope(t, pulley) > 0.5, "It does not move: " + machine(t, pulley).reading())).thenExecute(() -> at[0] = rope(t, pulley))
                .thenIdle(40).thenExecute(() -> {
                    t.assertTrue(Math.abs(rope(t, pulley) - at[0] - 40 * 45 / 1200.0) < 0.01, "It went " + (rope(t, pulley) - at[0]) + " blocks up in two seconds");
                    t.assertTrue(machine(t, beyond).reading().startsWith("45 rpm"), "The shaft beyond is at " + machine(t, beyond).reading());
                    machine(t, motor.east(2)).use(t.makeMockPlayer(GameType.SURVIVAL));
                }).thenIdle(3).thenExecute(() -> at[1] = rope(t, pulley)).thenIdle(20)
                .thenExecute(() -> t.assertTrue(Math.abs(at[1] - rope(t, pulley) - 20 * 45 / 1200.0) < 0.01, "It went " + (at[1] - rope(t, pulley)) + " blocks down in a second")).thenSucceed();
    }

    /** Where the rope of a pulley ends, in blocks above the floor. */
    private static double rope(GameTestHelper t, BlockPos pulley) {
        Double end = ((Pulleys.Pulley) machine(t, pulley)).ropeEnd(1);
        return end == null ? 0 : end - t.absolutePos(new BlockPos(0, 3, 0)).getY();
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

    /** Two lamps on one data switch. A computer switches one of them off by its pin, and a wall switch still reaches both. */
    @GameTest(template = "empty")
    public static void dataSwitchSendsToOnePin(GameTestHelper t) {
        BlockPos box = new BlockPos(8, 2, 8), first = new BlockPos(4, 3, 12), second = new BlockPos(12, 3, 12), generator = new BlockPos(3, 2, 3), button = new BlockPos(12, 3, 3), chip = new BlockPos(5, 3, 3);
        floor(t);
        t.setBlock(box, Content.DATA_SWITCH.get().defaultBlockState());
        t.setBlock(generator, Content.GENERATOR.get().defaultBlockState());
        for (BlockPos lamp : List.of(first, second)) {
            onWall(t, lamp, Content.LAMP.get());
            connect(t, generator, "power", lamp, "power", 2_000_000);
        }
        onWall(t, button, Content.SWITCH.get());
        onWall(t, chip, Block.byItem(Content.microcontroller(Chip.BASIC).getItem()));
        connect(t, generator, "power", chip, "power", 2_000_000);
        connect(t, box, "1.9", first, "data", 256);
        connect(t, box, "3.1", second, "data", 256);
        connect(t, box, "5.5", chip, "data", 256);
        machine(t, box).configure("name", "box");
        machine(t, generator).use();
        t.startSequence().thenWaitUntil(() -> active(t, first, true)).thenWaitUntil(() -> active(t, second, true))
                .thenExecute(() -> ((Programmer) machine(t, chip)).flash(Firmware.of("sleep 3; echo 0 > /dev/box.1.9; sleep 60", false)))
                .thenWaitUntil(() -> active(t, first, false)).thenIdle(10).thenExecute(() -> active(t, second, true))
                .thenExecute(() -> t.assertTrue(machine(t, box).reading().equals("3 of 54 pins in use"), machine(t, box).reading()))
                .thenExecute(() -> connect(t, box, "4.4", button, "data", 256)).thenExecute(() -> machine(t, button).use())
                .thenWaitUntil(() -> active(t, first, true)).thenExecute(() -> machine(t, button).use())
                .thenWaitUntil(() -> active(t, first, false)).thenWaitUntil(() -> active(t, second, false)).thenSucceed();
    }

    /** Nine wires leave one face, whatever way the switch stands, and the meter tells the pins apart. */
    @GameTest(template = "empty")
    public static void meterNamesPins(GameTestHelper t) {
        BlockPos box = new BlockPos(8, 2, 6);
        floor(t);
        t.setBlock(box, Content.DATA_SWITCH.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.SOUTH));
        for (int i = 1; i <= 9; i++) {
            BlockPos lamp = new BlockPos(3 + i, 3, 12);
            onWall(t, lamp, Content.LAMP.get());
            connect(t, box, "1." + i, lamp, "data", 256);
        }
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, Content.METER.toStack());
        player.moveTo(t.absoluteVec(new Vec3(8.5, 2, 9)));
        t.startSequence().thenIdle(25).thenExecute(() -> {
            // The front faces south, so the first pin is at its upper left for someone who looks north.
            player.lookAt(EntityAnchorArgument.Anchor.EYES, t.absoluteVec(new Vec3(8 + 3 / 16.0, 2 + 13 / 16.0, 7)));
            says(t, player, "Data Switch", "Face 1, pin 1", "To Lamp");
            player.lookAt(EntityAnchorArgument.Anchor.EYES, t.absoluteVec(new Vec3(8 + 11 / 16.0, 2 + 5 / 16.0, 7)));
            says(t, player, "Data Switch", "Face 1, pin 9", "To Lamp");
            player.lookAt(EntityAnchorArgument.Anchor.EYES, t.absoluteVec(new Vec3(8 + 15 / 16.0, 2 + 15 / 16.0, 7)));
            says(t, player, "Data Switch", "9 of 54 pins in use");
        }).thenSucceed();
    }

    private static void says(GameTestHelper t, Player player, String... lines) { t.assertTrue(MeterItem.measure(player).equals(List.of(lines)), "The meter says " + MeterItem.measure(player)); }

    /** Puts four empty lithium cells in a power rig. */
    private static void fill(GameTestHelper t, BlockPos rig) {
        var cells = ((CellBank) machine(t, rig)).cells();
        for (int i = 0; i < cells.getContainerSize(); i++) cells.setItem(i, Content.cell(PowerCell.LITHIUM));
    }

    @GameTest(template = "empty")
    public static void batteryKeepsLampLit(GameTestHelper t) {
        BlockPos battery = new BlockPos(6, 2, 2);
        lampAndGenerator(t);
        t.setBlock(battery, Content.POWER_RIG.get().defaultBlockState());
        fill(t, battery);
        connect(t, SOURCE, "power", battery, "power", 2_000_000);
        t.startSequence().thenIdle(20).thenExecute(() -> machine(t, SOURCE).use())
                .thenIdle(20).thenExecute(() -> active(t, LAMP, true)).thenSucceed();
    }

    /** A player fills a nine-shaft gearbox with clicks, and gets everything back. */
    @GameTest(template = "empty")
    public static void gearsGoIntoANineShaftGearboxByHand(GameTestHelper t) {
        BlockPos at = new BlockPos(8, 2, 8);
        t.setBlock(at, Content.GEAR_CASE.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.EAST));
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        Gear large = Gear.of("basic_large"), small = Gear.of("military_small");
        GearCase gears = (GearCase) machine(t, at);
        int middle = NineShafts.MIDDLE, right = 5;
        t.startSequence().thenExecute(() -> {
            click(t, player, at, right, Content.gear(large));
            t.assertTrue(player.getMainHandItem().getCount() == 1, "The gear went where there is no shaft");
            t.assertTrue(!gears.accepts(Content.SHAFT.toStack(), player, pinAt(t, at, middle)), "A shaft went into the middle, which has two");
            click(t, player, at, right, Content.SHAFT.toStack());
            // On each shaft, the first goes to the back and the second in front.
            click(t, player, at, middle, Content.gear(small));
            click(t, player, at, middle, Content.gear(large));
            click(t, player, at, right, Content.gear(large));
            click(t, player, at, right, Content.gear(small));
            t.assertTrue(player.getMainHandItem().isEmpty(), "The gear is still in the hand");
            t.assertTrue(gears.joins().equals(List.of(Join.gear("back", "front", 0.25))), "The gears make " + gears.joins());
            click(t, player, at, right, Content.gear(large));
            t.assertTrue(player.getMainHandItem().getCount() == 1, "A third gear went on the shaft");
            t.assertTrue(!gears.accepts(Content.gear(Gear.of("basic_small_cogwheel")), player, pinAt(t, at, right)), "A cogwheel went in");
            for (int i = 0; i < 2; i++) click(t, player, at, middle, ItemStack.EMPTY);
            for (int i = 0; i < 3; i++) click(t, player, at, right, ItemStack.EMPTY);
            t.assertTrue(gears.joins().isEmpty() && !gears.shaft(right) && gears.shaft(middle), "Something is left");
            for (ItemStack back : List.of(Content.gear(large), Content.gear(small), Content.SHAFT.toStack())) t.assertTrue(player.getInventory().contains(back), "There is no " + back);
        }).thenSucceed();
    }

    private static Vec3 pinAt(GameTestHelper t, BlockPos at, int place) {
        BlockPos world = t.absolutePos(at);
        // The left of the gearbox as people see it is the south.
        return new Vec3(world.getX() + 1, world.getY() + GearCase.y(place) / 16, world.getZ() + GearCase.x(place) / 16);
    }

    /** Clicks on a place in a gearbox that faces east. */
    private static void click(GameTestHelper t, Player player, BlockPos at, int place, ItemStack hand) { click(t, player, at, pinAt(t, at, place), Direction.EAST, hand); }

    /** Clicks straight at a point on a block. */
    static void click(GameTestHelper t, Player player, BlockPos at, Vec3 point, Direction face, ItemStack hand) {
        // Whatever the player has goes to the back of the inventory, and the item goes into the hand.
        ItemStack before = player.getMainHandItem();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        int free = 9;
        while (!player.getInventory().getItem(free).isEmpty()) free++;
        player.getInventory().setItem(free, before);
        player.setItemInHand(InteractionHand.MAIN_HAND, hand);
        BlockPos world = t.absolutePos(at);
        Vec3 eye = point.add(Vec3.atLowerCornerOf(face.getNormal()).scale(2));
        player.setPos(eye.x, eye.y - player.getEyeHeight(), eye.z);
        BlockHitResult hit = new BlockHitResult(point, face, world, false);
        BlockState state = t.getLevel().getBlockState(world);
        if (hand.isEmpty()) state.useWithoutItem(t.getLevel(), player, hit);
        else if (!state.useItemOn(hand, t.getLevel(), player, InteractionHand.MAIN_HAND, hit).consumesAction()) hand.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
    }

    /** A corner gearbox that looks up takes a shaft and a gear on each side, and turns a fan around the corner. */
    @GameTest(template = "empty")
    public static void cornerGearboxIsFilledByHand(GameTestHelper t) {
        floor(t);
        generator(t);
        BlockPos at = new BlockPos(8, 2, 8);
        t.setBlock(at, Content.CORNER_GEARBOX.get().defaultBlockState().setValue(MachineBlock.Mounted.FACE, AttachFace.FLOOR));
        t.setBlock(at.west(), Content.MOTOR.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.EAST));
        t.setBlock(at.south(), Content.FAN.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.SOUTH));
        t.setBlock(at.east(), Content.FAN.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.EAST));
        connect(t, SOURCE, "power", at.west(), "power", 2_000_000);
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        Vec3 top = Vec3.atLowerCornerOf(t.absolutePos(at)).add(0.5, 1, 0.5);
        Vec3 west = top.add(-0.3, 0, 0), south = top.add(0, 0, 0.3), east = top.add(0.3, 0, 0);
        t.startSequence().thenExecute(() -> {
            for (Vec3 side : List.of(west, south, east)) click(t, player, at, side, Direction.UP, Content.SHAFT.toStack());
            click(t, player, at, west, Direction.UP, Content.gear(Gear.of("basic_large")));
            click(t, player, at, south, Direction.UP, Content.gear(Gear.of("basic_small")));
            // The one across from a large gear has to be large as well.
            click(t, player, at, east, Direction.UP, Content.gear(Gear.of("basic_small")));
            t.assertTrue(player.getMainHandItem().getCount() == 1, "A small gear went across from a large one");
        }).thenIdle(20).thenExecute(() -> {
            t.assertTrue(machine(t, at.south()).reading().startsWith("360 rpm"), "The fan around the corner says " + machine(t, at.south()).reading());
            t.assertTrue(machine(t, at.east()).reading().startsWith("0 rpm"), "The fan across says " + machine(t, at.east()).reading());
        }).thenSucceed();
    }

    /** Cogwheels go down without a shaft, find the place where they mesh, and come back whole. */
    @GameTest(template = "empty")
    public static void cogwheelsNeedNoShaft(GameTestHelper t) {
        floor(t);
        BlockPos at = new BlockPos(8, 4, 8);
        t.setBlock(at.below(), Content.CONCRETE.get());
        ItemStack large = Content.gear(Gear.of("basic_large_cogwheel")), small = Content.gear(Gear.of("basic_small_cogwheel"));
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        Vec3 middle = Vec3.atLowerCornerOf(t.absolutePos(at)).add(0.5, 0, 0.5);
        t.startSequence().thenExecute(() -> {
            click(t, player, at.below(), middle, Direction.UP, large.copy());
            t.assertTrue(((GearedShaft) machine(t, at)).gear().gear.size() == Gear.Size.LARGE_COGWHEEL && player.getMainHandItem().isEmpty(), "The cogwheel is not there");
            // On its flat side, toward the corner in the southeast.
            click(t, player, at, middle.add(0.4, 0.65, 0.3), Direction.UP, small.copy());
            t.assertTrue(machine(t, at.offset(1, 0, 1)) instanceof GearedShaft shaft && shaft.gear().gear.size() == Gear.Size.SMALL_COGWHEEL, "The small one is not at the diagonal");
            // From the small one to the next, on the side that faces east.
            click(t, player, at.offset(1, 0, 1), middle.add(1.5, 0.5, 1), Direction.EAST, small.copy());
            t.assertTrue(machine(t, at.offset(2, 0, 1)) instanceof GearedShaft, "The second small one is not beside the first");
            // The end of an axle takes the next one in line.
            click(t, player, at, middle.add(0, 1, 0), Direction.UP, small.copy());
            t.assertTrue(machine(t, at.above()) instanceof GearedShaft, "Nothing is on the end of the axle");
            click(t, player, at.above(), middle.add(0.3, 1.65, 0), Direction.UP, ItemStack.EMPTY);
            t.assertBlockNotPresent(Content.SHAFT.get(), at.above());
            t.assertTrue(player.getInventory().contains(small), "The cogwheel is gone");
            t.assertTrue(!player.getInventory().contains(Content.SHAFT.toStack()), "There was no shaft to take");
            t.getLevel().destroyBlock(t.absolutePos(at), true);
            t.assertItemEntityPresent(large.getItem(), at, 2);
            t.assertItemEntityNotPresent(Content.SHAFT.asItem(), at, 2);
        }).thenSucceed();
    }

    /** Cogwheels on shafts keep their wear when the world is saved, and drop when the shaft breaks. */
    @GameTest(template = "empty")
    public static void shaftsKeepTheirCogwheels(GameTestHelper t) {
        BlockPos at = new BlockPos(8, 2, 8);
        BlockState shaft = Content.SHAFT.get().defaultBlockState();
        t.setBlock(at, shaft);
        ItemStack worn = Content.gear(Gear.of("basic_small_cogwheel"));
        worn.setDamageValue(40);
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        t.startSequence().thenExecute(() -> {
            t.assertTrue(!machine(t, at).accepts(Content.gear(Gear.of("basic_medium"))), "A gear for gearboxes went on a shaft");
            machine(t, at).insert(player, worn);
            t.assertTrue(worn.isEmpty() && !machine(t, at).accepts(Content.gear(Gear.of("basic_small_cogwheel"))), "The cogwheel is not on the shaft");
            CompoundTag saved = machine(t, at).saveWithFullMetadata(t.getLevel().registryAccess());
            machine(t, at).loadWithComponents(saved, t.getLevel().registryAccess());
            t.assertTrue(machine(t, at).reading().endsWith("basic small cogwheel 40% worn"), "The shaft says " + machine(t, at).reading());
            // A large one does not fit beside a small one.
            t.setBlock(at.east(), shaft);
            ItemStack large = Content.gear(Gear.of("basic_large_cogwheel"));
            machine(t, at.east()).insert(player, large);
            t.assertTrue(large.getCount() == 1, "The cogwheels overlap");
            t.setBlock(at, Blocks.AIR);
            t.assertItemEntityPresent(Content.gear(Gear.of("basic_small_cogwheel")).getItem(), at, 2);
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
        t.setBlock(battery, Content.POWER_RIG.get().defaultBlockState());
        machine(t, battery).configure("cells", "4");
        machine(t, battery).configure("charge", "50");
        MachineBlockEntity[] loaded = {machine(t, battery)};
        connect(t, battery, "power", LAMP, "power", 2_000_000);
        t.startSequence().thenExecute(() -> machine(t, SOURCE).use()).thenIdle(2).thenExecute(() -> {
            // Loads the battery as if its chunk had been gone for 2,000 ticks.
            var saved = loaded[0].saveWithFullMetadata(t.getLevel().registryAccess());
            saved.remove("Items");
            saved.putLong("seen", t.getLevel().getGameTime() - 2000);
            loaded[0].loadWithComponents(saved, t.getLevel().registryAccess());
            loaded[0].onLoad();
        }).thenIdle(60).thenExecute(() -> {
            // The lamp takes 60 W for 100 seconds, which is 139 of the 4,000 mAh.
            String reading = loaded[0].reading();
            t.assertTrue(reading.startsWith("3,85") && reading.contains(" of 8,000 mAh"), reading);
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
    public static Terminal terminal(GameTestHelper t, BlockPos at, CompoundTag saved) {
        t.setBlock(at, Content.TERMINAL.get().defaultBlockState());
        machine(t, at).loadWithComponents(saved, t.getLevel().registryAccess());
        connect(t, SOURCE, "power", at, "power", 2_000_000);
        return (Terminal) machine(t, at);
    }

    public static CompoundTag settings(String... pairs) {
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
    static void onWall(GameTestHelper t, BlockPos at, Block block) {
        t.setBlock(at.south(), Content.CONCRETE.get());
        t.setBlock(at.south().below(), Content.CONCRETE.get());
        t.setBlock(at, block);
    }

    private static final BlockPos LEFT = new BlockPos(3, 3, 8), RIGHT = new BlockPos(11, 3, 8);

    /** Hangs a wire between two junctions that nothing else connects. */
    private static void hang(GameTestHelper t) {
        floor(t);
        for (BlockPos at : List.of(LEFT, RIGHT)) t.setBlock(at, Content.JUNCTION.get());
        Wiring.Outcome outcome = Wiring.connect(t.getLevel(), new PortKey(Convert.key(t.absolutePos(LEFT)), "right"), new PortKey(Convert.key(t.absolutePos(RIGHT)), "left"), List.of(), true, "subvoid:red_wire", 1_000_000);
        t.assertTrue(outcome == Wiring.Outcome.CONNECTED && hung(t).spans().size() == 1, "The wire does not hang: " + outcome);
    }

    private static Wire hung(GameTestHelper t) { return t.getLevel().getChunkAt(t.absolutePos(LEFT.east())).getData(WireStorage.WIRES).stream().filter(w -> w.a().block().equals(Convert.key(t.absolutePos(LEFT)))).findFirst().orElseThrow(); }

    @GameTest(template = "empty")
    public static void aHangingWireStopsSomeoneWhoWalksIntoIt(GameTestHelper t) {
        hang(t);
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        Vec3 start = t.absoluteVec(new Vec3(7.5, 2, 6.5));
        player.setPos(start);
        for (int i = 0; i < 20; i++) player.move(MoverType.SELF, new Vec3(0, 0, 0.15));
        double way = player.getZ() - start.z;
        t.assertTrue(player.horizontalCollision && way > 1.4 && way < 1.8, "They got " + way + " blocks far");
        t.assertTrue(hung(t).spans().size() == 1, "The wire broke");
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void aHangingWireBreaksUnderSomeoneWhoFalls(GameTestHelper t) {
        hang(t);
        var pig = t.spawnWithNoFreeWill(EntityType.PIG, new Vec3(7.5, 5.8, 8.5));
        t.startSequence().thenWaitUntil(() -> t.assertTrue(hung(t).spans().isEmpty() && hung(t).b().port().isEmpty(), "The wire still hangs")).thenIdle(10)
                .thenExecute(() -> t.assertTrue(pig.getY() < t.absoluteVec(new Vec3(0, 2.1, 0)).y, "The pig did not fall on")).thenSucceed();
    }

    /** It gives way to a block as long as it can, and is cut when it cannot. */
    @GameTest(template = "empty")
    public static void aHangingWireMakesRoom(GameTestHelper t) {
        hang(t);
        int sag = hung(t).spans().getFirst().sag();
        t.setBlock(new BlockPos(7, 2, 8), Content.CONCRETE.get());
        t.startSequence().thenIdle(3).thenExecute(() -> {
            Wire wire = hung(t);
            t.assertTrue(wire.spans().size() == 1 && wire.spans().getFirst().sag() < sag, "It did not get tighter: " + wire.spans());
            for (int y = 3; y < 7; y++) for (int z = 0; z < 16; z++) t.setBlock(new BlockPos(7, y, z), Content.CONCRETE.get());
        }).thenIdle(3).thenExecute(() -> t.assertTrue(hung(t).spans().isEmpty(), "It still hangs: " + hung(t).spans())).thenSucceed();
    }

    public static void floor(GameTestHelper t) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) t.setBlock(x, 1, z, Content.CONCRETE.get());
    }

    /** Fills the space under the lamp, where its wire ends, so that there is no way around. */
    private static void bury(GameTestHelper t, Block block) { t.setBlock(LAMP.below(), block); }

    public static void generator(GameTestHelper t) {
        t.setBlock(SOURCE, Content.GENERATOR.get().defaultBlockState());
        machine(t, SOURCE).use();
    }

    static void connect(GameTestHelper t, BlockPos a, String portA, BlockPos b, String portB, long capacity) {
        Wiring.Outcome outcome = Wiring.connect(t.getLevel(), new PortKey(Convert.key(t.absolutePos(a)), portA),
                new PortKey(Convert.key(t.absolutePos(b)), portB), List.of(), "subvoid:red_wire", capacity);
        t.assertTrue(outcome == Wiring.Outcome.CONNECTED, "Wire from " + portA + " at " + a.toShortString() + " to " + portB + " at " + b.toShortString() + ": " + outcome);
    }

    private static List<Wire> wires(GameTestHelper t) { return t.getLevel().getChunkAt(t.absolutePos(SOURCE)).getData(WireStorage.WIRES).stream()
            .filter(w -> w.a().block().equals(Convert.key(t.absolutePos(SOURCE)))).toList(); }

    static MachineBlockEntity machine(GameTestHelper t, BlockPos at) { return t.getBlockEntity(at); }

    static void active(GameTestHelper t, BlockPos at, boolean active) {
        Block block = t.getBlockState(at).getBlock();
        t.assertBlockState(at, s -> s.getValue(MachineBlock.Facing.ACTIVE) == active, () -> block.getDescriptionId() + " should be " + (active ? "on" : "off"));
    }
}
