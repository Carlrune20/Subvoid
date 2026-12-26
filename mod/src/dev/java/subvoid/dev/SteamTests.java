package subvoid.dev;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;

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
}
