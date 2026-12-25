package subvoid.dev;

import java.util.ArrayList;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.api.Frame;
import subvoid.blueprint.Area;
import subvoid.api.Gear;
import subvoid.api.NineShafts;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.MeleeItem;
import subvoid.mod.content.Arms;
import subvoid.mod.content.Bearing;
import subvoid.mod.content.Chained;
import subvoid.mod.content.Chains;
import subvoid.mod.content.Content;
import subvoid.mod.content.Gearbox;
import subvoid.mod.content.GearedShaft;
import subvoid.mod.content.LooseGear;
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

    private static void tie(GameTestHelper t, BlockPos from, BlockPos to) { Chains.tie(chained(t, from), 0, chained(t, to), 0); }

    private static Chained chained(GameTestHelper t, BlockPos at) { return (Chained) BusTests.machine(t, at); }

    private static void cogwheel(GameTestHelper t, BlockPos at, Gear.Size size) { ((GearedShaft) BusTests.machine(t, at)).hold(LooseGear.of(Content.gear(new Gear(Gear.Grade.BASIC, size)))); }

    @GameTest(template = "empty", timeoutTicks = 500)
    public static void aValveWheelOpensADoorWithoutPower(GameTestHelper t) {
        BlockPos drive = new BlockPos(8, 4, 8), valve = drive.north();
        BusTests.floor(t);
        steel(t, new BlockPos(8, 2, 8), new BlockPos(9, 3, 8));
        t.setBlock(drive, facing(Content.DOOR_DRIVE.get(), Direction.SOUTH));
        t.setBlock(valve, facing(Content.VALVE_WHEEL.get(), Direction.NORTH));
        Hand hand = new Hand(t, valve);
        t.startSequence().thenIdle(15).thenExecute(() -> reads(t, drive, "closed, 0 rpm.*")).thenExecute(hand.turn(false)).thenIdle(35)
                // It stays at the nearest block when they let go, and goes on from there.
                .thenExecute(hand.letGo()).thenIdle(40).thenExecute(() -> reads(t, drive, "partly open, 0 rpm.*")).thenExecute(hand.turn(false))
                .thenWaitUntil(() -> reads(t, drive, "open, -40 rpm.*"))
                .thenExecute(() -> t.assertTrue(t.getBlockState(new BlockPos(6, 2, 8)).is(Content.STEEL_PLATE.get()) && t.getBlockState(new BlockPos(8, 2, 8)).isAir(), "The door is in the wrong place"))
                // The other way it closes, and does not go on past where it closed.
                .thenExecute(hand.turn(true)).thenWaitUntil(() -> reads(t, drive, "closed, 40 rpm.*")).thenIdle(30).thenExecute(() -> reads(t, drive, "closed, 40 rpm.*")).thenSucceed();
    }

    /** A car under a pulley that hears from one floor. The winch hangs lower down, on a chain. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void aWinchMovesAnElevatorFromFloorToFloor(GameTestHelper t) {
        BlockPos pulley = new BlockPos(8, 6, 8), motor = new BlockPos(8, 6, 11), winch = new BlockPos(8, 3, 11);
        BusTests.floor(t);
        steel(t, new BlockPos(7, 2, 7), new BlockPos(9, 2, 9));
        t.setBlock(pulley, facing(Content.ELEVATOR_PULLEY.get(), Direction.WEST));
        for (BlockPos at : List.of(pulley.south(), pulley.south(2), winch.north())) t.setBlock(at, shaft(Direction.Axis.Z));
        t.setBlock(motor, facing(Content.MOTOR.get(), Direction.NORTH));
        for (int y = 2; y < motor.getY(); y++) if (y != winch.getY()) t.setBlock(motor.atY(y), Content.CONCRETE.get());
        t.setBlock(motor.east(), facing(Content.GENERATOR.get(), Direction.SOUTH));
        BusTests.connect(t, motor.east(), "power", motor, "power", 2_000_000);
        t.setBlock(winch, facing(Content.HAND_WINCH.get(), Direction.SOUTH));
        for (BlockPos at : List.of(winch.north(), pulley.south(2))) cogwheel(t, at, Gear.Size.SMALL_COGWHEEL);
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
                .thenExecute(() -> reads(t, winch, "turned by hand, -180 rpm.*turning")).thenExecute(() -> reads(t, pulley, "at height .*-180 rpm.*"))
                .thenExecute(() -> BusTests.machine(t, pulley).receive("data", new Frame("panel", Frame.EVERYONE, Frame.CALL, String.valueOf(ground)))).thenWaitUntil(() -> reads(t, pulley, "at height " + ground + ",.*")).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void aValveWheelTurnsABearing(GameTestHelper t) {
        BlockPos bearing = new BlockPos(8, 4, 8), box = bearing.below(), valve = box.below();
        BusTests.floor(t);
        t.setBlock(bearing, Content.BEARING.get().defaultBlockState().setValue(MachineBlock.Mounted.FACE, AttachFace.FLOOR));
        t.setBlock(box, Content.GEAR_CASE.get().defaultBlockState().setValue(MachineBlock.Mounted.FACE, AttachFace.FLOOR));
        BusTests.machine(t, box).configure("gears", "5b:basic_small 2b:basic_large 2f:basic_small 5f:basic_large");
        t.setBlock(valve, Content.VALVE_WHEEL.get().defaultBlockState().setValue(MachineBlock.Mounted.FACE, AttachFace.CEILING));
        // Two cogwheels on a chain go around with the plate that they stand on.
        steel(t, bearing.above(), bearing.offset(2, 1, 0));
        BlockPos near = bearing.above(2), far = near.east(2);
        for (BlockPos at : List.of(near, far)) {
            t.setBlock(at, shaft(Direction.Axis.Y));
            cogwheel(t, at, Gear.Size.SMALL_COGWHEEL);
        }
        Welds.add(t.getLevel(), Area.between(Convert.key(t.absolutePos(bearing.above())), Convert.key(t.absolutePos(far))));
        tie(t, near, far);
        // The plate rests against one block at each end of its way.
        t.setBlock(bearing.offset(-1, 1, 2), Content.CONCRETE.get());
        t.setBlock(bearing.offset(2, 1, -1), Content.CONCRETE.get());
        Hand hand = new Hand(t, valve);
        t.startSequence().thenIdle(15).thenExecute(hand.turn(false)).thenIdle(8).thenExecute(hand.letGo()).thenIdle(20)
                .thenExecute(() -> reads(t, bearing, "at [2-6][0-9] degrees.* 0 rpm.*")).thenExecute(hand.turn(false)).thenWaitUntil(() -> reads(t, bearing, "at 90 degrees.*")).thenIdle(20)
                .thenExecute(() -> {
                    BlockPos moved = new BlockPos(0, 0, 2);
                    Chains.End end = chained(t, near).chains().end(0);
                    t.assertTrue(new Chains.End(moved, 0).equals(end), "The chain goes to " + end);
                    t.assertTrue(new Chains.End(moved.multiply(-1), 0).equals(chained(t, near.offset(moved)).chains().end(0)), "The far end lost its chain");
                }).thenExecute(hand.turn(true)).thenWaitUntil(() -> reads(t, bearing, "at 0 degrees.*")).thenSucceed();
    }

    /** One click is a quarter turn, of the shaft and of what the bearing carries. While the wheel turns, both stand at the same angle. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aValveWheelTurnsItsLoadInStep(GameTestHelper t) {
        BlockPos bearing = new BlockPos(8, 4, 8), shaft = bearing.below(), valve = shaft.below();
        BusTests.floor(t);
        t.setBlock(bearing, Content.BEARING.get().defaultBlockState().setValue(MachineBlock.Mounted.FACE, AttachFace.FLOOR));
        t.setBlock(shaft, shaft(Direction.Axis.Y));
        t.setBlock(valve, Content.VALVE_WHEEL.get().defaultBlockState().setValue(MachineBlock.Mounted.FACE, AttachFace.CEILING));
        steel(t, bearing.above(), bearing.offset(1, 1, 0));
        Hand hand = new Hand(t, valve);
        double[] start = new double[1];
        t.startSequence().thenIdle(15).thenExecute(() -> {
            start[0] = BusTests.machine(t, shaft).angle("a", 1);
            BusTests.machine(t, valve).use(hand.player);
        }).thenIdle(20).thenExecute(() -> {
            double turned = Math.abs(BusTests.machine(t, shaft).angle("a", 1) - start[0]);
            t.assertTrue(Math.abs(turned - 90) < 1e-6, "A click turned the shaft by " + turned);
            reads(t, bearing, "at -?90 degrees.*");
            t.assertBlockNotPresent(Content.STEEL_PLATE.get(), bearing.offset(1, 1, 0));
            start[0] = BusTests.machine(t, shaft).angle("a", 1);
        }).thenExecute(hand.turn(true)).thenIdle(12).thenExecuteFor(20, () -> {
            double load = ((Bearing) BusTests.machine(t, bearing)).load().angle(1), wheel = BusTests.machine(t, valve).angle("shaft", 1), middle = BusTests.machine(t, shaft).angle("a", 1);
            // The load is measured clockwise from above, which is the other way around from the axis.
            double apart = Math.IEEEremainder(load + middle, 90);
            t.assertTrue(Math.abs(apart) < 0.01 && Math.abs(Math.IEEEremainder(wheel - middle, 90)) < 0.01, "The load is " + apart + " degrees behind its shaft");
        }).thenSucceed();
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
        BlockPos motor = new BlockPos(3, 3, 3), from = motor.south(), to = from.offset(6, 2, 0), fan = to.south(), between = from.offset(3, 2, 0);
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
        cogwheel(t, from, Gear.Size.LARGE_COGWHEEL);
        for (BlockPos at : List.of(to.north(), to.above())) cogwheel(t, at, Gear.Size.SMALL_COGWHEEL);
        t.startSequence().thenIdle(2).thenExecute(() -> {
            t.setBlock(between, Content.CONCRETE.get());
            click(t, player, from, chains);
            click(t, player, to, chains);
            t.assertTrue(chains.getCount() == 4, "A chain went on a bare shaft");
            cogwheel(t, to, Gear.Size.SMALL_COGWHEEL);
            // One lies in another plane, one is not parallel, and something is in the way of the third.
            for (BlockPos at : List.of(to.north(), to.above(), to)) click(t, player, at, chains);
            t.assertTrue(chains.getCount() == 4, "A chain was used up");
            t.setBlock(between, Blocks.AIR);
            click(t, player, to, chains);
            t.assertTrue(chains.getCount() == 3, "The chain did not go on");
        }).thenIdle(3).thenExecute(() -> reads(t, fan, "360 rpm.*")).thenExecute(() -> {
            click(t, player, from, ItemStack.EMPTY);
            t.assertTrue(player.getInventory().contains(stack -> stack.is(Content.CHAIN) && stack.getCount() == 1 || stack.getCount() == 4), "The chain did not come back");
        }).thenIdle(3).thenExecute(() -> reads(t, fan, "0 rpm.*idle")).thenExecute(() -> {
            tie(t, to, from);
            t.setBlock(between, Content.CONCRETE.get());
        }).thenIdle(25).thenExecute(() -> {
            t.assertTrue(!chained(t, from).chains().on(0) && !chained(t, to).chains().on(0), "The chain goes through a block");
            t.assertItemEntityPresent(Content.CHAIN.get(), from, 8);
            t.setBlock(between, Blocks.AIR);
            tie(t, from, to);
            t.destroyBlock(to);
        }).thenIdle(3).thenExecute(() -> t.assertTrue(!chained(t, from).chains().on(0), "The chain hangs on a wheel that is gone")).thenSucceed();
    }

    /** From a cogwheel to the front of a gear case that faces any way, over a shaft that nothing else touches. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void chainsRunOnGearsInAGearbox(GameTestHelper t) {
        BlockPos motor = new BlockPos(3, 3, 3), from = motor.south(), box = from.east(5), fan = box.south();
        int left = NineShafts.named("1b"), inner = NineShafts.named("1f"), front = NineShafts.named("5f");
        BusTests.floor(t);
        BusTests.generator(t);
        t.setBlock(motor.below(), Content.CONCRETE.get());
        t.setBlock(motor, facing(Content.MOTOR.get(), Direction.SOUTH));
        BusTests.connect(t, new BlockPos(2, 2, 2), "power", motor, "power", 2_000_000);
        t.setBlock(from, shaft(Direction.Axis.Z));
        cogwheel(t, from, Gear.Size.LARGE_COGWHEEL);
        t.setBlock(box, facing(Content.GEAR_CASE.get(), Direction.SOUTH));
        t.setBlock(fan, facing(Content.FAN.get(), Direction.SOUTH));
        BusTests.machine(t, box).configure("gears", "1b:basic_large 1f:basic_small 5f:basic_large 3b:basic_medium");
        t.startSequence().thenIdle(3).thenExecute(() -> {
            Chained gears = chained(t, box);
            String fault = Chains.fault(t.getLevel(), chained(t, from), 0, gears, left);
            t.assertTrue(fault.equals("panel"), "The panel does not stop the chain, but " + fault);
            Player player = t.makeMockPlayer(GameType.SURVIVAL);
            ItemStack wrench = Arms.MELEE.stream().map(DeferredItem::toStack).filter(MeleeItem::wrench).findFirst().orElseThrow();
            Vec3 middle = t.absolutePos(box).getCenter();
            BusTests.click(t, player, box, middle.add(-0.5, 0, 0), Direction.WEST, wrench);
            t.assertTrue(Chains.fault(t.getLevel(), chained(t, from), 0, gears, left).isEmpty(), "No room for the chain");
            // With a panel on the front, nobody reaches the gears.
            Vec3 open = middle.add(0, 0, 0.5);
            t.assertTrue(((Gearbox) gears).look(open.add(0, 0, 1), open) != null, "The front is not open");
            BusTests.click(t, player, box, open, Direction.SOUTH, wrench);
            t.assertTrue(((Gearbox) gears).look(open.add(0, 0, 1), open) == null, "Someone reaches through the panel");
            t.assertTrue(Chains.fault(t.getLevel(), gears, left, gears, front).equals("not_parallel"), "Gears in different layers got a chain");
            Chains.tie(chained(t, from), 0, gears, left);
            Chains.tie(gears, inner, gears, front);
            // The panel cannot go back while the chain is there.
            BusTests.click(t, player, box, middle.add(-0.5, 0, 0), Direction.WEST, wrench);
            t.assertTrue(!((Gearbox) gears).panel(((Gearbox) gears).face(middle.add(-0.5, 0, 0))), "The panel cuts the chain");
        }).thenIdle(3)
                // 24 teeth to 16, and then 8 to 16.
                .thenExecute(() -> reads(t, fan, "135 rpm.*turning")).thenExecute(() -> {
                    Chained gears = chained(t, box);
                    t.assertTrue(gears.chains().first().size() + chained(t, from).chains().first().size() == 2, "Chains are drawn twice or not at all");
                    Vec3 hub = gears.hub(left);
                    t.assertTrue(Math.abs(hub.y - 0.5 - Gearbox.SPACING / 16) < 1e-6 && Math.abs(hub.x - 0.5 + Gearbox.SPACING / 16) < 1e-6 && hub.z < 0.5, "The gear is at " + hub);
                    t.assertTrue(Chains.fault(t.getLevel(), gears, NineShafts.named("3b"), gears, left).equals("taken"), "Two chains on one gear");
                    // An outer chain comes off with its block, and the inner one drops along with the gears.
                    t.destroyBlock(from);
                }).thenIdle(3).thenExecute(() -> {
                    t.assertTrue(!chained(t, box).chains().on(left) && chained(t, box).chains().on(inner), "The wrong chain is gone");
                    reads(t, fan, "0 rpm.*idle");
                    t.destroyBlock(box);
                }).thenIdle(3).thenExecute(() -> t.assertItemEntityPresent(Content.CHAIN.get(), box, 3)).thenSucceed();
    }

    /** A chain has to meet a gear where people see it, whichever way the gearbox faces. */
    @GameTest(template = "empty")
    public static void gearsAreWhereChainsMeetThem(GameTestHelper t) {
        List<BlockPos> places = new ArrayList<>();
        for (AttachFace face : AttachFace.values()) for (Direction facing : Direction.Plane.HORIZONTAL) {
            BlockPos at = new BlockPos(2 + 3 * facing.get2DDataValue(), 3, 3 + 3 * face.ordinal());
            places.add(at);
            t.setBlock(at, facing(Content.GEAR_CASE.get(), facing).setValue(MachineBlock.Mounted.FACE, face));
            BusTests.machine(t, at).configure("gears", "1b:basic_small 6f:basic_small");
        }
        t.startSequence().thenIdle(3).thenExecute(() -> {
            for (BlockPos at : places) for (String name : List.of("1b", "6f")) {
                Gearbox box = (Gearbox) BusTests.machine(t, at);
                int gear = NineShafts.named(name);
                Vec3 front = Vec3.atLowerCornerOf(box.front().getNormal()), hub = Vec3.atLowerCornerOf(box.getBlockPos()).add(box.hub(gear));
                double out = 0.5 - hub.subtract(box.getBlockPos().getCenter()).dot(front);
                Gearbox.Pick pick = box.look(hub.add(front.scale(2)), hub.add(front.scale(out)));
                t.assertTrue(pick != null && pick.gear() == gear, "Gear " + name + " is not at its place in " + box.getBlockState());
            }
        }).thenSucceed();
    }

    private static void click(GameTestHelper t, Player player, BlockPos at, ItemStack hand) { BusTests.click(t, player, at, t.absolutePos(at).getCenter(), Direction.UP, hand); }
}
