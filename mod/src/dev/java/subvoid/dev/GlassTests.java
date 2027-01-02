package subvoid.dev;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredBlock;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.Glass;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Peripherals;
import subvoid.mod.content.ScreenView;
import subvoid.mod.content.Terminal;

/** Bullets against lights and screens, and wrenches that repair them. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class GlassTests {
    private static final BlockPos GENERATOR = new BlockPos(2, 2, 2), GOAL = BodyTests.PLACE.offset(0, 1, 5);
    private static final long WIRE = 2_000_000;

    private GlassTests() {}

    private static Glass.State glass(GameTestHelper t, BlockPos at) { return t.getBlockState(at).getValue(Glass.STATE); }

    private static void is(GameTestHelper t, BlockPos at, Glass.State state) { t.assertTrue(glass(t, at) == state, t.getBlockState(at).getBlock() + " is " + glass(t, at) + ", not " + state); }

    private static boolean lit(GameTestHelper t, BlockPos at) { return t.getBlockState(at).getValue(MachineBlock.ACTIVE); }

    /** Puts something down with its front to the shooter. */
    private static void put(GameTestHelper t, BlockPos at, Block block) {
        BlockState state = block.defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.NORTH);
        t.setBlock(at.south(), Blocks.STONE);
        t.setBlock(at, state.hasProperty(BlockStateProperties.ATTACH_FACE) ? state.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL) : state);
    }

    private static void shoot(GameTestHelper t, ServerPlayer player, BlockPos at) { GunTests.shoot(player, t.absoluteVec(at.getCenter())); }

    private static void repair(GameTestHelper t, ServerPlayer player, BlockPos at) {
        ItemStack wrench = new ItemStack(GunTests.item("wrench"));
        BusTests.click(t, player, at, t.absoluteVec(at.getCenter()), Direction.NORTH, wrench);
    }

    @GameTest(template = "empty")
    public static void aShotPutsOutALampUntilAWrenchRepairsIt(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        put(t, GOAL, Content.CEILING_LIGHT.get());
        BusTests.generator(t);
        BusTests.connect(t, GENERATOR, "power", GOAL, "power", WIRE);
        MachineBlockEntity light = BusTests.machine(t, GOAL);
        t.startSequence().thenWaitUntil(() -> t.assertTrue(lit(t, GOAL), "It is dark")).thenExecute(() -> {
            GunTests.arm(player, "cs_p04", "ammo_9mm", 12);
            shoot(t, player, GOAL.above());
            is(t, GOAL, Glass.State.WHOLE);
            shoot(t, player, GOAL);
            is(t, GOAL, Glass.State.BROKEN);
        }).thenIdle(3).thenExecute(() -> {
            t.assertTrue(!lit(t, GOAL) && t.getBlockState(GOAL).getLightEmission(t.getLevel(), t.absolutePos(GOAL)) == 0, "It still shines");
            t.assertTrue(light.reading().equals("broken"), "It says " + light.reading());
            repair(t, player, GOAL);
            is(t, GOAL, Glass.State.WHOLE);
        }).thenWaitUntil(() -> t.assertTrue(lit(t, GOAL), "It stays dark")).thenExecute(() -> BodyTests.leave(player)).thenSucceed();
    }

    /** Bars take the first bullets. Until it breaks, the light flickers, and remembers the damage. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aCagedLightCracksAndFlickersFirst(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        put(t, GOAL, Content.CAGE_LIGHT.get());
        BusTests.generator(t);
        BusTests.connect(t, GENERATOR, "power", GOAL, "power", WIRE);
        MachineBlockEntity light = BusTests.machine(t, GOAL);
        t.startSequence().thenWaitUntil(() -> t.assertTrue(lit(t, GOAL), "It is dark")).thenExecute(() -> {
            GunTests.arm(player, "cs_p04", "ammo_9mm", 12);
            shoot(t, player, GOAL);
            shoot(t, player, GOAL);
            is(t, GOAL, Glass.State.CRACKED);
            t.assertTrue(light.reading().endsWith(", cracked"), "It says " + light.reading());
            light.loadWithComponents(light.saveWithFullMetadata(t.getLevel().registryAccess()), t.getLevel().registryAccess());
        }).thenWaitUntil(() -> t.assertTrue(!lit(t, GOAL), "It does not flicker")).thenWaitUntil(() -> t.assertTrue(lit(t, GOAL), "It stays dark")).thenExecute(() -> {
            shoot(t, player, GOAL);
            is(t, GOAL, Glass.State.BROKEN);
            BodyTests.leave(player);
        }).thenSucceed();
    }

    /** Every light can break. Those in walls and floors only do on the side where they are. */
    @GameTest(template = "empty")
    public static void everyLightBreaks(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        BusTests.floor(t);
        GunTests.arm(player, "ux_rg9", "lithium_cell", 100);
        for (DeferredBlock<MachineBlock> block : Content.everyLight().toList()) {
            t.setBlock(GOAL, Blocks.AIR);
            put(t, GOAL, block.get());
            boolean ceiling = block == Content.LIT_BLOCKS.get(7) || block == Content.LIT_BLOCKS.get(8);
            boolean front = block != Content.LIT_BLOCKS.get(5) && block != Content.LIT_BLOCKS.get(6) && !ceiling;
            shoot(t, player, GOAL);
            is(t, GOAL, front ? Glass.State.BROKEN : Glass.State.WHOLE);
            if (front) continue;
            Direction side = ceiling ? Direction.DOWN : Direction.UP;
            BusTests.machine(t, GOAL).shot(side.getOpposite(), 4, 100);
            is(t, GOAL, Glass.State.WHOLE);
            BusTests.machine(t, GOAL).shot(side, 1, 10);
            is(t, GOAL, Glass.State.BROKEN);
        }
        BodyTests.leave(player);
        t.succeed();
    }

    /** The computer in a terminal keeps running behind its broken screen. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aTerminalRunsOnBehindItsBrokenScreen(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        BusTests.generator(t);
        Terminal terminal = BusTests.terminal(t, GOAL, new CompoundTag());
        t.startSequence().thenWaitUntil(() -> t.assertTrue(terminal.current().prompt() != null, "It is not ready")).thenExecute(() -> {
            GunTests.arm(player, "cs_p04", "ammo_9mm", 12);
            shoot(t, player, GOAL);
            is(t, GOAL, Glass.State.BROKEN);
            t.assertTrue(!terminal.current().on(), "It still shows something");
            t.assertTrue(t.getBlockState(GOAL).getLightEmission(t.getLevel(), t.absolutePos(GOAL)) == 0, "It still shines");
            terminal.act(Terminal.Action.TYPE, "echo still here");
        }).thenIdle(10).thenExecute(() -> repair(t, player, GOAL)).thenWaitUntil(() -> t.assertTrue(terminal.current().lines().contains("still here"), "It shows " + terminal.current().lines()))
                .thenExecute(() -> BodyTests.leave(player)).thenSucceed();
    }

    /** Two screens are one display. It goes on as long as one of them is whole. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aDisplayLosesOneScreenAtATime(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        BlockPos rack = GOAL.offset(2, -1, 0), left = GOAL.east(2), right = GOAL.east();
        BusTests.generator(t);
        t.setBlock(rack, Content.RACK_CASE.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.NORTH));
        CompoundTag settings = new CompoundTag(), tag = new CompoundTag();
        settings.putString("parts", "basic_board basic_supply basic_processor basic_memory basic_graphics");
        tag.put("settings", settings);
        t.<MachineBlockEntity>getBlockEntity(rack).loadWithComponents(tag, t.getLevel().registryAccess());
        for (BlockPos at : new BlockPos[] {left, right}) put(t, at, Content.SCREEN.get());
        t.setBlock(rack.west(), Content.KEYBOARD.get());
        BusTests.connect(t, GENERATOR, "power", rack, "power", WIRE);
        Peripherals.Keyboard keyboard = t.getBlockEntity(rack.west());
        t.startSequence().thenWaitUntil(() -> t.assertTrue(view(t, left).prompt() != null && lit(t, left) && lit(t, right) && keyboard.view().on(), "The display is dark")).thenExecute(() -> {
            GunTests.arm(player, "cs_p04", "ammo_9mm", 12);
            shoot(t, player, left);
            is(t, left, Glass.State.BROKEN);
            is(t, right, Glass.State.WHOLE);
        }).thenIdle(30).thenExecute(() -> {
            t.assertTrue(!lit(t, left) && lit(t, right) && view(t, right).on() && keyboard.view().on(), "The other half went dark");
            shoot(t, player, right);
        }).thenIdle(60).thenExecute(() -> {
            t.assertTrue(!lit(t, right) && !view(t, right).on() && !keyboard.view().on(), "It still shows something");
            repair(t, player, right);
        }).thenWaitUntil(() -> t.assertTrue(lit(t, right) && !lit(t, left) && view(t, right).prompt() != null && keyboard.view().on(), "It stays dark")).thenExecute(() -> BodyTests.leave(player)).thenSucceed();
    }

    private static ScreenView view(GameTestHelper t, BlockPos at) { return t.<Peripherals.Panel>getBlockEntity(at).view(); }

    @GameTest(template = "empty")
    public static void onlyStrongBulletsBreakAnArmoredScreen(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        BusTests.floor(t);
        put(t, GOAL, Content.ARMORED_SCREEN.get());
        GunTests.arm(player, "kd_sr40", "ammo_7_62mm_ap", 5);
        for (int i = 0; i < 5; i++) shoot(t, player, GOAL);
        GunTests.arm(player, "br_sg12", "ammo_slug", 6);
        for (int i = 0; i < 6; i++) shoot(t, player, GOAL);
        is(t, GOAL, Glass.State.WHOLE);
        GunTests.arm(player, "kd_br7", "ammo_7_62mm_ap", 20);
        for (int i = 0; i < 4; i++) shoot(t, player, GOAL);
        is(t, GOAL, Glass.State.CRACKED);
        shoot(t, player, GOAL);
        is(t, GOAL, Glass.State.BROKEN);
        BodyTests.leave(player);
        t.succeed();
    }

    /** A bullet that comes through a wall can still break what is behind it, and one that stays in the wall cannot. */
    @GameTest(template = "empty")
    public static void wallsProtectLights(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        BusTests.floor(t);
        put(t, GOAL, Content.LAMP.get());
        t.setBlock(GOAL.north(), Content.CONCRETE.get());
        GunTests.arm(player, "kd_ar14", "ammo_5_56mm", 30);
        shoot(t, player, GOAL);
        is(t, GOAL, Glass.State.WHOLE);
        GunTests.arm(player, "ux_rg9", "lithium_cell", 100);
        shoot(t, player, GOAL);
        is(t, GOAL, Glass.State.BROKEN);
        BodyTests.leave(player);
        t.succeed();
    }
}
