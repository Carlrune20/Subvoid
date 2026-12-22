package subvoid.dev;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.api.PortKey;
import subvoid.api.Wire;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.wiring.WireStorage;
import subvoid.mod.wiring.Wiring;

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
    public static void breakingTheFloorCutsTheWire(GameTestHelper t) {
        lampAndGenerator(t);
        t.startSequence().thenIdle(3).thenExecute(() -> active(t, LAMP, true)).thenExecute(() -> {
            for (int x = 0; x < 16; x++) for (int z = 4; z < 8; z++) t.setBlock(x, 1, z, Blocks.AIR);
        }).thenIdle(3).thenExecute(() -> {
            active(t, LAMP, false);
            t.assertTrue(wires(t).size() == 1 && wires(t).getFirst().b().port().isEmpty(), "The end at the generator should be left: " + wires(t));
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void blockPlacedOnAWireCutsIt(GameTestHelper t) {
        lampAndGenerator(t);
        t.startSequence().thenIdle(3).thenExecute(() -> {
            var cells = wires(t).getFirst().cells();
            t.getLevel().setBlockAndUpdate(Convert.pos(cells.get(cells.size() / 2).block()), Content.CONCRETE.get().defaultBlockState());
        }).thenIdle(3).thenExecute(() -> active(t, LAMP, false)).thenSucceed();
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

    @GameTest(template = "empty")
    public static void batteryKeepsLampLit(GameTestHelper t) {
        BlockPos battery = new BlockPos(6, 2, 2);
        lampAndGenerator(t);
        t.setBlock(battery, Content.BATTERY.get().defaultBlockState());
        connect(t, SOURCE, "power", battery, "power", 2_000_000);
        t.startSequence().thenIdle(20).thenExecute(() -> machine(t, SOURCE).use())
                .thenIdle(20).thenExecute(() -> active(t, LAMP, true)).thenSucceed();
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

    @GameTest(template = "empty")
    public static void thinWireDimsTheMotor(GameTestHelper t) {
        BlockPos motor = new BlockPos(12, 2, 9);
        floor(t);
        generator(t);
        t.setBlock(motor, Content.MOTOR.get().defaultBlockState());
        connect(t, SOURCE, "power", motor, "power", 100_000);
        t.startSequence().thenIdle(3).thenExecute(() ->
                t.assertTrue(machine(t, motor).reading().startsWith("100 W of 400 W"), machine(t, motor).reading())).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void wiresSurviveSaving(GameTestHelper t) {
        lampAndGenerator(t);
        List<Wire> wires = wires(t);
        var saved = WireStorage.CODEC.encodeStart(NbtOps.INSTANCE, wires).getOrThrow();
        t.assertTrue(WireStorage.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow().equals(wires), "Wires changed when saved");
        t.succeed();
    }

    private static void lampAndGenerator(GameTestHelper t) {
        floor(t);
        generator(t);
        onWall(t, LAMP, Content.LAMP.get());
        connect(t, SOURCE, "power", LAMP, "power", 2_000_000);
    }

    /** Hangs a block one above the floor on a small wall, because its ports are underneath. */
    private static void onWall(GameTestHelper t, BlockPos at, Block block) {
        t.setBlock(at.south(), Content.CONCRETE.get());
        t.setBlock(at.south().below(), Content.CONCRETE.get());
        t.setBlock(at, block);
    }

    private static void floor(GameTestHelper t) {
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) t.setBlock(x, 1, z, Content.CONCRETE.get());
    }

    private static void generator(GameTestHelper t) {
        t.setBlock(SOURCE, Content.GENERATOR.get().defaultBlockState());
        machine(t, SOURCE).use();
    }

    private static void connect(GameTestHelper t, BlockPos a, String portA, BlockPos b, String portB, long capacity) {
        Wiring.Outcome outcome = Wiring.connect(t.getLevel(), new PortKey(Convert.key(t.absolutePos(a)), portA),
                new PortKey(Convert.key(t.absolutePos(b)), portB), List.of(), capacity);
        t.assertTrue(outcome == Wiring.Outcome.CONNECTED, "Wire: " + outcome);
    }

    private static List<Wire> wires(GameTestHelper t) { return t.getLevel().getChunkAt(t.absolutePos(SOURCE)).getData(WireStorage.WIRES).stream()
            .filter(w -> w.a().block().equals(Convert.key(t.absolutePos(SOURCE)))).toList(); }

    private static MachineBlockEntity machine(GameTestHelper t, BlockPos at) { return t.getBlockEntity(at); }

    private static void active(GameTestHelper t, BlockPos at, boolean active) {
        Block block = t.getBlockState(at).getBlock();
        t.assertBlockState(at, s -> s.getValue(MachineBlock.Facing.ACTIVE) == active, () -> block.getDescriptionId() + " should be " + (active ? "on" : "off"));
    }
}
