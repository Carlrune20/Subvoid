package subvoid.dev;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Peripherals;
import subvoid.mod.content.ScreenView;

/** A rack with more than one monitor. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class MonitorTests {
    private static final BlockPos GENERATOR = new BlockPos(2, 2, 2), RACK = new BlockPos(8, 2, 8), LEFT = RACK.west(), RIGHT = RACK.east(), TOP = RACK.above();

    private MonitorTests() {}

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aRackRunsASessionOnEachMonitor(GameTestHelper t) {
        BusTests.floor(t);
        t.setBlock(GENERATOR, Content.GENERATOR.get().defaultBlockState().setValue(MachineBlock.ACTIVE, true));
        // Its sockets are in front and behind, out of the way of the screens.
        t.setBlock(RACK, Content.RACK_CASE.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.EAST));
        CompoundTag settings = new CompoundTag();
        settings.putString("parts", "basic_board basic_supply basic_processor basic_memory basic_graphics");
        settings.putString("name", "rack");
        CompoundTag tag = new CompoundTag();
        tag.put("settings", settings);
        t.<MachineBlockEntity>getBlockEntity(RACK).loadWithComponents(tag, t.getLevel().registryAccess());
        for (BlockPos at : new BlockPos[] {LEFT, RIGHT, TOP}) t.setBlock(at, Content.SCREEN.get());
        t.setBlock(LEFT.west(), Content.KEYBOARD.get());
        t.setBlock(RIGHT.east(), Content.KEYBOARD.get());
        BusTests.connect(t, GENERATOR, "power", RACK, "power", 2_000_000);

        // One graphics card runs two sessions, so the third monitor shows the first of them.
        t.startSequence().thenWaitUntil(() -> {
            for (BlockPos at : new BlockPos[] {LEFT, RIGHT, TOP}) t.assertTrue("admin@rack:~$ ".equals(view(t, at).prompt()), "A monitor asks " + view(t, at).prompt());
        }).thenIdle(20).thenExecute(() -> {
            t.assertTrue(session(t, LEFT) == 1 && session(t, RIGHT) == 2 && session(t, TOP) == 1, "They show " + session(t, LEFT) + ", " + session(t, RIGHT) + " and " + session(t, TOP));
            t.<Peripherals.Keyboard>getBlockEntity(LEFT.west()).seat().type("cd /etc; echo first");
            t.<Peripherals.Keyboard>getBlockEntity(RIGHT.east()).seat().type("echo second");
        }).thenWaitUntil(() -> {
            t.assertTrue(shown(t, LEFT).endsWith("first") && shown(t, RIGHT).endsWith("second") && shown(t, TOP).endsWith("first"), "They show " + shown(t, LEFT) + ", " + shown(t, RIGHT) + " and " + shown(t, TOP));
            t.assertTrue("admin@rack:/etc$ ".equals(view(t, LEFT).prompt()) && "admin@rack:~$ ".equals(view(t, RIGHT).prompt()), "They share a folder");
        }).thenExecute(() -> t.<Peripherals.Panel>getBlockEntity(RIGHT).typist().type("tty1"))
                .thenWaitUntil(() -> t.assertTrue(view(t, RIGHT).equals(view(t, LEFT)), "They show " + shown(t, LEFT) + " and " + shown(t, RIGHT)))
                .thenExecute(() -> t.<Peripherals.Panel>getBlockEntity(LEFT).typist().type("tty 2"))
                .thenWaitUntil(() -> t.assertTrue(shown(t, LEFT).contains("second") && shown(t, RIGHT).contains("first"), "They show " + shown(t, LEFT) + " and " + shown(t, RIGHT)))
                // The rack remembers which monitor showed what.
                .thenIdle(15).thenExecute(() -> {
                    MachineBlockEntity rack = t.getBlockEntity(RACK);
                    rack.loadWithComponents(rack.saveWithFullMetadata(t.getLevel().registryAccess()), t.getLevel().registryAccess());
                }).thenIdle(40).thenExecute(() -> t.assertTrue(session(t, LEFT) == 2 && session(t, RIGHT) == 1 && session(t, TOP) == 1, "Later they show " + session(t, LEFT) + ", " + session(t, RIGHT) + " and " + session(t, TOP)))
                .thenSucceed();
    }

    private static int session(GameTestHelper t, BlockPos at) { return t.<Peripherals.Panel>getBlockEntity(at).typist().tty(); }

    private static ScreenView view(GameTestHelper t, BlockPos at) { return t.<Peripherals.Panel>getBlockEntity(at).view(); }

    private static String shown(GameTestHelper t, BlockPos at) { return String.join("|", view(t, at).lines()); }
}
