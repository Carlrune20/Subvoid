package subvoid.dev;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.api.Frame;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.Lights;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.Terminal;
import subvoid.sim.light.Glow;

/** Lights and the orders that change them. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class LightTests {
    private static final BlockPos GENERATOR = new BlockPos(2, 2, 2), LIGHT = new BlockPos(10, 3, 2), TERMINAL = new BlockPos(6, 2, 8);
    private static final long WIRE = 2_000_000;

    private LightTests() {}

    private static Lights.Light light(GameTestHelper t) { return (Lights.Light) BusTests.machine(t, LIGHT); }

    private static void tell(GameTestHelper t, String order) { light(t).receive("data", new Frame("test", "light", Frame.SET, order)); }

    private static boolean lit(GameTestHelper t) { return t.getBlockState(LIGHT).getValue(MachineBlock.ACTIVE); }

    private static int level(GameTestHelper t) { return t.getBlockState(LIGHT).getLightEmission(t.getLevel(), t.absolutePos(LIGHT)); }

    private static void put(GameTestHelper t, Block block) {
        BusTests.floor(t);
        BusTests.onWall(t, LIGHT, block);
    }

    private static void shines(GameTestHelper t, String color, int brightness) {
        Glow glow = light(t).glow();
        t.assertTrue(lit(t) && glow.color() == Glow.COLORS.get(color) && glow.brightness() == brightness, "It shines like " + glow + ", lit: " + lit(t));
    }

    /** White without a data wire, and then whatever a terminal says. */
    @GameTest(template = "empty")
    public static void aComputerChangesTheColorOfALight(GameTestHelper t) {
        put(t, Content.LAMP.get());
        BusTests.generator(t);
        BusTests.connect(t, GENERATOR, "power", LIGHT, "power", WIRE);
        Terminal terminal = BusTests.terminal(t, TERMINAL, new CompoundTag());
        BusTests.connect(t, TERMINAL, "data", LIGHT, "data", 256);
        t.startSequence().thenWaitUntil(() -> shines(t, "white", 100)).thenExecute(() -> t.assertTrue(level(t) == 14, "Its level is " + level(t))).thenIdle(20)
                .thenExecute(() -> terminal.act(Terminal.Action.TYPE, "echo green > /dev/lamp0")).thenWaitUntil(() -> shines(t, "green", 100))
                .thenExecute(() -> terminal.act(Terminal.Action.TYPE, "echo amber 40% > /dev/lamp0")).thenWaitUntil(() -> shines(t, "amber", 40)).thenIdle(2)
                .thenExecute(() -> t.assertTrue(level(t) < 11 && level(t) > 3 && t.getLevel().getBrightness(LightLayer.BLOCK, t.absolutePos(LIGHT)) == level(t), "Its level is " + level(t)))
                .thenExecute(() -> terminal.act(Terminal.Action.TYPE, "echo 0 > /dev/lamp0")).thenWaitUntil(() -> t.assertTrue(!lit(t) && level(t) == 0, "It is still on"))
                .thenExecute(() -> terminal.act(Terminal.Action.TYPE, "echo 1 > /dev/lamp0")).thenWaitUntil(() -> shines(t, "amber", 40)).thenSucceed();
    }

    /** However fast a script is, a light changes only every few ticks, and ends with the last order. */
    @GameTest(template = "empty")
    public static void aLightDoesNotFlickerFasterThanItMay(GameTestHelper t) {
        put(t, Content.WORK_LANTERN.get());
        int[] changes = new int[1];
        Glow[] before = new Glow[1];
        String[] colors = {"red", "blue"};
        t.startSequence().thenIdle(3).thenExecute(() -> before[0] = light(t).glow()).thenExecuteFor(20, () -> {
            tell(t, colors[(int) (t.getTick() % 2)]);
            if (!light(t).glow().equals(before[0])) changes[0]++;
            before[0] = light(t).glow();
        }).thenExecute(() -> tell(t, "cyan")).thenIdle(6).thenExecute(() -> {
            t.assertTrue(changes[0] > 0 && changes[0] <= 6, "It changed " + changes[0] + " times");
            shines(t, "cyan", 100);
        }).thenSucceed();
    }

    /** It keeps its color when the world is saved, also through a turn of the whole block. */
    @GameTest(template = "empty")
    public static void aLightRemembersItsColor(GameTestHelper t) {
        put(t, Content.WORK_LANTERN.get());
        t.startSequence().thenIdle(2).thenExecute(() -> tell(t, "ff8000 25%")).thenIdle(6).thenExecute(() -> {
            CompoundTag saved = light(t).saveWithFullMetadata(t.getLevel().registryAccess());
            BlockState state = t.getBlockState(LIGHT);
            t.setBlock(LIGHT, Blocks.AIR);
            t.setBlock(LIGHT, state);
            t.assertTrue(light(t).glow().color() == Glow.COLORS.get("white"), "A new one is not white");
            light(t).loadWithComponents(saved, t.getLevel().registryAccess());
            t.assertTrue(light(t).glow().equals(new Glow(true, 0xFF8000, 25)), "It shines like " + light(t).glow());
        }).thenSucceed();
    }

    /** Dark while there is power, red without it, and quiet when a computer says so. */
    @GameTest(template = "empty")
    public static void anEmergencyLightShinesWithoutPower(GameTestHelper t) {
        BusTests.floor(t);
        t.setBlock(LIGHT.north(), Content.CONCRETE.get());
        t.setBlock(LIGHT.north().below(), Content.CONCRETE.get());
        t.setBlock(LIGHT, Content.EMERGENCY_LIGHT.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.SOUTH));
        BusTests.generator(t);
        BusTests.connect(t, GENERATOR, "power", LIGHT, "power", WIRE);
        t.startSequence().thenIdle(5).thenExecute(() -> t.assertTrue(!lit(t), "It shines although there is power")).thenExecute(() -> BusTests.machine(t, GENERATOR).use())
                .thenIdle(5).thenExecute(() -> shines(t, "red", 100)).thenExecute(() -> tell(t, "0")).thenIdle(6).thenExecute(() -> t.assertTrue(!lit(t), "It does not listen")).thenSucceed();
    }
}
