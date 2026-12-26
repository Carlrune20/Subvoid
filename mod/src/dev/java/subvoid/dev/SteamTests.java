package subvoid.dev;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.api.Frame;
import subvoid.api.PortKey;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.wiring.Wiring;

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
            System.out.println("WELL " + all);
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
            System.out.println("CORE " + all);
            t.assertTrue(first(t, core) < 300 && first(t, dynamo) > 650, all);
            // Nothing is lost when the world is closed
            String before = reads(t, core);
            BusTests.machine(t, core).loadWithComponents(BusTests.machine(t, core).saveWithoutMetadata(t.getLevel().registryAccess()), t.getLevel().registryAccess());
            t.assertTrue(reads(t, core).startsWith("20 degrees") && reads(t, core).contains("rods 100% out, water 100%"), before + ", and after loading " + reads(t, core));
            tell(t, pump, "0");
        }).thenWaitUntil(() -> t.assertTrue(first(t, core) > 700, "It is at " + reads(t, core))).thenExecute(() -> {
            System.out.println("DRY " + t.getTick() + " " + reads(t, core));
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
            System.out.println("HOLD " + all);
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
                .thenWaitUntil(() -> t.assertTrue(t.getBlockState(core).isAir() && t.getBlockState(core.west()).isAir(), "It still stands")).thenExecute(() -> System.out.println("MELT " + t.getTick())).thenSucceed();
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
}
