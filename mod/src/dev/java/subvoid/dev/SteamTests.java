package subvoid.dev;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.api.Frame;
import subvoid.api.PortKey;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.wiring.Wiring;
import subvoid.sim.steam.Fuel;

/** Power plants: what turns, what boils and what flows. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class SteamTests {
    private SteamTests() {}

    static void put(GameTestHelper t, BlockPos at, Block block, Direction front) { t.setBlock(at, block.defaultBlockState().setValue(MachineBlock.Facing.FACING, front)); }

    /** The first number in what a machine says. */
    static double first(GameTestHelper t, BlockPos at) { return Double.parseDouble(BusTests.machine(t, at).reading().split(" ")[0].replace(",", "")); }

    /** A motor turns a fan and a dynamo. The dynamo charges a battery with what is left over, and never slows the fan down. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aDynamoTakesOnlyWhatIsLeft(GameTestHelper t) {
        BlockPos motor = new BlockPos(8, 2, 10), dynamo = motor.north(), fan = dynamo.north(), battery = new BlockPos(12, 2, 9);
        BusTests.floor(t);
        BusTests.generator(t);
        put(t, motor, Content.MOTOR.get(), Direction.NORTH);
        put(t, dynamo, Content.DYNAMO.get(), Direction.NORTH);
        put(t, fan, Content.FAN.get(), Direction.NORTH);
        put(t, battery, Content.POWER_RIG.get(), Direction.NORTH);
        BusTests.machine(t, battery).loadWithComponents(BusTests.settings("cells", "4", "charge", "10"), t.getLevel().registryAccess());
        BusTests.connect(t, new BlockPos(2, 2, 2), "power", motor, "power", 2_000_000);
        BusTests.connect(t, dynamo, "power", battery, "power", 2_000_000);
        t.startSequence().thenIdle(3).thenExecuteFor(100, () -> t.assertTrue(BusTests.machine(t, fan).reading().contains("180 rpm"), "The fan is at " + BusTests.machine(t, fan).reading()))
                .thenExecute(() -> t.assertTrue(first(t, dynamo) > 170 && first(t, dynamo) < 190, "The dynamo gives " + BusTests.machine(t, dynamo).reading()))
                .thenSucceed();
    }

    private static final Direction OUT = Direction.EAST;

    private static void put(GameTestHelper t, Block block, BlockPos... places) { for (BlockPos at : places) t.setBlock(at, block); }

    private static void settings(GameTestHelper t, BlockPos at, String... pairs) { BusTests.machine(t, at).loadWithComponents(BusTests.settings(pairs), t.getLevel().registryAccess()); }

    private static void wire(GameTestHelper t, BlockPos a, BlockPos b) {
        PortKey from = new PortKey(Convert.key(t.absolutePos(a)), "power"), to = new PortKey(Convert.key(t.absolutePos(b)), "power");
        Wiring.Outcome outcome = Wiring.connect(t.getLevel(), from, to, List.of(), "subvoid:red_wire", 2_000_000);
        // A plant that stands in the air has nothing for a wire to lie on
        if (outcome == Wiring.Outcome.NO_ROUTE) outcome = Wiring.connect(t.getLevel(), from, to, List.of(), true, "subvoid:red_wire", 2_000_000);
        t.assertTrue(outcome == Wiring.Outcome.CONNECTED, "Wire from " + a + " to " + b + ": " + outcome);
    }

    /** Tells a machine something, like a computer does. */
    private static void tell(GameTestHelper t, BlockPos at, String what) { BusTests.machine(t, at).receive("data", new Frame("test", BusTests.machine(t, at).address(), Frame.SET, what)); }

    private static String reads(GameTestHelper t, BlockPos at) { return BusTests.machine(t, at).reading(); }

    /**
     * A row of turbines from x = 7 on, with condensers below and a dynamo at its end, which charges a battery. The condensers' water goes into a tank and to a
     * pump at x = 5, which feeds what is at x = 4. Steam comes in above the first turbine.
     */
    private static void plant(GameTestHelper t, int y, int stages, BlockPos battery) {
        for (int i = 0; i < stages; i++) {
            put(t, new BlockPos(7 + i, y, 8), Content.STEAM_TURBINE.get(), OUT);
            put(t, new BlockPos(7 + i, y - 1, 8), Content.CONDENSER.get(), OUT);
        }
        put(t, new BlockPos(7 + stages, y, 8), Content.DYNAMO.get(), OUT);
        put(t, Content.WATER_PIPE.get(), new BlockPos(6, y, 8), new BlockPos(6, y - 1, 8));
        put(t, new BlockPos(6, y - 1, 9), Content.WATER_TANK.get(), OUT);
        settings(t, new BlockPos(6, y - 1, 9), "fill", "50");
        put(t, new BlockPos(5, y, 8), Content.WATER_PUMP.get(), Direction.WEST);
        put(t, Content.STEAM_PIPE.get(), new BlockPos(4, y + 1, 8), new BlockPos(4, y + 2, 8), new BlockPos(5, y + 2, 8), new BlockPos(6, y + 2, 8), new BlockPos(7, y + 2, 8), new BlockPos(7, y + 1, 8));
        put(t, battery, Content.CELL_BANKS.get(1).get(), Direction.NORTH);
        settings(t, battery, "cells", "4", "charge", "10");
        wire(t, battery, new BlockPos(5, y, 8));
        wire(t, new BlockPos(7 + stages, y, 8), battery);
    }

    /** Water goes around: the well boils it, the turbine uses it, the condensers catch it and the pump brings it back. */
    @GameTest(template = "empty", timeoutTicks = 3000)
    public static void aWellMakesPower(GameTestHelper t) {
        BlockPos tap = new BlockPos(4, 10, 8), tank = new BlockPos(6, 9, 9), dynamo = new BlockPos(9, 10, 8);
        for (int y = 2; y < 10; y++) t.setBlock(4, y, 8, Content.PIPE.get());
        put(t, tap, Content.GEOTHERMAL_TAP.get(), Direction.NORTH);
        plant(t, 10, 2, new BlockPos(12, 10, 11));
        double[] water = new double[1];
        t.startSequence().thenIdle(1200).thenExecute(() -> water[0] = first(t, tank)).thenIdle(600).thenExecute(() -> {
            String all = reads(t, tap) + " | " + reads(t, dynamo.west()) + " | " + reads(t, dynamo.west().below()) + " | " + reads(t, dynamo) + " | " + reads(t, tank) + " | " + reads(t, new BlockPos(5, 10, 8));
            t.assertTrue(first(t, dynamo) > 250 && first(t, dynamo) < 780, all);
            t.assertTrue(first(t, tank) >= water[0] - 5, "It loses water, from " + water[0] + ": " + all);
        }).thenSucceed();
    }

    private static final String SAFE = "WFW WFW WWW WFW WFW WWW";

    /** The simple layout runs at full power for as long as someone likes. Without its pump it gets too hot, but not at once, and dropping the rods saves it. */
    @GameTest(template = "empty", timeoutTicks = 12000)
    public static void aReactorMakesPowerAndCanBeSaved(GameTestHelper t) {
        BlockPos core = new BlockPos(4, 3, 8), dynamo = new BlockPos(11, 3, 8), pump = new BlockPos(5, 3, 8);
        BusTests.floor(t);
        put(t, core, Content.REACTOR_CORE.get(), Direction.NORTH);
        settings(t, core, "layout", SAFE, "water", "100");
        plant(t, 3, 4, new BlockPos(8, 2, 12));
        tell(t, core, "100");
        t.startSequence().thenIdle(2400).thenExecute(() -> {
            String all = reads(t, core) + " | " + reads(t, dynamo.west()) + " | " + reads(t, dynamo.west().below()) + " | " + reads(t, dynamo) + " | " + reads(t, pump);
            t.assertTrue(first(t, core) < 300 && first(t, dynamo) > 650, all);
            // Nothing is lost when the world is closed
            String before = reads(t, core);
            BusTests.machine(t, core).loadWithComponents(BusTests.machine(t, core).saveWithoutMetadata(t.getLevel().registryAccess()), t.getLevel().registryAccess());
            t.assertTrue(reads(t, core).startsWith("20 degrees") && reads(t, core).contains("rods 100% out, water 100%"), before + ", and after loading " + reads(t, core));
            tell(t, pump, "0");
        }).thenWaitUntil(() -> t.assertTrue(first(t, core) > 700, "It is at " + reads(t, core))).thenExecute(() -> {
            tell(t, core, "0");
            tell(t, pump, "100");
        }).thenIdle(100).thenExecute(() -> t.assertTrue(first(t, core) < 900, "It got to " + reads(t, core))).thenWaitUntil(() -> t.assertTrue(first(t, core) < 300, "It stays at " + reads(t, core))).thenSucceed();
    }

    private static double both(GameTestHelper t) { return Plant.DYNAMOS.stream().mapToDouble(at -> first(t, at.above())).sum(); }

    /** A plant that melts when its rods stay out is held just below the alarm by a script on a chip, and gives far more than the simple one. */
    @GameTest(template = "empty", timeoutTicks = 6000)
    public static void aScriptHoldsAStrongReactor(GameTestHelper t) {
        BusTests.floor(t);
        Plant.reactor(t.getLevel(), t.absolutePos(BlockPos.ZERO.above()), Plant.SCRIPT);
        BlockPos core = Plant.CORE.above();
        double[] most = new double[1];
        t.onEachTick(() -> most[0] = Math.max(most[0], first(t, core)));
        t.startSequence().thenIdle(4000).thenExecute(() -> {
            StringBuilder all = new StringBuilder("most " + most[0]);
            for (BlockPos at : List.of(core, core.east(), core.east().north(3), Plant.TANK.above(), Plant.CHIP.above(), Plant.DYNAMOS.get(0).above(), Plant.DYNAMOS.get(1).above(), Plant.DYNAMOS.get(0).above().west(), Plant.DYNAMOS.get(1).above().west(), Plant.DYNAMOS.get(0).west(), Plant.BATTERY.above())) all.append("\n   ").append(reads(t, at));
            t.assertTrue(first(t, core) > 500 && most[0] < 800 && both(t) > 2000, all.toString());
        }).thenSucceed();
    }

    /** Left alone without water it melts, and takes its chamber with it. */
    @GameTest(template = "empty", timeoutTicks = 8000)
    public static void aReactorWithoutWaterMelts(GameTestHelper t) {
        BlockPos core = new BlockPos(8, 2, 8);
        BusTests.floor(t);
        put(t, core.west(), Content.REACTOR_CHAMBER.get(), Direction.NORTH);
        put(t, core, Content.REACTOR_CORE.get(), Direction.NORTH);
        settings(t, core, "layout", "FFFF FFFF WWWW FFFF FFFF WWWW", "rods", "100");
        t.startSequence().thenIdle(200).thenExecute(() -> t.assertTrue(first(t, core) > 25, "It is cold: " + reads(t, core)))
                // Fire may burn in their place
                .thenWaitUntil(() -> t.assertTrue(!t.getBlockState(core).is(Content.REACTOR_CORE) && !t.getBlockState(core.west()).is(Content.REACTOR_CHAMBER), "It still stands")).thenSucceed();
    }

    /** One that is shut down stays cold, and what comes out of it when it breaks is what was in it. */
    @GameTest(template = "empty")
    public static void aReactorGivesBackItsParts(GameTestHelper t) {
        BlockPos core = new BlockPos(8, 2, 8);
        BusTests.floor(t);
        put(t, core, Content.REACTOR_CORE.get(), Direction.NORTH);
        settings(t, core, "layout", "F");
        t.startSequence().thenIdle(20).thenExecute(() -> {
            t.assertTrue(first(t, core) == 20, reads(t, core));
            t.getLevel().destroyBlock(t.absolutePos(core), true);
        }).thenIdle(2).thenExecute(() -> t.assertItemEntityPresent(Content.FUEL_ROD.get(), core, 3)).thenSucceed();
    }

    private static BlockPos outlet(int wide) { return Plant.beside(Plant.OUTLET, wide).above(); }

    private static String pool(GameTestHelper t, int wide) {
        return Stream.concat(Stream.of(Plant.drive(wide), Plant.chip(wide), Plant.FUEL, Plant.FUEL.offset(2, 0, 2)), Stream.of(Plant.OUTLET, Plant.INLET, Plant.GENERATOR, Plant.POOL_PUMP, Plant.FEED, Plant.PRIMARY, Plant.POOL_DYNAMO, Plant.POOL_DYNAMO.north(), Plant.POOL_BATTERY).map(at -> Plant.beside(at, wide)))
                .map(at -> "\n   " + t.getBlockState(at.above()).getBlock().getDescriptionId().substring(14) + ": " + reads(t, at.above())).collect(Collectors.joining());
    }

    private static double heat(GameTestHelper t, int wide) { return Double.parseDouble(reads(t, outlet(wide)).replaceAll(".*water at [0-9]+, ([0-9,]+) W.*", "$1").replace(",", "")); }

    private static void pool(GameTestHelper t, int wide, String script) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) t.setBlock(x, 1, z, Content.CONCRETE.get());
        Plant.pool(t.getLevel(), t.absolutePos(BlockPos.ZERO.above()), wide, script);
    }

    /** A reactor out of blocks heats one loop of water, which boils another. The script pulls the rods, and they fall in when the drive loses its power. */
    @GameTest(template = "empty_tower", timeoutTicks = 9000)
    public static void aPoolReactorMakesPower(GameTestHelper t) {
        pool(t, 2, Plant.POOL_SCRIPT);
        BlockPos drive = Plant.drive(2).above(), rod = new BlockPos(3, 2, 2);
        t.startSequence().thenIdle(30).thenExecute(() -> t.assertTrue(heat(t, 2) == 0, "It works with all rods in: " + pool(t, 2)))
                .thenWaitUntil(() -> t.assertTrue(heat(t, 2) > 2000, pool(t, 2))).thenIdle(4000).thenExecute(() -> {
                    t.assertTrue(first(t, Plant.POOL_DYNAMO.above()) > 1200, pool(t, 2));
                    t.assertBlockState(rod, state -> state.is(Blocks.WATER) && state.getFluidState().isSource(), () -> "The rod leaves no water behind");
                    // The magnet lets go
                    Wiring.cutAt(t.getLevel(), t.absolutePos(drive), "power");
                }).thenIdle(60).thenExecute(() -> {
                    t.assertTrue(heat(t, 2) == 0, "It goes on: " + pool(t, 2));
                    t.assertBlockState(rod, state -> state.is(Content.CONTROL_ROD) && state.getFluidState().isSource(), () -> "The rods are not in");
                }).thenSucceed();
    }

    /** Rods hang between two blocks, and let through as much as they leave open. */
    @GameTest(template = "empty_tower", timeoutTicks = 600)
    public static void controlRodsHangAnywhere(GameTestHelper t) {
        pool(t, 2, "sleep 1; echo 40 > /dev/rods");
        BlockPos drive = Plant.drive(2).above();
        t.startSequence().thenIdle(200).thenExecute(() -> {
            t.assertTrue(reads(t, drive).contains("40% out of 40%"), reads(t, drive));
            // One layer is free, and a fifth of the next
            double expected = 4 * (Fuel.heat(1, 2) + Fuel.heat(1, 0.4));
            t.assertTrue(Math.abs(heat(t, 2) - expected) < 10, heat(t, 2) + " W instead of " + expected);
            BusTests.machine(t, drive).loadWithComponents(BusTests.machine(t, drive).saveWithoutMetadata(t.getLevel().registryAccess()), t.getLevel().registryAccess());
        }).thenIdle(100).thenExecute(() -> {
            t.assertTrue(reads(t, drive).contains("40% out of 40%"), "After loading: " + reads(t, drive));
            tell(t, drive, "0");
        }).thenIdle(150).thenExecute(() -> t.assertTrue(heat(t, 2) == 0 && t.getBlockState(new BlockPos(3, 2, 2)).is(Content.CONTROL_ROD), pool(t, 2))).thenSucceed();
    }

    /** Nine columns make far more heat than one line of turbines can use. The script gives them only what they need. */
    @GameTest(template = "empty_tower", timeoutTicks = 9000)
    public static void aScriptHoldsAStrongPoolReactor(GameTestHelper t) {
        pool(t, 3, Plant.POOL_SCRIPT);
        double[] most = new double[1];
        t.onEachTick(() -> { if (t.getTick() > 40) most[0] = Math.max(most[0], first(t, Plant.FUEL.offset(2, 1, 2))); });
        t.startSequence().thenIdle(5000).thenExecute(() -> {
            t.assertTrue(most[0] < 600 && first(t, Plant.beside(Plant.POOL_DYNAMO, 3).above()) > 1700, most[0] + pool(t, 3));
        }).thenSucceed();
    }

    /** Water that nobody cools boils away from the top, and a pump fills it up again. */
    @GameTest(template = "empty", timeoutTicks = 9000)
    public static void aPoolBoilsAwayAndFillsUp(GameTestHelper t) {
        BusTests.floor(t);
        for (int y = 2; y <= 3; y++) for (int x = 3; x <= 9; x++) for (int z = 3; z <= 9; z++) t.setBlock(x, y, z, x == 3 || x == 9 || z == 3 || z == 9 ? Content.STEEL_PLATE.get() : Blocks.WATER);
        BlockPos outlet = new BlockPos(9, 2, 5), inlet = new BlockPos(9, 2, 7), pump = inlet.east(), tank = pump.east(), battery = new BlockPos(12, 2, 11);
        List<BlockPos> fuel = List.of(new BlockPos(5, 2, 5), new BlockPos(7, 2, 5), new BlockPos(5, 2, 7), new BlockPos(7, 2, 7));
        for (BlockPos at : fuel) {
            t.setBlock(at, Content.FUEL_ASSEMBLY.get().defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
            settings(t, at, "rods", "4");
        }
        put(t, outlet, Content.VESSEL_OUTLET.get(), Direction.EAST);
        put(t, inlet, Content.VESSEL_INLET.get(), Direction.EAST);
        put(t, pump, Content.WATER_PUMP.get(), Direction.WEST);
        put(t, tank, Content.WATER_TANK.get(), Direction.NORTH);
        settings(t, tank, "fill", "100");
        put(t, battery, Content.CELL_BANKS.get(1).get(), Direction.NORTH);
        settings(t, battery, "cells", "4", "charge", "50");
        wire(t, battery, pump);
        tell(t, pump, "0");
        t.startSequence().thenWaitUntil(() -> t.assertTrue(reads(t, outlet).contains("water at 300") && reads(t, outlet).contains("water 9"), reads(t, outlet))).thenExecute(() -> {
            t.assertTrue(first(t, fuel.getFirst()) < 600, reads(t, fuel.getFirst()));
            for (BlockPos at : fuel) settings(t, at, "rods", "0");
            tell(t, pump, "100");
        }).thenWaitUntil(() -> {
            for (int x = 4; x <= 8; x++) for (int z = 4; z <= 8; z++) t.assertBlockPresent(Blocks.WATER, x, 3, z);
        }).thenExecute(() -> t.assertTrue(first(t, tank) < 15_100, "The water comes from nowhere: " + reads(t, tank))).thenSucceed();
    }

    /** Nine columns too close together, without a pump and without control rods. */
    @GameTest(template = "empty", timeoutTicks = 9000)
    public static void aPoolReactorMelts(GameTestHelper t) {
        BusTests.floor(t);
        for (int y = 2; y <= 4; y++) for (int x = 3; x <= 11; x++) for (int z = 3; z <= 11; z++) t.setBlock(x, y, z, x == 3 || x == 11 || z == 3 || z == 11 ? Content.STEEL_PLATE.get() : Blocks.WATER);
        BlockPos outlet = new BlockPos(11, 2, 7), middle = new BlockPos(7, 2, 7);
        for (int x = 5; x <= 9; x += 2) for (int z = 5; z <= 9; z += 2) {
            BlockPos at = new BlockPos(x, 2, z);
            t.setBlock(at, Content.FUEL_ASSEMBLY.get().defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
            settings(t, at, "rods", "4");
        }
        put(t, outlet, Content.VESSEL_OUTLET.get(), Direction.EAST);
        long[] alarm = new long[1];
        t.startSequence().thenIdle(100).thenExecute(() -> t.assertTrue(first(t, middle) > 25, reads(t, middle)))
                .thenWaitUntil(() -> t.assertTrue(first(t, middle) > 750, reads(t, middle) + " | " + reads(t, outlet))).thenExecute(() -> alarm[0] = t.getTick())
                .thenWaitUntil(() -> t.assertTrue(!t.getBlockState(middle).is(Content.FUEL_ASSEMBLY), "It still stands: " + reads(t, outlet))).thenExecute(() -> {
                    t.assertTrue(t.getTick() - alarm[0] > 200, "Only " + (t.getTick() - alarm[0]) + " ticks of warning");
                }).thenSucceed();
    }
}
