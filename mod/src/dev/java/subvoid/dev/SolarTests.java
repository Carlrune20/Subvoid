package subvoid.dev;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.api.Frame;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Arms;
import subvoid.mod.content.Content;
import subvoid.mod.content.Solar;
import subvoid.mod.sky.Skies;
import subvoid.sim.hardware.Chip;
import subvoid.sim.shell.Firmware;
import subvoid.sim.shell.Programmer;

/** Tables of solar panels and the sensor that steers them. They change the time of day, so each time has a batch of its own. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class SolarTests {
    private static final String NOON = "solar_noon", NIGHT = "solar_night", MORNING = "solar_morning";
    private static final BlockPos ARRAY = new BlockPos(5, 2, 5), LAMP = new BlockPos(12, 3, 9), SENSOR = new BlockPos(10, 2, 3), CHIP = new BlockPos(13, 3, 3), GENERATOR = new BlockPos(14, 2, 13);
    /** The script in docs/power-plants.md. */
    private static final String FOLLOW = """
            # Follows the sun
            while true; do
              read sun light < /dev/sun_sensor0
              echo $sun > /dev/solar_array0
              sleep 5
            done
            """;

    private SolarTests() {}

    private static void sky(ServerLevel level, long time) {
        level.setDayTime(time);
        Skies.set(level, "clear_haze");
    }

    @BeforeBatch(batch = NOON) public static void noon(ServerLevel level) { sky(level, 6000); }
    @BeforeBatch(batch = NIGHT) public static void night(ServerLevel level) { sky(level, 6000); }
    @BeforeBatch(batch = MORNING) public static void morning(ServerLevel level) { sky(level, 2500); }
    @AfterBatch(batch = NOON) public static void afterNoon(ServerLevel level) { after(level); }
    @AfterBatch(batch = NIGHT) public static void afterNight(ServerLevel level) { after(level); }
    @AfterBatch(batch = MORNING) public static void afterMorning(ServerLevel level) { after(level); }

    private static void after(ServerLevel level) {
        level.setDayTime(0);
        Skies.set(level, "");
    }

    private static Solar.Array array(GameTestHelper t) { return (Solar.Array) BusTests.machine(t, ARRAY); }

    private static Player build(GameTestHelper t) {
        BusTests.floor(t);
        t.setBlock(ARRAY, Content.SOLAR_ARRAY.get());
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        ItemStack panels = Content.SOLAR_PANEL.toStack(8);
        while (array(t).accepts(panels)) array(t).insert(player, panels);
        t.assertTrue(array(t).panels() == Solar.PLACES && panels.getCount() == 2, "It has " + array(t).panels() + " panels");
        return player;
    }

    /** The second number of its state, in watts. */
    private static int watts(GameTestHelper t) {
        String reading = array(t).reading();
        return Integer.parseInt(reading.replaceFirst(".* of ([0-9]+) W.*", "$1"));
    }

    @GameTest(template = "empty", batch = NIGHT, timeoutTicks = 200)
    public static void panelsLightALampByDay(GameTestHelper t) {
        build(t);
        t.setBlock(LAMP, Content.LAMP.get());
        BusTests.connect(t, ARRAY, "power", LAMP, "power", 2_000_000);
        t.startSequence().thenWaitUntil(() -> BusTests.active(t, LAMP, true)).thenExecute(() -> t.assertTrue(watts(t) > 200 && watts(t) <= 300, array(t).reading()))
                .thenExecute(() -> t.getLevel().setDayTime(18000)).thenWaitUntil(() -> BusTests.active(t, LAMP, false)).thenExecute(() -> t.assertTrue(array(t).reading().endsWith("night"), array(t).reading())).thenSucceed();
    }

    @GameTest(template = "empty", batch = NOON, timeoutTicks = 500)
    public static void turningAwayAndShadeTakePower(GameTestHelper t) {
        Player player = build(t);
        int[] best = new int[1];
        t.startSequence().thenIdle(25).thenExecute(() -> best[0] = watts(t))
                .thenExecute(() -> array(t).receive("data", new Frame("test", "array", Frame.SET, "1"))).thenIdle(10).thenExecute(() -> t.assertTrue(array(t).reading().contains("faces 180"), "A switch turned it: " + array(t).reading()))
                .thenExecute(() -> { for (int i = 0; i < 6; i++) array(t).use(player); })
                .thenIdle(180).thenExecute(() -> {
                    t.assertTrue(array(t).reading().contains("faces 270"), array(t).reading());
                    t.assertTrue(watts(t) < best[0] * 0.75, "Turned away it gives " + watts(t) + " instead of " + best[0]);
                    array(t).receive("data", new Frame("test", "array", Frame.SET, "180"));
                }).thenIdle(180).thenExecute(() -> t.assertTrue(watts(t) > best[0] * 0.95, "Turned back it gives " + watts(t)))
                // A wall to the south hides the sun from all of it
                .thenExecute(() -> { for (int x = 1; x < 10; x++) for (int y = 2; y < 9; y++) t.setBlock(x, y, 8, Content.CONCRETE.get()); })
                .thenIdle(25).thenExecute(() -> t.assertTrue(array(t).reading().endsWith("in the shade") && watts(t) < best[0] * 0.3, array(t).reading()))
                .thenExecute(() -> { for (int x = 1; x < 10; x++) for (int y = 2; y < 9; y++) t.setBlock(x, y, 8, Blocks.GLASS); })
                .thenIdle(25).thenExecute(() -> t.assertTrue(watts(t) > best[0] * 0.95, "Behind glass: " + array(t).reading())).thenSucceed();
    }

    @GameTest(template = "empty", batch = MORNING, timeoutTicks = 500)
    public static void aScriptFollowsTheSun(GameTestHelper t) {
        build(t);
        t.setBlock(SENSOR, Content.SUN_SENSOR.get());
        BusTests.onWall(t, CHIP, Block.byItem(Content.microcontroller(Chip.BASIC).getItem()));
        t.setBlock(GENERATOR, Content.GENERATOR.get());
        BusTests.machine(t, GENERATOR).use();
        BusTests.connect(t, GENERATOR, "power", CHIP, "power", 2_000_000);
        BusTests.connect(t, SENSOR, "data", CHIP, "data", 256);
        BusTests.connect(t, ARRAY, "data", CHIP, "data", 256);
        ((Programmer) BusTests.machine(t, CHIP)).flash(Firmware.of(FOLLOW, false));
        t.startSequence().thenIdle(350).thenExecute(() -> {
            String sun = BusTests.machine(t, SENSOR).reading().replaceFirst("sun at ([0-9]+) .*", "$1");
            double off = array(t).bearing(t.getLevel().getGameTime()) - Integer.parseInt(sun);
            t.assertTrue(Math.abs(off) < 6 && Integer.parseInt(sun) < 150, "The sun is at " + sun + ": " + array(t).reading() + ". The script says " + BusTests.machine(t, CHIP).reading());
        }).thenSucceed();
    }

    /** It needs its room, everything in it belongs together, and nothing is lost. */
    @GameTest(template = "empty", batch = NOON)
    public static void aTableComesAndGoesAsOne(GameTestHelper t) {
        Player player = build(t);
        BlockPos part = ARRAY.offset(1, 1, 1), far = ARRAY.offset(-1, 2, -1);
        t.startSequence().thenIdle(2).thenExecute(() -> {
            t.assertTrue(!t.getBlockState(part).isAir() && !t.getBlockState(far).isAir(), "The table takes no space");
            BlockPos beside = t.absolutePos(ARRAY.offset(2, 0, 0));
            var hit = new BlockHitResult(Vec3.atBottomCenterOf(beside), Direction.UP, beside.below(), false);
            var context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, Content.SOLAR_ARRAY.toStack(), hit);
            t.assertTrue(Content.SOLAR_ARRAY.get().getStateForPlacement(context) == null, "Two tables fit into one space");
            BusTests.click(t, player, part, Vec3.atCenterOf(t.absolutePos(part)), Direction.UP, Arms.MELEE.get(1).toStack());
            t.assertTrue(array(t).panels() == Solar.PLACES - 1 && player.getInventory().contains(Content.SOLAR_PANEL.toStack()), "The wrench took no panel");
            t.getLevel().destroyBlock(t.absolutePos(part), true);
            for (BlockPos pos : List.of(ARRAY, part, far)) t.assertBlockPresent(Blocks.AIR, pos);
            t.assertItemEntityCountIs(Content.SOLAR_PANEL.get(), ARRAY, 3, Solar.PLACES - 1);
            t.assertItemEntityCountIs(Content.SOLAR_ARRAY.asItem(), ARRAY, 3, 1);
        }).thenSucceed();
    }
}
