package subvoid.dev;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.api.Frame;
import subvoid.blueprint.Area;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.GearedShaft;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.wiring.Welds;

/** Valve wheels, winches and chains. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class HandTests {
    private HandTests() {}

    /** Someone who holds the button on a crank, or does not. */
    private static final class Hand {
        private final Player player;
        private boolean holds;

        Hand(GameTestHelper t, BlockPos crank) {
            player = t.makeMockPlayer(GameType.SURVIVAL);
            t.onEachTick(() -> { if (holds && t.getTick() % 4 == 0) BusTests.machine(t, crank).use(player); });
        }

        Runnable turn(boolean clockwise) {
            return () -> {
                holds = true;
                player.setShiftKeyDown(!clockwise);
            };
        }

        Runnable letGo() { return () -> holds = false; }
    }

    private static BlockState facing(Block block, Direction facing) { return block.defaultBlockState().setValue(MachineBlock.Facing.FACING, facing); }

    private static BlockState shaft(Direction.Axis axis) { return Content.SHAFT.get().defaultBlockState().setValue(MachineBlock.Shaft.AXIS, axis); }

    private static void steel(GameTestHelper t, BlockPos a, BlockPos b) {
        BlockPos.betweenClosed(a, b).forEach(at -> t.setBlock(at.immutable(), Content.STEEL_PLATE.get()));
        Welds.add(t.getLevel(), Area.between(Convert.key(t.absolutePos(a)), Convert.key(t.absolutePos(b))));
    }

    private static void reads(GameTestHelper t, BlockPos at, String pattern) {
        String reading = BusTests.machine(t, at).reading();
        t.assertTrue(reading.matches(pattern), "Wanted " + pattern + ", but it is " + reading);
    }

    private static void tie(GameTestHelper t, BlockPos from, BlockPos to) { GearedShaft.tie(t.getLevel(), t.absolutePos(from), t.absolutePos(to)); }

    @GameTest(template = "empty", timeoutTicks = 500)
    public static void aValveWheelOpensADoorWithoutPower(GameTestHelper t) {
        BlockPos drive = new BlockPos(8, 4, 8), valve = drive.north();
        BusTests.floor(t);
        steel(t, new BlockPos(8, 2, 8), new BlockPos(9, 3, 8));
        t.setBlock(drive, facing(Content.DOOR_DRIVE.get(), Direction.SOUTH));
        t.setBlock(valve, facing(Content.VALVE_WHEEL.get(), Direction.NORTH));
        Hand hand = new Hand(t, valve);
        t.startSequence().thenIdle(15).thenExecute(() -> reads(t, drive, "closed, no power")).thenExecute(hand.turn(true)).thenIdle(35)
                // It stays where it is when they let go.
                .thenExecute(hand.letGo()).thenIdle(40).thenExecute(() -> reads(t, drive, "moving, no power")).thenExecute(hand.turn(true))
                .thenWaitUntil(() -> reads(t, drive, "open, no power.*"))
                .thenExecute(() -> t.assertTrue(t.getBlockState(new BlockPos(6, 2, 8)).is(Content.STEEL_PLATE.get()) && t.getBlockState(new BlockPos(8, 2, 8)).isAir(), "The door is in the wrong place"))
                .thenExecute(hand.turn(false)).thenWaitUntil(() -> reads(t, drive, "closed, no power.*")).thenSucceed();
    }

    /** A car under a pulley that hears from one floor. The winch hangs lower down, on a chain. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void aWinchMovesAnElevatorFromFloorToFloor(GameTestHelper t) {
        BlockPos pulley = new BlockPos(8, 6, 8), motor = new BlockPos(8, 6, 11), winch = new BlockPos(8, 3, 11);
        BusTests.floor(t);
        steel(t, new BlockPos(7, 2, 7), new BlockPos(9, 2, 9));
        t.setBlock(pulley, facing(Content.ROPE_PULLEY.get(), Direction.NORTH));
        for (BlockPos at : List.of(pulley.south(), pulley.south(2), winch.north())) t.setBlock(at, shaft(Direction.Axis.Z));
        t.setBlock(motor, facing(Content.MOTOR.get(), Direction.NORTH));
        for (int y = 2; y < motor.getY(); y++) if (y != winch.getY()) t.setBlock(motor.atY(y), Content.CONCRETE.get());
        t.setBlock(motor.east(), facing(Content.GENERATOR.get(), Direction.SOUTH));
        BusTests.connect(t, motor.east(), "power", motor, "power", 2_000_000);
        t.setBlock(winch, facing(Content.HAND_WINCH.get(), Direction.SOUTH));
        tie(t, winch.north(), pulley.south(2));
        int ground = t.absolutePos(new BlockPos(0, 2, 0)).getY(), floor = ground + 2;
        t.onEachTick(() -> { if (t.getTick() % 20 == 0) BusTests.machine(t, pulley).receive("data", new Frame("panel", Frame.EVERYONE, Frame.STOP, String.valueOf(floor))); });
        Hand hand = new Hand(t, winch);
        t.startSequence().thenIdle(25).thenExecute(hand.turn(true)).thenWaitUntil(() -> reads(t, pulley, "at height " + floor + ",.*")).thenExecute(hand.letGo()).thenIdle(20)
                .thenExecute(() -> reads(t, pulley, "at height " + floor + ",.*idle"))
                // Beyond the last floor it goes as far as there is room, and no further.
                .thenExecute(hand.turn(true)).thenWaitUntil(() -> reads(t, pulley, "at height " + (ground + 3) + ",.*")).thenIdle(30).thenExecute(() -> reads(t, pulley, "at height " + (ground + 3) + ",.*"))
                .thenExecute(hand.turn(false)).thenIdle(60).thenExecute(() -> reads(t, pulley, "moving,.*")).thenExecute(hand.letGo())
                // The motor comes back while someone still turns the winch the other way. It takes over.
                .thenExecute(() -> BusTests.machine(t, motor.east()).use()).thenExecute(hand.turn(false)).thenIdle(20)
                .thenExecute(() -> reads(t, winch, "turned by hand, 180 rpm.*turning")).thenExecute(() -> reads(t, pulley, "at height .*180 rpm.*"))
                .thenExecute(() -> BusTests.machine(t, pulley).receive("data", new Frame("panel", Frame.EVERYONE, Frame.CALL, String.valueOf(ground)))).thenWaitUntil(() -> reads(t, pulley, "at height " + ground + ",.*")).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void aValveWheelTurnsABearing(GameTestHelper t) {
        BlockPos bearing = new BlockPos(8, 3, 8), valve = bearing.below();
        BusTests.floor(t);
        t.setBlock(bearing, Content.BEARING.get().defaultBlockState().setValue(MachineBlock.Mounted.FACE, AttachFace.FLOOR));
        t.setBlock(valve, Content.VALVE_WHEEL.get().defaultBlockState().setValue(MachineBlock.Mounted.FACE, AttachFace.CEILING));
        // Two shafts on a chain go around with the plate that they stand on.
        steel(t, bearing.above(), bearing.offset(2, 1, 0));
        BlockPos near = bearing.above(2), far = near.east(2);
        for (BlockPos at : List.of(near, far)) t.setBlock(at, shaft(Direction.Axis.Y));
        Welds.add(t.getLevel(), Area.between(Convert.key(t.absolutePos(bearing.above())), Convert.key(t.absolutePos(far))));
        tie(t, near, far);
        Hand hand = new Hand(t, valve);
        t.startSequence().thenIdle(15).thenExecute(hand.turn(true)).thenIdle(100).thenExecute(hand.letGo()).thenIdle(20)
                .thenExecute(() -> reads(t, bearing, "at [2-6][0-9] degrees.*")).thenExecute(hand.turn(true)).thenWaitUntil(() -> reads(t, bearing, "at 90 degrees.*")).thenIdle(20)
                .thenExecute(() -> {
                    BlockPos moved = new BlockPos(0, 0, 2);
                    t.assertTrue(moved.equals(((GearedShaft) BusTests.machine(t, near)).chain()), "The chain goes to " + ((GearedShaft) BusTests.machine(t, near)).chain());
                    t.assertTrue(moved.multiply(-1).equals(((GearedShaft) BusTests.machine(t, near.offset(moved))).chain()), "The far end lost its chain");
                }).thenExecute(hand.turn(false)).thenWaitUntil(() -> reads(t, bearing, "at 0 degrees.*")).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aWinchTakesTwoPeopleForAHeavyLoad(GameTestHelper t) {
        BlockPos winch = new BlockPos(8, 3, 8);
        BusTests.floor(t);
        t.setBlock(winch, facing(Content.HAND_WINCH.get(), Direction.SOUTH));
        t.setBlock(winch.north(), Content.CORNER_GEARBOX.get().defaultBlockState().setValue(MachineBlock.Mounted.FACE, AttachFace.FLOOR));
        BusTests.machine(t, winch.north()).configure("gears", "up:basic_large right:basic_large down:basic_large left:basic_large");
        BlockPos east = winch.north().east(), west = winch.north().west();
        // A fan on each side, and one that turns four times as fast.
        t.setBlock(east, facing(Content.FAN.get(), Direction.EAST));
        t.setBlock(west, facing(Content.GEARBOX.get(), Direction.WEST));
        t.setBlock(west.west(), facing(Content.GEARBOX.get(), Direction.WEST));
        t.setBlock(west.west(2), facing(Content.FAN.get(), Direction.WEST));
        Hand one = new Hand(t, winch), two = new Hand(t, winch);
        t.startSequence().thenIdle(3).thenExecute(one.turn(true)).thenIdle(10).thenExecute(() -> reads(t, winch, "turned by hand, 0 rpm.*stalled")).thenExecute(two.turn(true)).thenIdle(10)
                .thenExecute(() -> reads(t, winch, "turned by 2 people, -?20 rpm.*turning")).thenExecute(one.letGo()).thenExecute(two.letGo()).thenIdle(12).thenExecute(() -> reads(t, winch, "let go, 0 rpm.*")).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void chainsGoOnByHand(GameTestHelper t) {
        BlockPos motor = new BlockPos(3, 3, 3), from = motor.south(), to = from.offset(6, 2, 0), fan = to.south(), between = from.offset(3, 1, 0);
        BusTests.floor(t);
        BusTests.generator(t);
        t.setBlock(motor.below(), Content.CONCRETE.get());
        t.setBlock(motor, facing(Content.MOTOR.get(), Direction.SOUTH));
        BusTests.connect(t, new BlockPos(2, 2, 2), "power", motor, "power", 2_000_000);
        for (BlockPos at : List.of(from, to)) t.setBlock(at, shaft(Direction.Axis.Z));
        t.setBlock(to.north(), shaft(Direction.Axis.Z));
        t.setBlock(to.above(), shaft(Direction.Axis.Y));
        t.setBlock(fan, facing(Content.FAN.get(), Direction.SOUTH));
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        ItemStack chains = Content.CHAIN.toStack(4);
        t.startSequence().thenIdle(2).thenExecute(() -> {
            t.setBlock(between, Content.CONCRETE.get());
            click(t, player, from, chains);
            // One lies in another plane, one is not parallel, and something is in the way of the third.
            for (BlockPos at : List.of(to.north(), to.above(), to)) click(t, player, at, chains);
            t.assertTrue(chains.getCount() == 4, "A chain was used up");
            t.setBlock(between, Blocks.AIR);
            click(t, player, to, chains);
            t.assertTrue(chains.getCount() == 3, "The chain did not go on");
        }).thenIdle(3).thenExecute(() -> reads(t, fan, "180 rpm.*turning")).thenExecute(() -> {
            click(t, player, from, ItemStack.EMPTY);
            t.assertTrue(player.getInventory().contains(stack -> stack.is(Content.CHAIN) && stack.getCount() == 1 || stack.getCount() == 4), "The chain did not come back");
        }).thenIdle(3).thenExecute(() -> reads(t, fan, "0 rpm.*idle")).thenExecute(() -> {
            tie(t, to, from);
            t.setBlock(between, Content.CONCRETE.get());
        }).thenIdle(25).thenExecute(() -> {
            t.assertTrue(((GearedShaft) BusTests.machine(t, from)).chain() == null && ((GearedShaft) BusTests.machine(t, to)).chain() == null, "The chain goes through a block");
            t.assertItemEntityPresent(Content.CHAIN.get(), from, 8);
            t.setBlock(between, Blocks.AIR);
            tie(t, from, to);
            t.destroyBlock(to);
        }).thenIdle(3).thenExecute(() -> t.assertTrue(((GearedShaft) BusTests.machine(t, from)).chain() == null, "The chain hangs on a shaft that is gone")).thenSucceed();
    }

    private static void click(GameTestHelper t, Player player, BlockPos at, ItemStack hand) { BusTests.click(t, player, at, t.absolutePos(at).getCenter(), Direction.UP, hand); }
}
