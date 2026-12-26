package subvoid.dev;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredBlock;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Arms;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.WindPower;
import subvoid.mod.sky.Winds;
import subvoid.sim.hardware.Chip;
import subvoid.sim.shell.Firmware;
import subvoid.sim.shell.Programmer;

/** Turbines in the wind and in a storm. They change the wind of the world, so each kind of it has a batch of its own. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class WindTests {
    private static final String FAIR = "wind_fair", STORM = "wind_storm", SHELTER = "wind_shelter";
    /** Over open land. The tests run far below it, where only half of that is left. */
    private static final double BREEZE = 17, GALE = 50;
    /** The rotor turns in front of its block, which is on top of a tower. */
    private static final BlockPos TURBINE = new BlockPos(4, 8, 6), FOOT = new BlockPos(4, 3, 6), BRAKE = new BlockPos(4, 3, 8), DYNAMO = new BlockPos(4, 3, 9);
    private static final BlockPos BATTERY = new BlockPos(4, 2, 12), GAUGE = new BlockPos(8, 9, 12), CHIP = new BlockPos(11, 3, 12), GENERATOR = new BlockPos(14, 2, 14);
    /** The script in docs/power-plants.md. */
    private static final String HOLD = """
            # Holds the rotor while the wind is too strong
            while true; do
              read wind most < /dev/wind_gauge0
              if [ $most -gt 13 ]; then
                echo 1 > /dev/brake0
              else
                echo 0 > /dev/brake0
              fi
              sleep 1
            done
            """;

    private WindTests() {}

    @BeforeBatch(batch = FAIR) public static void fair(ServerLevel level) { Winds.set(level, BREEZE); }
    @BeforeBatch(batch = STORM) public static void storm(ServerLevel level) { Winds.set(level, BREEZE); }
    @BeforeBatch(batch = SHELTER) public static void shelter(ServerLevel level) { Winds.set(level, BREEZE); }
    @AfterBatch(batch = FAIR) public static void afterFair(ServerLevel level) { Winds.set(level, -1); }
    @AfterBatch(batch = STORM) public static void afterStorm(ServerLevel level) { Winds.set(level, -1); }
    @AfterBatch(batch = SHELTER) public static void afterShelter(ServerLevel level) { Winds.set(level, -1); }

    private static WindPower.Turbine turbine(GameTestHelper t, BlockPos at) { return (WindPower.Turbine) BusTests.machine(t, at); }

    private static double speed(GameTestHelper t) { return Math.abs(turbine(t, TURBINE).rpm()); }

    /** The strength that a turbine says it has, in meters a second. */
    private static double wind(GameTestHelper t, BlockPos at) {
        String reading = turbine(t, at).reading();
        t.assertTrue(reading.startsWith("wind "), reading);
        return Double.parseDouble(reading.split(" ")[1]);
    }

    private static Player raise(GameTestHelper t, BlockPos at, DeferredBlock<MachineBlock> block) {
        SteamTests.put(t, at, block.get(), Direction.NORTH);
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        ItemStack blades = Content.ROTOR_BLADE.toStack(4);
        while (turbine(t, at).accepts(blades)) turbine(t, at).insert(player, blades);
        t.assertTrue(turbine(t, at).blades() == WindPower.BLADES && blades.getCount() == 1, "It has " + turbine(t, at).blades() + " blades");
        return player;
    }

    /** A turbine on a tower. Gears at its foot turn a brake and a dynamo four times as fast. */
    private static Player plant(GameTestHelper t) {
        BusTests.floor(t);
        for (int y = FOOT.getY() + 1; y < TURBINE.getY(); y++) t.setBlock(TURBINE.atY(y), Content.TOWER_SHAFT.get());
        SteamTests.put(t, FOOT, Content.CORNER_GEARBOX.get(), Direction.EAST);
        BusTests.machine(t, FOOT).loadWithComponents(BusTests.settings("gears", "up:advanced_large left:advanced_small"), t.getLevel().registryAccess());
        SteamTests.put(t, FOOT.south(), Content.GEARBOX.get(), Direction.SOUTH);
        SteamTests.put(t, BRAKE, Content.BRAKE.get(), Direction.SOUTH);
        SteamTests.put(t, DYNAMO, Content.DYNAMO.get(), Direction.SOUTH);
        SteamTests.put(t, BATTERY, Content.POWER_RIG.get(), Direction.NORTH);
        BusTests.machine(t, BATTERY).loadWithComponents(BusTests.settings("cells", "4", "charge", "10"), t.getLevel().registryAccess());
        for (BlockPos pos : BlockPos.betweenClosed(FOOT.below(), DYNAMO.below())) t.setBlock(pos.immutable(), Content.CONCRETE.get());
        BusTests.connect(t, DYNAMO, "power", BATTERY, "power", 2_000_000);
        return raise(t, TURBINE, Content.WIND_TURBINE);
    }

    @GameTest(template = "empty_tower", skyAccess = true, batch = FAIR, timeoutTicks = 800)
    public static void windTurnsADynamo(GameTestHelper t) {
        Player player = plant(t);
        t.startSequence().thenIdle(600).thenExecute(() -> {
            double wind = wind(t, TURBINE), watts = SteamTests.first(t, DYNAMO), most = 0.8 * 0.72 * Math.pow(wind, 3);
            t.assertTrue(wind > 5 && Math.abs(speed(t) - 8 * wind) < 5, turbine(t, TURBINE).reading());
            t.assertTrue(watts > most * 0.8 && watts < most, "The dynamo gives " + BusTests.machine(t, DYNAMO).reading() + " of " + most + " W, " + turbine(t, TURBINE).reading());
            // It stands still without one of its blades
            turbine(t, TURBINE).insert(player, Arms.MELEE.get(1).toStack());
            t.assertTrue(player.getInventory().contains(Content.ROTOR_BLADE.toStack()), "The wrench took no blade");
        }).thenIdle(5).thenExecute(() -> t.assertTrue(speed(t) == 0 && turbine(t, TURBINE).reading().equals("2 of 3 blades"), turbine(t, TURBINE).reading())).thenSucceed();
    }

    /** A storm breaks the rotor that nobody holds. A script brakes the other one in time. */
    @GameTest(template = "empty_tower", skyAccess = true, batch = STORM, timeoutTicks = 4000)
    public static void aScriptSavesTheRotorInAStorm(GameTestHelper t) {
        plant(t);
        BlockPos alone = new BlockPos(12, 8, 6);
        raise(t, alone, Content.WIND_TURBINE);
        t.setBlock(GAUGE.below(), Content.CONCRETE.get());
        t.setBlock(GAUGE, Content.WIND_GAUGE.get());
        BusTests.onWall(t, CHIP, Block.byItem(Content.microcontroller(Chip.BASIC).getItem()));
        t.setBlock(GENERATOR, Content.GENERATOR.get());
        BusTests.machine(t, GENERATOR).use();
        BusTests.connect(t, GENERATOR, "power", CHIP, "power", 2_000_000);
        for (int y = 2; y < GAUGE.getY(); y++) t.setBlock(GAUGE.atY(y), Content.CONCRETE.get());
        BusTests.connect(t, GAUGE, "data", CHIP, "data", 256);
        BusTests.connect(t, BRAKE, "data", CHIP, "data", 256);
        ((Programmer) BusTests.machine(t, CHIP)).flash(Firmware.of(HOLD, false));
        t.startSequence().thenIdle(300).thenExecute(() -> {
            t.assertTrue(speed(t) > 40, "Before the storm: " + turbine(t, TURBINE).reading() + ". The script says " + BusTests.machine(t, CHIP).reading());
            Winds.set(t.getLevel(), GALE);
        }).thenIdle(100).thenExecute(() -> t.assertTrue(speed(t) == 0, "The brake is " + BusTests.machine(t, BRAKE).reading() + " with " + BusTests.machine(t, GAUGE).reading() + ". The script says " + BusTests.machine(t, CHIP).reading()))
                .thenWaitUntil(() -> t.assertTrue(turbine(t, alone).blades() < WindPower.BLADES, "It holds in the storm: " + turbine(t, alone).reading()))
                .thenExecute(() -> {
                    t.assertTrue(turbine(t, TURBINE).blades() == WindPower.BLADES && !turbine(t, TURBINE).reading().contains("worn"), "The one with the brake: " + turbine(t, TURBINE).reading());
                    Winds.set(t.getLevel(), BREEZE);
                })
                // The strongest wind of the last minute has to be over first
                .thenIdle(600).thenExecute(() -> t.assertTrue(speed(t) == 0, "The brake is off too early")).thenIdle(1000).thenExecute(() -> t.assertTrue(speed(t) > 40, "After the storm: " + turbine(t, TURBINE).reading())).thenSucceed();
    }

    /** Walls take the wind, a block between the blades stops them, and there is none in a closed room. */
    @GameTest(template = "empty_tower", skyAccess = true, batch = SHELTER, timeoutTicks = 900)
    public static void turbinesNeedOpenAir(GameTestHelper t) {
        BlockPos at = new BlockPos(8, 5, 8);
        BusTests.floor(t);
        raise(t, at, Content.UPRIGHT_WIND_TURBINE);
        double[] open = new double[1];
        t.startSequence().thenIdle(200).thenExecute(() -> {
            open[0] = wind(t, at);
            t.assertTrue(Math.abs(turbine(t, at).rpm()) > 30, turbine(t, at).reading());
            for (int x = 5; x < 12; x++) for (int y = 5; y < 10; y++) t.setBlock(x, y, 5, Content.CONCRETE.get());
        }).thenIdle(45).thenExecute(() -> {
            t.assertTrue(wind(t, at) < open[0] * 0.9, "Behind a wall it has " + wind(t, at) + " instead of " + open[0]);
            t.setBlock(at.offset(1, 2, 0), Content.CONCRETE.get());
        }).thenIdle(45).thenExecute(() -> {
            t.assertTrue(turbine(t, at).rpm() == 0 && turbine(t, at).reading().startsWith("something"), turbine(t, at).reading());
            t.setBlock(at.offset(1, 2, 0), Blocks.AIR);
            for (int x = 5; x < 12; x++) for (int z = 5; z < 12; z++) for (int y = 5; y < 10; y++) if (x == 5 || x == 11 || z == 5 || z == 11 || y == 9) t.setBlock(x, y, z, Content.CONCRETE.get());
        }).thenIdle(300).thenExecute(() -> t.assertTrue(turbine(t, at).rpm() == 0 && wind(t, at) < 3, "In a room: " + turbine(t, at).reading())).thenSucceed();
    }
}
