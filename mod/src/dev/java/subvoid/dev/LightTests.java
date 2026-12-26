package subvoid.dev;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import subvoid.api.BlockKey;
import subvoid.api.Frame;
import subvoid.api.Port;
import subvoid.api.Wire;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.MeleeItem;
import subvoid.mod.content.Arms;
import subvoid.mod.content.Content;
import subvoid.mod.content.Lights;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Terminal;
import subvoid.mod.wiring.Wiring;
import subvoid.sim.light.Glow;
import subvoid.sim.hardware.Chip;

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
                .thenExecute(() -> terminal.act(Terminal.Action.TYPE, "echo amber 40% > /dev/lamp0")).thenWaitUntil(() -> shines(t, "amber", 40))
                .thenWaitUntil(() -> t.assertTrue(level(t) < 11 && level(t) > 3 && t.getLevel().getBrightness(LightLayer.BLOCK, t.absolutePos(LIGHT)) == level(t), "Its level is " + level(t)))
                .thenExecute(() -> terminal.act(Terminal.Action.TYPE, "echo 0 > /dev/lamp0")).thenWaitUntil(() -> t.assertTrue(!lit(t) && level(t) == 0, "It is still on"))
                .thenExecute(() -> terminal.act(Terminal.Action.TYPE, "echo 1 > /dev/lamp0")).thenWaitUntil(() -> shines(t, "amber", 40)).thenSucceed();
    }

    /** Walls and floors with lights in them shine and change like any other light. */
    @GameTest(template = "empty")
    public static void blocksWithLightsInThemShine(GameTestHelper t) {
        put(t, Content.LAMP.get());
        BusTests.generator(t);
        var sequence = t.startSequence();
        for (DeferredBlock<MachineBlock> block : Content.LIT_BLOCKS) {
            sequence.thenExecute(() -> {
                t.setBlock(LIGHT, Blocks.AIR);
                t.setBlock(LIGHT, block.get());
                BusTests.connect(t, GENERATOR, "power", LIGHT, "power", WIRE);
            }).thenWaitUntil(() -> shines(t, "white", 100)).thenExecute(() -> {
                t.assertTrue(level(t) >= 5, block.getId() + " has the level " + level(t));
                tell(t, "red 50%");
            }).thenWaitUntil(() -> shines(t, "red", 50));
        }
        sequence.thenSucceed();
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

    private static ItemStack wrench() { return Arms.MELEE.stream().map(DeferredItem::toStack).filter(MeleeItem::wrench).findFirst().orElseThrow(); }

    /** The side of the ports in the world. If there are two they have to be next to each other. */
    private static Direction side(MachineBlockEntity machine, List<Port> ports) {
        BlockKey at = Convert.key(machine.getBlockPos());
        Port power = ports.getFirst(), data = ports.getLast();
        if (!data.name().equals("data") || ports.size() > 2 || ports.size() == 2 && (!power.name().equals("power") || power.side() != data.side() || power.cell(at).distance(data.cell(at)) != 1))
            throw new GameTestAssertException("The ports of " + machine.getBlockState() + " are " + ports);
        return Convert.direction(power.side());
    }

    private static void ends(GameTestHelper t, BlockPos at, Direction side) {
        MachineBlockEntity machine = BusTests.machine(t, at);
        Direction found = side(machine, machine.ports());
        t.assertTrue(found == side, "The wires of " + machine.getBlockState() + " end " + found + ", not " + side);
    }

    /** Someone stands there and puts a light on this side of a block. */
    private static void place(GameTestHelper t, Player player, Vec3 eye, BlockPos on, Direction face, Block light) {
        Vec3 point = t.absolutePos(on).getCenter().add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5)), from = t.absoluteVec(eye);
        player.setPos(from.x, from.y - player.getEyeHeight(), from.z);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, point);
        ItemStack stack = new ItemStack(light);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        InteractionResult result = stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(point, face, t.absolutePos(on), false)));
        t.assertTrue(result.consumesAction() && t.getBlockState(on.relative(face)).is(light), "It cannot be put there: " + result);
    }

    /** Both wires end next to each other, on the side that people see when they put a light down. */
    @GameTest(template = "empty")
    public static void theWiresOfANewLightEndWherePeopleLook(GameTestHelper t) {
        BusTests.floor(t);
        BusTests.generator(t);
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        for (int y = 2; y < 6; y++) for (int x = 4; x < 16; x++) t.setBlock(x, y, 0, Content.CONCRETE.get());
        // On the floor, from the south, and from right above
        place(t, player, new Vec3(5.5, 3.6, 9), new BlockPos(5, 1, 5), Direction.UP, Content.LAMP.get());
        ends(t, new BlockPos(5, 2, 5), Direction.SOUTH);
        place(t, player, new Vec3(9.5, 4.5, 5.6), new BlockPos(9, 1, 5), Direction.UP, Content.LAMP.get());
        ends(t, new BlockPos(9, 2, 5), Direction.UP);
        // On the floor, a flat light has its ports at the edge toward them however steeply they look
        place(t, player, new Vec3(12, 4.5, 5.5), new BlockPos(12, 1, 5), Direction.UP, Content.GROUND_MARKER.get());
        ends(t, new BlockPos(12, 2, 5), Direction.WEST);
        // On a wall, straight ahead, from below, and from below with something in the way
        place(t, player, new Vec3(5.5, 3.6, 4), new BlockPos(5, 3, 0), Direction.SOUTH, Content.CAGE_LIGHT.get());
        ends(t, new BlockPos(5, 3, 1), Direction.SOUTH);
        place(t, player, new Vec3(8.3, 3, 4), new BlockPos(8, 4, 0), Direction.SOUTH, Content.STANDARD_ROD.get());
        ends(t, new BlockPos(8, 4, 1), Direction.DOWN);
        t.setBlock(11, 3, 1, Content.CONCRETE.get());
        place(t, player, new Vec3(12, 3, 4), new BlockPos(11, 4, 0), Direction.SOUTH, Content.STANDARD_ROD.get());
        ends(t, new BlockPos(11, 4, 1), Direction.EAST);
        BusTests.connect(t, GENERATOR, "power", new BlockPos(5, 2, 5), "power", WIRE);
        BusTests.connect(t, new BlockPos(5, 2, 5), "power", new BlockPos(8, 4, 1), "power", WIRE);
        t.startSequence().thenIdle(3).thenExecute(() -> {
            BusTests.active(t, new BlockPos(5, 2, 5), true);
            BusTests.active(t, new BlockPos(8, 4, 1), true);
        }).thenSucceed();
    }

    /** Lights that no one put down by hand stay as they were, until a wrench moves their ports and the wires with them. */
    @GameTest(template = "empty")
    public static void aWrenchMovesThePortsOfALight(GameTestHelper t) {
        put(t, Content.LAMP.get());
        BusTests.generator(t);
        BusTests.connect(t, GENERATOR, "power", LIGHT, "power", WIRE);
        BusTests.terminal(t, TERMINAL, new CompoundTag());
        BusTests.connect(t, TERMINAL, "data", LIGHT, "data", 256);
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        Vec3 east = t.absolutePos(LIGHT).getCenter().add(0.5, 0, 0);
        t.startSequence().thenIdle(3).thenExecute(() -> {
            t.assertTrue(light(t).ports().equals(Content.LAMP.get().ports(t.getBlockState(LIGHT))), "The ports have moved by themselves: " + light(t).ports());
            BusTests.click(t, player, LIGHT, east, Direction.EAST, wrench());
            ends(t, LIGHT, Direction.EAST);
            wired(t, 2);
            BusTests.click(t, player, LIGHT, east, Direction.EAST, wrench());
            ends(t, LIGHT, Direction.WEST);
            wired(t, 2);
        }).thenIdle(5).thenExecute(() -> {
            t.assertTrue(lit(t), "The power is gone");
            // It has its back to a wall, so there is no way for the wires.
            BusTests.click(t, player, LIGHT, t.absolutePos(LIGHT).getCenter().add(0, 0, 0.5), Direction.SOUTH, wrench());
            ends(t, LIGHT, Direction.WEST);
            wired(t, 2);
            CompoundTag saved = light(t).saveWithFullMetadata(t.getLevel().registryAccess()), shown = light(t).getUpdateTag(t.getLevel().registryAccess());
            for (CompoundTag tag : List.of(saved, shown)) {
                Lights.Light copy = (Lights.Light) Content.LAMP.get().newBlockEntity(light(t).getBlockPos(), t.getBlockState(LIGHT));
                if (tag == saved) copy.loadWithComponents(tag, t.getLevel().registryAccess());
                else copy.handleUpdateTag(tag, t.getLevel().registryAccess());
                t.assertTrue(copy.ports().equals(light(t).ports()), "It forgets where its wires end: " + copy.ports());
            }
        }).thenIdle(5).thenExecute(() -> t.assertTrue(lit(t), "The power is gone")).thenSucceed();
    }

    /** Every wire on the light reaches its port, and none of them runs over the other port. */
    private static void wired(GameTestHelper t, int count) {
        BlockKey at = Convert.key(t.absolutePos(LIGHT));
        List<Wire> wires = Wiring.take(t.getLevel(), List.of(t.absolutePos(LIGHT)));
        wires.forEach(wire -> Wiring.add(t.getLevel(), wire));
        t.assertTrue(wires.size() == count, "There are " + wires.size() + " wires");
        for (Wire wire : wires) for (Port port : light(t).ports()) {
            boolean mine = wire.a().block().equals(at) && wire.a().port().equals(port.name()) || wire.b().block().equals(at) && wire.b().port().equals(port.name());
            boolean end = wire.cells().getFirst().equals(port.cell(at)) || wire.cells().getLast().equals(port.cell(at));
            t.assertTrue(mine ? end : !wire.cells().contains(port.cell(at)), "The wire " + wire + " does not fit the ports " + light(t).ports());
        }
    }

    /** A switch on the floor works a lamp, and a breaker keeps its power ports when its data port moves. */
    @GameTest(template = "empty")
    public static void aSwitchOnTheFloorCanBeWired(GameTestHelper t) {
        put(t, Content.LAMP.get());
        BusTests.generator(t);
        BusTests.connect(t, GENERATOR, "power", LIGHT, "power", WIRE);
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        BlockPos button = new BlockPos(6, 2, 7), breaker = new BlockPos(10, 2, 7);
        place(t, player, new Vec3(6.5, 3.6, 11), button.below(), Direction.UP, Content.SWITCH.get());
        ends(t, button, Direction.SOUTH);
        BusTests.connect(t, button, "data", LIGHT, "data", 256);
        place(t, player, new Vec3(10.5, 3.6, 11), breaker.below(), Direction.UP, Content.BREAKER.get());
        t.startSequence().thenIdle(5).thenExecute(() -> {
            t.assertTrue(!lit(t), "The switch does nothing");
            BusTests.machine(t, button).use();
            List<Port> before = BusTests.machine(t, breaker).ports();
            BusTests.click(t, player, breaker, t.absolutePos(breaker).getCenter().add(0.5, 0, 0), Direction.EAST, wrench());
            List<Port> after = BusTests.machine(t, breaker).ports();
            t.assertTrue(after.subList(0, 2).equals(before.subList(0, 2)) && Convert.direction(before.getLast().side()) == Direction.SOUTH && Convert.direction(after.getLast().side()) == Direction.EAST, "The ports went from " + before + " to " + after);
        }).thenIdle(8).thenExecute(() -> {
            t.assertTrue(lit(t), "The lamp is off");
            BusTests.click(t, player, button, t.absolutePos(button).getCenter().add(-0.5, 0, 0), Direction.WEST, wrench());
            ends(t, button, Direction.WEST);
            BusTests.machine(t, button).use();
        }).thenIdle(8).thenExecute(() -> t.assertTrue(!lit(t), "The wire did not follow the switch")).thenSucceed();
    }

    /** In every way that a machine with movable ports can stand, each side that a wrench offers has room for its wires. */
    @GameTest(template = "empty")
    public static void everySideThatAWrenchOffersHasRoomForWires(GameTestHelper t) {
        BlockPos at = new BlockPos(8, 5, 8);
        Set<Block> movable = new HashSet<>();
        for (Block block : BuiltInRegistries.BLOCK) for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            if (!(block instanceof MachineBlock) || !state.hasProperty(MachineBlock.ACTIVE) || state.getValue(MachineBlock.ACTIVE)) continue;
            t.setBlock(at, Blocks.AIR);
            t.setBlock(at, state);
            MachineBlockEntity machine = BusTests.machine(t, at);
            Set<Direction> sides = EnumSet.noneOf(Direction.class);
            BlockKey here = Convert.key(machine.getBlockPos());
            for (Direction look : Direction.values()) {
                List<Port> ports = machine.preview(machine.getBlockPos().getCenter().add(Vec3.atLowerCornerOf(look.getNormal()).scale(0.4)));
                if (ports.isEmpty()) continue;
                movable.add(block);
                sides.add(side(machine, ports));
                for (Port port : ports) {
                    t.assertTrue(Wiring.free(t.getLevel(), port.cell(here)), "A port of " + state + " is inside: " + port);
                    t.assertTrue(machine.ports().stream().allMatch(other -> ports.stream().anyMatch(moved -> moved.name().equals(other.name())) || !other.cell(here).equals(port.cell(here))), "Two ports of " + state + " are in one place: " + port);
                }
            }
            boolean full = state.getShape(t.getLevel(), t.absolutePos(at)).bounds().getSize() == 1;
            t.assertTrue(sides.isEmpty() || sides.size() == (full ? 6 : 4), state + " has room at " + sides);
        }
        t.assertTrue(movable.containsAll(Content.everyLight().map(DeferredBlock::get).toList())
                && movable.containsAll(List.of(Content.SWITCH.get(), Content.BREAKER.get(), Content.SENSOR.get(), Content.ANTENNA.get(), Content.ACCESS_POINT.get(), Content.CALL_PANEL.get(), Content.SOLAR_ARRAY.get(), Content.SUN_SENSOR.get(), Content.WIND_GAUGE.get()))
                && movable.size() == Content.everyLight().count() + 9 + Chip.values().length + Content.LOCKERS.size() - 1, "A wrench moves the ports of " + movable);
        t.succeed();
    }
}
