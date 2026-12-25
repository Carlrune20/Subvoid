package subvoid.dev;

import java.util.List;
import java.util.Random;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.api.Frame;
import subvoid.blueprint.Area;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Bearing;
import subvoid.mod.content.CellBank;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.PowerCell;
import subvoid.mod.content.PowerCellItem;
import subvoid.mod.content.Swinging;
import subvoid.mod.wiring.Welds;

/** Bearings that turn welded blocks. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class BearingTests {
    /** One bearing in the floor with a corner gearbox below it, and one in a wall. A gearshift stands between each and its motor. */
    private static final BlockPos FLOOR = new BlockPos(7, 2, 7), WALL = new BlockPos(7, 4, 7), FLOOR_SHIFT = FLOOR.offset(1, -1, 0), WALL_SHIFT = WALL.south();
    /** Longer than a quarter turn takes. */
    private static final int QUARTER = 25;

    private BearingTests() {}

    private static BlockState facing(Block block, Direction facing) { return block.defaultBlockState().setValue(MachineBlock.Facing.FACING, facing); }

    private static void motor(GameTestHelper t, BlockPos at, Direction facing) {
        BusTests.generator(t);
        t.setBlock(at, facing(Content.MOTOR.get(), facing));
        BusTests.connect(t, new BlockPos(2, 2, 2), "power", at, "power", 2_000_000);
    }

    private static void floorBearing(GameTestHelper t) {
        BusTests.floor(t);
        t.setBlock(FLOOR, Content.BEARING.get().defaultBlockState().setValue(MachineBlock.Mounted.FACE, AttachFace.FLOOR));
        t.setBlock(FLOOR.below(), Content.CORNER_GEARBOX.get());
        BusTests.machine(t, FLOOR.below()).configure("gears", "left:basic_large up:basic_large");
        t.setBlock(FLOOR_SHIFT, facing(Content.GEARSHIFT.get(), Direction.WEST));
        order(t, FLOOR_SHIFT, "turn 0");
        motor(t, FLOOR_SHIFT.east(), Direction.WEST);
    }

    /** Its front looks north. */
    private static void wallBearing(GameTestHelper t) {
        BusTests.floor(t);
        t.setBlock(WALL, Content.BEARING.get());
        for (int y = 2; y <= WALL.getY(); y++) t.setBlock(new BlockPos(WALL.getX(), y, WALL.getZ() + 3), Content.CONCRETE.get());
        t.setBlock(WALL_SHIFT, facing(Content.GEARSHIFT.get(), Direction.NORTH));
        order(t, WALL_SHIFT, "turn 0");
        motor(t, WALL_SHIFT.south(), Direction.NORTH);
    }

    private static void weld(GameTestHelper t, BlockPos a, BlockPos b) { Welds.add(t.getLevel(), Area.between(Convert.key(t.absolutePos(a)), Convert.key(t.absolutePos(b)))); }

    private static void order(GameTestHelper t, BlockPos shift, String text) {
        MachineBlockEntity machine = BusTests.machine(t, shift);
        machine.receive("data", new Frame("test", machine.address(), Frame.SET, text));
    }

    /** Turns a bearing by an angle. Its motor turns it clockwise from behind, which is the other way around from the front. */
    private static void turn(GameTestHelper t, BlockPos shift, int degrees) { order(t, shift, "turn " + -degrees); }

    private static void at(GameTestHelper t, BlockPos bearing, int degrees) {
        String reading = BusTests.machine(t, bearing).reading();
        t.assertTrue(reading.startsWith("at " + degrees + " degrees"), "Wanted " + degrees + ", but it is " + reading);
    }

    private static List<Swinging> loose(GameTestHelper t) { return t.getLevel().getEntitiesOfClass(Swinging.class, new AABB(t.absolutePos(FLOOR)).inflate(3)); }

    /** Fills the door above the floor bearing, three wide and three high, with its hinge on the bearing. */
    private static void door(GameTestHelper t) {
        for (int x = 0; x < 3; x++) for (int y = 1; y <= 3; y++) t.setBlock(FLOOR.offset(x, y, 0), Content.STEEL_PLATE.get());
        weld(t, FLOOR.above(), FLOOR.offset(2, 3, 0));
    }

    /** Checks each place around the hinge at the height of the door's middle. */
    private static void steel(GameTestHelper t, BiPredicate<Integer, Integer> where) {
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++)
            t.assertTrue(t.getBlockState(FLOOR.offset(x, 2, z)).is(Content.STEEL_PLATE.get()) == where.test(x, z), "Wrong at " + x + ", " + z);
    }

    /** The hinge stands right beside its frame, and the door keeps a battery and a lamp with a wire between them. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aDoorTurnsInItsFrame(GameTestHelper t) {
        BlockPos battery = FLOOR.offset(1, 3, 0), lamp = FLOOR.offset(2, 2, 1);
        floorBearing(t);
        door(t);
        t.setBlock(battery, facing(Content.POWER_RIG.get(), Direction.SOUTH));
        ((CellBank) BusTests.machine(t, battery)).cells().setItem(1, PowerCellItem.full(Content.cell(PowerCell.LITHIUM).getItem()));
        t.setBlock(lamp, facing(Content.LAMP.get(), Direction.SOUTH));
        weld(t, lamp.north(), lamp);
        for (int y = 1; y <= 3; y++) for (int x : new int[] {-1, 3}) t.setBlock(FLOOR.offset(x, y, 0), Content.CONCRETE.get());
        BusTests.connect(t, battery, "power", lamp, "power", 2_000_000);
        t.startSequence().thenIdle(15).thenExecute(() -> turn(t, FLOOR_SHIFT, 45)).thenIdle(QUARTER).thenExecute(() -> {
            t.assertTrue(loose(t).size() == 1, "It should hang there: " + BusTests.machine(t, FLOOR).reading());
            loose(t).getFirst().eachBlock((at, state, look) -> t.assertTrue(!state.is(Content.POWER_RIG.get()) || look.cells().equals(new PowerCell.Shown(0b10, 0b10, 5)), "The power rig on the door shows " + look));
            Vec3 corner = t.absoluteVec(Vec3.atBottomCenterOf(FLOOR.offset(1, 2, 1)));
            t.assertTrue(t.getLevel().getEntityCollisions(null, new AABB(corner, corner).inflate(0.2)).iterator().hasNext(), "It should be solid while it turns");
        }).thenExecute(() -> turn(t, FLOOR_SHIFT, 45)).thenIdle(QUARTER).thenExecute(() -> {
            at(t, FLOOR, 90);
            steel(t, (x, z) -> x == 0 && z >= 0 && z < 3);
            t.assertTrue(t.getBlockState(FLOOR.offset(0, 3, 1)).equals(facing(Content.POWER_RIG.get(), Direction.WEST)), "The battery stands wrong: " + t.getBlockState(FLOOR.offset(0, 3, 1)));
            BlockState turned = t.getBlockState(FLOOR.offset(-1, 2, 2));
            t.assertTrue(turned.is(Content.LAMP.get()) && turned.getValue(MachineBlock.Facing.FACING) == Direction.WEST, "The lamp stands wrong: " + turned);
            var wires = t.getLevel().getChunkAt(t.absolutePos(FLOOR.offset(0, 3, 1))).getData(subvoid.mod.wiring.WireStorage.WIRES);
            t.assertTrue(wires.stream().anyMatch(w -> w.a().block().equals(Convert.key(t.absolutePos(FLOOR.offset(0, 3, 1)))) && w.b().block().equals(Convert.key(t.absolutePos(FLOOR.offset(-1, 2, 2))))),
                    "The wire was left behind: " + wires);
        }).thenExecute(() -> turn(t, FLOOR_SHIFT, -90)).thenIdle(QUARTER).thenExecute(() -> {
            at(t, FLOOR, 0);
            t.assertTrue(t.getBlockState(battery).equals(facing(Content.POWER_RIG.get(), Direction.SOUTH)), "The battery did not come back");
            t.assertTrue(BusTests.machine(t, battery).reading().contains("1 of 4 cells"), "The battery lost its cell: " + BusTests.machine(t, battery).reading());
            t.assertTrue(loose(t).isEmpty(), "Something is left over");
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void anAngleIsHeldAndABrokenBearingLetsGo(GameTestHelper t) {
        floorBearing(t);
        door(t);
        t.startSequence().thenIdle(15).thenExecute(() -> turn(t, FLOOR_SHIFT, -20)).thenIdle(QUARTER).thenExecute(() -> {
            t.assertTrue(BusTests.machine(t, FLOOR).reading().matches("at -20 degrees.*"), "It is " + BusTests.machine(t, FLOOR).reading());
            t.assertTrue(loose(t).size() == 1, "The door should hang at its angle");
            steel(t, (x, z) -> false);
            t.setBlock(FLOOR, Blocks.AIR);
        }).thenIdle(10).thenExecute(() -> {
            steel(t, (x, z) -> z == 0 && x >= 0 && x < 3);
            t.assertTrue(loose(t).isEmpty(), "Something is left over");
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 500)
    public static void itStopsForPeopleAndBlocks(GameTestHelper t) {
        floorBearing(t);
        door(t);
        Mob pig = t.spawnWithNoFreeWill(EntityType.PIG, Vec3.atBottomCenterOf(FLOOR.offset(1, 1, 1)));
        for (int x = 0; x < 4; x++) for (int z = 1; z < 4; z++) t.setBlock(FLOOR.offset(x, 0, z), Content.CONCRETE.get());
        t.startSequence().thenIdle(15).thenExecute(() -> order(t, FLOOR_SHIFT, "1")).thenIdle(QUARTER).thenExecute(() -> {
            t.assertTrue(BusTests.machine(t, FLOOR).reading().contains("in the way"), "It should wait for the pig: " + BusTests.machine(t, FLOOR).reading());
            pig.discard();
            t.setBlock(FLOOR.offset(0, 1, 2), Content.CONCRETE.get());
        }).thenIdle(QUARTER).thenExecute(() -> {
            t.assertTrue(BusTests.machine(t, FLOOR).reading().contains("in the way"), "It should wait for the block: " + BusTests.machine(t, FLOOR).reading());
            steel(t, (x, z) -> false);
            // A wall beside where it should end is what stops most doors.
            t.setBlock(FLOOR.offset(0, 1, 2), Blocks.AIR);
            t.setBlock(FLOOR.offset(-1, 1, 2), Content.CONCRETE.get());
        }).thenIdle(QUARTER).thenExecute(() -> {
            at(t, FLOOR, 90);
            steel(t, (x, z) -> x == 0 && z >= 0 && z < 3);
        }).thenIdle(QUARTER).thenExecute(() -> {
            // The shaft still turns, but it does not take the door up again before it can go on.
            t.assertTrue(loose(t).isEmpty(), "It should rest against the wall: " + BusTests.machine(t, FLOOR).reading());
            t.setBlock(FLOOR.offset(-1, 1, 2), Blocks.AIR);
        }).thenIdle(15).thenExecute(() -> t.assertTrue(loose(t).size() == 1, "It should go on")).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aTurntableCarriesPeople(GameTestHelper t) {
        floorBearing(t);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) t.setBlock(FLOOR.offset(x, 1, z), Content.STEEL_PLATE.get());
        weld(t, FLOOR.offset(-2, 1, -2), FLOOR.offset(2, 1, 2));
        Mob pig = t.spawnWithNoFreeWill(EntityType.PIG, Vec3.atBottomCenterOf(FLOOR.offset(2, 2, 0)));
        t.startSequence().thenIdle(15).thenExecute(() -> turn(t, FLOOR_SHIFT, 90)).thenIdle(QUARTER).thenExecute(() -> {
            at(t, FLOOR, 90);
            Vec3 there = t.absoluteVec(Vec3.atBottomCenterOf(FLOOR.offset(0, 2, 2)));
            t.assertTrue(pig.position().distanceTo(there) < 0.1, "The pig is at " + t.relativeVec(pig.position()));
        }).thenSucceed();
    }

    /** What happens when a world closes and opens again while something hangs at an angle. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void anAngleSurvivesARestart(GameTestHelper t) {
        CompoundTag saved = new CompoundTag();
        floorBearing(t);
        door(t);
        t.startSequence().thenIdle(15).thenExecute(() -> turn(t, FLOOR_SHIFT, 45)).thenIdle(QUARTER).thenExecute(() -> {
            Swinging door = loose(t).getFirst();
            t.assertTrue(door.save(saved), "It should be saved");
            CompoundTag bearing = BusTests.machine(t, FLOOR).saveWithFullMetadata(t.getLevel().registryAccess());
            door.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            t.setBlock(FLOOR, Blocks.AIR);
            t.setBlock(FLOOR, Content.BEARING.get().defaultBlockState().setValue(MachineBlock.Mounted.FACE, AttachFace.FLOOR));
            BusTests.machine(t, FLOOR).loadWithComponents(bearing, t.getLevel().registryAccess());
        }).thenIdle(15).thenExecute(() -> t.getLevel().addFreshEntity(EntityType.loadEntityRecursive(saved, t.getLevel(), e -> e))).thenIdle(5).thenExecute(() -> {
            t.assertTrue(loose(t).size() == 1 && BusTests.machine(t, FLOOR).reading().startsWith("at 45 degrees"), "It is " + BusTests.machine(t, FLOOR).reading());
            turn(t, FLOOR_SHIFT, -45);
        }).thenIdle(QUARTER).thenExecute(() -> steel(t, (x, z) -> z == 0 && x >= 0 && x < 3)).thenSucceed();
    }

    /** Close to the hinge it rises too slowly to notice in a single tick. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aDrawbridgeStaysDownUnderPeople(GameTestHelper t) {
        wallBearing(t);
        for (int x = 0; x < 5; x++) t.setBlock(WALL.offset(x, -1, -1), Content.STEEL_PLATE.get());
        t.setBlock(WALL.north(), Content.STEEL_PLATE.get());
        weld(t, WALL.offset(0, -1, -1), WALL.offset(4, 0, -1));
        Mob pig = t.spawnWithNoFreeWill(EntityType.PIG, new Vec3(WALL.getX() + 1.6, WALL.getY(), WALL.getZ() - 0.5));
        t.startSequence().thenIdle(15).thenExecute(() -> order(t, WALL_SHIFT, "1")).thenIdle(QUARTER).thenExecute(() -> {
            t.assertTrue(BusTests.machine(t, WALL).reading().contains("in the way"), "It should wait for the pig: " + BusTests.machine(t, WALL).reading());
            t.assertTrue(Math.abs(pig.getY() - t.absoluteVec(Vec3.atLowerCornerOf(WALL)).y) < 0.1, "The pig fell");
            order(t, WALL_SHIFT, "turn 0");
        }).thenIdle(20).thenExecute(() -> at(t, WALL, 0)).thenSucceed();
    }

    /** A hatch tips about a level axis, and what cannot stand on its side stays loose. */
    @GameTest(template = "empty", timeoutTicks = 500)
    public static void aHatchTips(GameTestHelper t) {
        wallBearing(t);
        for (int x = 0; x < 3; x++) t.setBlock(WALL.offset(x, 0, -1), Content.STEEL_PLATE.get());
        t.setBlock(WALL.offset(2, 0, -2), facing(Content.LAMP.get(), Direction.NORTH));
        weld(t, WALL.north(), WALL.offset(2, 0, -1));
        t.startSequence().thenIdle(15).thenExecute(() -> turn(t, WALL_SHIFT, 90)).thenIdle(QUARTER).thenExecute(() -> {
            // Seen from the front, clockwise from the left is up.
            at(t, WALL, 90);
            for (int i = 0; i < 3; i++) t.assertTrue(t.getBlockState(WALL.offset(0, i, -1)).is(Content.STEEL_PLATE.get()), "It should stand up at " + i);
            t.setBlock(WALL.offset(1, 1, -1), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST));
        }).thenIdle(12).thenExecute(() -> turn(t, WALL_SHIFT, -90)).thenIdle(QUARTER).thenExecute(() -> {
            at(t, WALL, 0);
            t.assertTrue(loose(t).size() == 1 && t.getBlockState(WALL.north()).isAir(), "A ladder cannot lie down, so all of it should stay loose");
        }).thenExecute(() -> turn(t, WALL_SHIFT, 90)).thenIdle(QUARTER).thenExecute(() -> {
            at(t, WALL, 90);
            t.assertTrue(t.getBlockState(WALL.offset(1, 1, -1)).is(Blocks.LADDER) && loose(t).isEmpty(), "The ladder should be back");
        }).thenSucceed();
    }

    /** Orders that come at any moment. A switch says where it should end. */
    @GameTest(template = "empty", timeoutTicks = 1500)
    public static void itEndsWhereItShould(GameTestHelper t) {
        wallBearing(t);
        for (int i = -2; i <= 2; i++) t.setBlock(WALL.offset(i, 0, -1), Content.STEEL_PLATE.get());
        weld(t, WALL.offset(-2, 0, -1), WALL.offset(2, 0, -1));
        BusTests.machine(t, WALL_SHIFT).configure("turn", "90");
        Random random = new Random(7);
        GameTestSequence s = t.startSequence().thenIdle(15);
        for (int i = 0; i < 40; i++) {
            String to = String.valueOf(random.nextInt(2));
            s.thenExecute(() -> all(t, to)).thenIdle(1 + random.nextInt(8));
        }
        for (int i = 0; i < 6; i++) {
            boolean on = i % 2 == 0;
            s.thenExecute(() -> all(t, on ? "1" : "0")).thenIdle(QUARTER).thenExecute(() -> {
                at(t, WALL, on ? 90 : 0);
                for (int x = -2; x <= 2; x++) t.assertTrue(t.getBlockState(WALL.offset(on ? 0 : x, on ? x : 0, -1)).is(Content.STEEL_PLATE.get()), "Wrong at " + x + " when " + on);
            });
        }
        s.thenSucceed();
    }

    private static void all(GameTestHelper t, String order) { BusTests.machine(t, WALL_SHIFT).receive("data", new Frame("switch", Frame.EVERYONE, Frame.SET, order)); }

    /**
     * Someone puts a bearing right on the front of a gearbox, and something on the bearing. It turns as soon as it is there, as fast as the
     * shaft and the same way.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aBearingTurnsWithTheGearboxBehindIt(GameTestHelper t) {
        BlockPos box = WALL.south();
        wallBearing(t);
        t.setBlock(WALL, Blocks.AIR);
        t.setBlock(box, facing(Content.GEAR_CASE.get(), Direction.NORTH));
        BusTests.machine(t, box).configure("gears", "5b:basic_small 2b:basic_large 2f:basic_small 5f:basic_large");
        BusTests.click(t, t.makeMockPlayer(GameType.SURVIVAL), box, t.absoluteVec(Vec3.atCenterOf(box)).add(0, 0, -0.5), Direction.NORTH, Content.BEARING.toStack());
        double[] was = new double[1];
        // A quarter of 180 rpm is 13.5 degrees a tick. Clockwise from behind is the other way around from the front.
        t.startSequence().thenIdle(5).thenExecute(() -> {
            t.assertTrue(t.getBlockState(WALL).is(Content.BEARING.get()), "There should be a bearing");
            t.assertTrue(((Bearing) BusTests.machine(t, WALL)).rpm() == -45, "The bearing turns at " + ((Bearing) BusTests.machine(t, WALL)).rpm());
            t.setBlock(WALL.north(), Content.STEEL_PLATE.get());
        }).thenIdle(30).thenExecute(() -> was[0] = angle(t)).thenIdle(10).thenExecute(() -> {
            double way = Mth.wrapDegrees(angle(t) - was[0]);
            t.assertTrue(Math.abs(way + 135) < 1e-3, "It turned " + way + " degrees in ten ticks");
        }).thenSucceed();
    }

    private static double angle(GameTestHelper t) { return ((Bearing) BusTests.machine(t, WALL)).load().angle(1); }
}
