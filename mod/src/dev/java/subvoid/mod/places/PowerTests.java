package subvoid.mod.places;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import subvoid.api.PortKey;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Bars;
import subvoid.mod.content.CableItem;
import subvoid.mod.content.Content;
import subvoid.mod.content.HighVoltage;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Transformer;
import subvoid.mod.grid.Grid;
import subvoid.mod.grid.Line;
import subvoid.mod.grid.Lines;
import subvoid.mod.wiring.Wiring;

/** High-voltage lines, where the world has them and where people build them. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class PowerTests {
    private static final Logger LOG = LoggerFactory.getLogger(PowerTests.class);

    private PowerTests() {}

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void cablesJoinEverySiteOfAGroup(GameTestHelper t) {
        Atlas atlas = AtlasTests.atlas(t, 1);
        for (Atlas.Group group : List.copyOf(atlas.groupsNear(BlockPos.ZERO, 900))) {
            long start = System.nanoTime();
            Power power = atlas.power(group);
            long took = (System.nanoTime() - start) / 1_000_000;
            int low = 0;
            double longest = 0;
            for (Line line : power.lines()) {
                longest = Math.max(longest, line.length());
                if (!line.bare() && line.points(4).stream().anyMatch(point -> point.y < atlas.height((int) Math.floor(point.x), (int) Math.floor(point.z)) + 4)) low++;
            }
            LOG.info("POWER {} of {} sites have a yard, {} pylons, {} cables, longest {}, {} close to the ground, {} ms", power.stations().size(), group.sites().size(), power.towers().size(), power.lines().size(), (int) longest, low, took);
            t.assertTrue(longest <= Line.REACH, "A cable is " + longest + " blocks long");
            t.assertTrue(power.stations().size() >= group.sites().size() - 2, "Sites without power");
            for (Power.Tower tower : power.towers()) for (Atlas.Site site : group.sites()) t.assertFalse(site.ground().intersects(tower.at().getX() - 9, tower.at().getZ() - 9, tower.at().getX() + 9, tower.at().getZ() + 9), "A pylon stands in " + site.kind());
            Power.Station first = power.stations().iterator().next();
            Set<BlockPos> reached = new HashSet<>();
            ArrayDeque<BlockPos> open = new ArrayDeque<>(List.of(first.at().offset(first.yard().bushings().getFirst())));
            while (!open.isEmpty()) {
                BlockPos at = open.poll();
                if (reached.add(at)) for (Line line : power.at(at)) if (!line.bare()) open.add(line.other(at));
            }
            for (Power.Station station : power.stations()) t.assertTrue(station.yard().bushings().stream().anyMatch(at -> reached.contains(station.at().offset(at))), "No cable from one yard to another");
        }
        t.succeed();
    }

    /** A site has power as long as a cable leads from it to a power plant that works. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void sitesGoDarkWithoutTheirLine(GameTestHelper t) {
        Atlas atlas = AtlasTests.atlas(t, 1);
        Grid grid = Grid.of(t.getLevel());
        grid.plan(atlas);
        try {
            Atlas.Group group = atlas.groupAt(BlockPos.ZERO);
            Power power = atlas.power(group);
            List<Atlas.Site> sites = group.sites().stream().filter(site -> power.station(site.id()) != null).toList(), plants = sites.stream().filter(group.plants()::contains).toList();
            for (Atlas.Site site : sites) t.assertTrue(Boolean.TRUE.equals(grid.feeds(site.center())), site.kind() + " has no power");
            Atlas.Site cutOff = sites.stream().filter(site -> !plants.contains(site)).findFirst().orElseThrow();
            Power.Station station = power.station(cutOff.id());
            List<Line> lines = station.yard().bushings().stream().flatMap(clamp -> power.at(station.at().offset(clamp)).stream()).filter(line -> !line.bare()).distinct().toList();
            t.assertFalse(lines.isEmpty(), "No cable leads to " + cutOff.kind());
            lines.forEach(grid::cut);
            t.assertTrue(Boolean.FALSE.equals(grid.feeds(cutOff.center())), "It has power without a cable");
            for (Atlas.Site plant : plants) t.assertTrue(Boolean.TRUE.equals(grid.feeds(plant.center())), "The power plant went dark too");
            lines.subList(1, lines.size()).forEach(grid::hung);
            grid.hung(lines.getFirst());
            t.assertTrue(Boolean.TRUE.equals(grid.feeds(cutOff.center())), "It stays dark with its cables back");
            for (Atlas.Site plant : plants) {
                t.assertTrue(Boolean.TRUE.equals(grid.feeds(cutOff.center())), "One power plant is not enough");
                grid.down(plant.id(), true);
            }
            for (Atlas.Site site : sites) t.assertTrue(Boolean.FALSE.equals(grid.feeds(site.center())), site.kind() + " has power without a power plant");
            grid.down(plants.getFirst().id(), false);
            for (Atlas.Site site : sites) t.assertTrue(Boolean.TRUE.equals(grid.feeds(site.center())), site.kind() + " stays dark");
        } finally {
            grid.plan(null);
        }
        t.succeed();
    }

    /** What a pylon is made of holds together, and every clamp hangs on something. */
    @GameTest(template = "empty")
    public static void everythingOnPylonsHasSupport(GameTestHelper t) {
        for (Pylon.Kind kind : Pylon.Kind.values()) for (Pylon pylon : List.of(Pylon.of(kind, 0), Pylon.of(kind, Pylon.STEP).turned())) pylon.blocks().forEach((at, state) -> {
            if (state.getBlock() instanceof HighVoltage.Held) t.assertTrue(pylon.blocks().containsKey(at.relative(state.getValue(HighVoltage.Held.FACING).getOpposite())), kind + ": nothing holds " + state + " at " + at);
        });
        Yard yard = Yard.of(net.minecraft.world.level.block.Rotation.NONE);
        yard.blocks().forEach((at, state) -> { if (state.getBlock() instanceof HighVoltage.Held) t.assertTrue(yard.blocks().containsKey(at.relative(state.getValue(HighVoltage.Held.FACING).getOpposite())), "Nothing holds " + state + " at " + at); });
        t.succeed();
    }

    private static void stand(GameTestHelper t, BlockPos at) {
        t.setBlock(at, Content.TRANSFORMER.get());
        t.setBlock(at.above(), HighVoltage.CERAMIC_INSULATOR.get());
        t.setBlock(at.above(2), HighVoltage.CLAMP.get());
    }

    /** Power goes from one transformer to another as long as the cable hangs there. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void cablesCarryPower(GameTestHelper t) {
        BlockPos from = new BlockPos(2, 2, 8), to = new BlockPos(13, 2, 8);
        stand(t, from);
        stand(t, to);
        BlockPos generator = from.south(3);
        t.setBlock(generator, Content.GENERATOR.get());
        var made = (MachineBlockEntity) t.getBlockEntity(generator);
        String port = made.ports().stream().filter(each -> each.bus() == subvoid.api.Bus.POWER).findFirst().orElseThrow().name();
        Wiring.connect(t.getLevel(), new PortKey(Convert.key(t.absolutePos(generator)), port), new PortKey(Convert.key(t.absolutePos(from)), "power"), List.of(), "subvoid:heavy_wire", 40_000_000);
        ((Transformer) t.getBlockEntity(from)).stored(Transformer.HOLDS / 2);
        t.assertValueEqual(CableItem.hang(t.getLevel(), t.absolutePos(from.above(2)), t.absolutePos(to.above(2))), "connected", "a new cable");
        t.assertValueEqual(CableItem.hang(t.getLevel(), t.absolutePos(to.above(2)), t.absolutePos(from.above(2))), "duplicate", "the same cable again");
        t.runAfterDelay(60, () -> {
            long here = ((Transformer) t.getBlockEntity(from)).stored(), there = ((Transformer) t.getBlockEntity(to)).stored();
            t.assertTrue(there > Transformer.HOLDS / 5 && Math.abs(here - there) < Transformer.HOLDS / 50, "It holds " + here + " and " + there);
            // Without the insulator the clamp falls, and the cable with it
            t.destroyBlock(to.above());
            ((Transformer) t.getBlockEntity(to)).stored(0);
        });
        t.runAfterDelay(120, () -> {
            t.assertTrue(Lines.at(t.getLevel(), t.absolutePos(from.above(2))).isEmpty(), "The cable still hangs there");
            t.assertValueEqual(((Transformer) t.getBlockEntity(to)).stored(), 0L, "what gets over a cut cable");
            t.succeed();
        });
    }

    /** Struts reach over edges and corners, but not where there is a way along the sides. */
    @GameTest(template = "empty")
    public static void strutsReachEachOther(GameTestHelper t) {
        Block strut = HighVoltage.STRUT.get();
        BlockPos at = new BlockPos(5, 5, 5);
        for (BlockPos each : List.of(at, at.above().east(), at.below(), at.below().north())) t.setBlock(each, strut);
        List<Bars.Arm> arms = HighVoltage.STRUT.get().arms(strut.defaultBlockState(), t.getLevel(), t.absolutePos(at));
        t.assertValueEqual(Set.copyOf(arms.stream().map(arm -> new BlockPos(arm.to())).toList()), Set.of(new BlockPos(1, 1, 0), new BlockPos(0, -1, 0)), "where it reaches");
        t.setBlock(at.relative(Direction.EAST), HighVoltage.BRACE.get().defaultBlockState().setValue(Bars.Brace.WAY, Bars.Way.X));
        List<Bars.Arm> brace = HighVoltage.BRACE.get().arms(t.getBlockState(at.east()), t.getLevel(), t.absolutePos(at.east()));
        t.assertTrue(brace.size() == 2 && brace.stream().filter(Bars.Arm::whole).count() == 1, "A brace ends at the middle of the strut: " + brace);
        t.succeed();
    }
}
