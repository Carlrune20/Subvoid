package subvoid.mod.places;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.PortKey;
import subvoid.api.Wire;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Structures;
import subvoid.mod.land.Terrain;
import subvoid.mod.wiring.Wiring;
import subvoid.sim.land.Land;

/** Abandoned buildings and the tunnels under the ground. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class RuinTests {
    private static final Logger LOG = LoggerFactory.getLogger(RuinTests.class);
    /** Cells of the grid of each set to look at, on each side. */
    private static final int SIDE = 12;

    private RuinTests() {}

    /** Every place that has something to take can be reached on foot, in each building and in what is below it. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void peopleGetEverywhereInRuins(GameTestHelper t) {
        List<String> wrong = new ArrayList<>();
        for (String kind : Ruin.KINDS) for (boolean cellar : Ruin.digs(kind) ? List.of(false, true) : List.of(false)) {
            Plan plan = Ruin.plan(kind, cellar);
            Ground ground = new Ground(plan);
            // From the ground outside, which is as high as the floor
            ground.flat(new BlockKey(0, 0, 0), plan.size());
            Set<BlockKey> start = around(new BlockKey(0, 0, 0), plan.size());
            wrong.addAll(ground.unreached(plan, start, kind + (cellar ? " with a cellar" : "")));
        }
        t.assertTrue(wrong.isEmpty(), wrong.size() + " places are out of reach: " + wrong);
        t.succeed();
    }

    /** Tunnels find room nearly everywhere, all lamps are on one line, and people can walk from every shaft to every room. */
    @GameTest(template = "empty", timeoutTicks = 6000)
    public static void tunnelsFitUnderTheGround(GameTestHelper t) {
        World world = new World(t);
        var placement = world.placement("tunnels");
        int tried = 0, dry = 0, stands = 0, wires = 0, lost = 0;
        long spent = 0, longest = 0;
        List<String> wrong = new ArrayList<>(), where = new ArrayList<>();
        for (int i = 0; i < SIDE; i++) for (int j = 0; j < SIDE; j++) {
            ChunkPos chunk = placement.getPotentialStructureChunk(1, (i - SIDE / 2) * placement.spacing(), (j - SIDE / 2) * placement.spacing());
            tried++;
            if (Siting.height(world.land, chunk.getMiddleBlockX(), chunk.getMiddleBlockZ()) > world.water) dry++;
            long since = System.nanoTime();
            Map<Long, Integer> known = new HashMap<>();
            RandomSource random = RandomSource.create(chunk.toLong());
            Tunnel.Layout layout = Tunnel.layout((x, z) -> known.computeIfAbsent(ChunkPos.asLong(x, z), at -> Siting.height(world.land, x, z)), chunk.getMiddleBlockX(), chunk.getMiddleBlockZ(), world.water, box -> true, random);
            long took = System.nanoTime() - since;
            spent += took;
            longest = Math.max(longest, took);
            if (layout == null) continue;
            stands++;
            Plan plan = layout.plan();
            String name = "the tunnel at " + layout.corner().toShortString();
            where.add(layout.heads().getFirst().getCenter().toShortString());
            if (stands % 6 != 1) continue;
            long torn = plan.joints().stream().filter(Plan.Joint::torn).count();
            if (torn < 1 || torn > 2) wrong.add(torn + " torn wires in " + name);
            int found = Joiner.join(plan, RandomSource.create(1)).size();
            wires += found;
            if (found != plan.joints().size() + torn) { lost += plan.joints().size() + (int) torn - found; wrong.add(plan.joints().size() + torn - found + " wires are missing in " + name); }
            Ground ground = new Ground(plan);
            Set<BlockKey> start = new HashSet<>();
            for (BoundingBox head : layout.heads()) {
                BlockKey at = Convert.key(new BlockPos(head.minX(), head.minY(), head.minZ()).subtract(layout.corner())), size = new BlockKey(head.getXSpan(), 1, head.getZSpan());
                ground.flat(at, size);
                if (start.isEmpty()) start.addAll(around(at, size));
            }
            wrong.addAll(ground.unreached(plan, start, name));
        }
        LOG.info("TUNNELS {} of {} places, {} of them dry, have a tunnel, in {} ms, {} ms at most. {} wires, {} lost. They are at {}", stands, tried, dry, spent / 1_000_000, longest / 1_000_000, wires, lost, where);
        wrong.forEach(each -> LOG.info("TUNNELS   {}", each));
        t.assertTrue(stands > 0.7 * dry, "Only " + stands + " of " + dry + " places have a tunnel");
        t.assertTrue(wrong.isEmpty(), wrong.size() + " things are wrong: " + wrong.subList(0, Math.min(6, wrong.size())));
        t.succeed();
    }

    /** With fuel in the generator, the breaker closed and the torn wires mended, there is light in all of a tunnel, and not before. */
    @GameTest(template = "empty", batch = "tunnel", timeoutTicks = 1200)
    public static void peopleCanBringTheLightBack(GameTestHelper t) {
        ServerLevel level = t.getLevel();
        int floor = t.absolutePos(BlockPos.ZERO).getY() + 90;
        BlockPos middle = new BlockPos(5000 + level.random.nextInt(4000) * 16, 0, 40000);
        Tunnel.Layout layout = Tunnel.layout((x, z) -> floor, middle.getX(), middle.getZ(), floor - 20, box -> true, RandomSource.create(5));
        t.assertTrue(layout != null, "There is no room on flat ground");
        List<StructurePiece> pieces = Tunnel.pieces(layout, RandomSource.create(6));
        BoundingBox whole = BoundingBox.encapsulatingBoxes(pieces.stream().map(StructurePiece::getBoundingBox)::iterator).orElseThrow();
        List<ChunkPos> chunks = Builder.chunks(whole);
        for (ChunkPos chunk : chunks) level.setChunkForced(chunk.x, chunk.z, true);
        Builder.build(level, chunks, pieces, middle.atY(floor));
        List<BlockPos> lamps = new ArrayList<>();
        BlockPos[] found = new BlockPos[2];
        t.startSequence().thenIdle(40).thenExecute(() -> {
            for (ChunkPos at : chunks) for (BlockEntity entity : level.getChunk(at.x, at.z).getBlockEntities().values()) {
                if (!whole.isInside(entity.getBlockPos())) continue;
                BlockState state = entity.getBlockState();
                if (state.is(Content.GENERATOR.get())) found[0] = entity.getBlockPos();
                if (state.is(Content.BREAKER.get())) found[1] = entity.getBlockPos();
                if (entity instanceof RandomizableContainer box && box.getLootTable() != null) t.assertTrue(level.getServer().reloadableRegistries().getLootTable(box.getLootTable()) != LootTable.EMPTY, "There is no " + box.getLootTable());
            }
            BlockPos corner = layout.corner();
            for (Plan.Joint joint : layout.plan().joints()) for (int number : List.of(joint.a(), joint.b())) {
                BlockPos lamp = Convert.pos(link(layout.plan(), number)).offset(corner);
                if (!lamps.contains(lamp)) lamps.add(lamp);
            }
            t.assertTrue(found[0] != null && found[1] != null, "There is no generator or no breaker");
            t.assertTrue(lamps.stream().noneMatch(lamp -> active(level, lamp)), "There is light already");
            MachineBlockEntity generator = (MachineBlockEntity) level.getBlockEntity(found[0]);
            generator.use();
            t.assertFalse(active(level, found[0]), "It runs without fuel");
            generator.insert(t.makeMockPlayer(GameType.SURVIVAL), new ItemStack(Content.FUEL_CAN.get()));
            generator.use();
            ((MachineBlockEntity) level.getBlockEntity(found[1])).use();
        }).thenIdle(20).thenExecute(() -> {
            long lit = lit(level, lamps);
            LOG.info("TUNNELS {} of {} lamps have light before the wires are mended", lit, lamps.size());
            t.assertTrue(lit > 0 && lit < lamps.size(), lit + " of " + lamps.size() + " lamps have light");
            for (Plan.Joint joint : layout.plan().joints()) {
                if (!joint.torn()) continue;
                PortKey a = new PortKey(link(layout.plan(), joint.a()).plus(Convert.key(layout.corner())), "power"), b = new PortKey(link(layout.plan(), joint.b()).plus(Convert.key(layout.corner())), "power");
                t.assertValueEqual(Wiring.connect(level, a, b, List.of(), false, "subvoid:red_wire", 2_000_000), Wiring.Outcome.CONNECTED, "the mended wire from " + a + " to " + b);
            }
        }).thenIdle(20).thenExecute(() -> {
            long broken = lamps.stream().filter(lamp -> !active(level, lamp)).count();
            LOG.info("TUNNELS {} of {} lamps have no light after that", broken, lamps.size());
            t.assertTrue(broken == lamps.stream().filter(lamp -> Lamp.broken(level.getBlockState(lamp))).count(), broken + " of " + lamps.size() + " lamps have no light");
        }).thenExecute(() -> { for (ChunkPos chunk : chunks) level.setChunkForced(chunk.x, chunk.z, false); }).thenSucceed();
    }

    /** The army left its battery on. */
    @GameTest(template = "empty", batch = "tent", timeoutTicks = 400)
    public static void screensGlowInATentOfRadios(GameTestHelper t) {
        ServerLevel level = t.getLevel();
        BlockPos origin = new BlockPos(5000 + level.random.nextInt(4000) * 16, t.absolutePos(BlockPos.ZERO).getY() + 4, 44000);
        Plan plan = Ruin.plan("tent_signals", false);
        BoundingBox box = PartPiece.box(origin, plan.size(), 0);
        List<ChunkPos> chunks = Builder.chunks(box);
        for (ChunkPos chunk : chunks) level.setChunkForced(chunk.x, chunk.z, true);
        Builder.build(level, chunks, Warehouse.pieces(box, origin, 0, plan, RandomSource.create(1)), origin);
        t.startSequence().thenIdle(60).thenExecute(() -> {
            List<BlockPos> screens = BlockPos.betweenClosedStream(box).filter(pos -> level.getBlockState(pos).is(Content.TERMINAL.get())).map(BlockPos::immutable).toList();
            t.assertValueEqual(screens.size(), 2, "computers");
            for (BlockPos pos : screens) t.assertTrue(active(level, pos), "The screen at " + pos.subtract(origin) + " is dark: " + ((MachineBlockEntity) level.getBlockEntity(pos)).reading());
        }).thenExecute(() -> { for (ChunkPos chunk : chunks) level.setChunkForced(chunk.x, chunk.z, false); }).thenSucceed();
    }

    /** Ruins stand on level ground between the other places. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void ruinsStandBetweenThePlaces(GameTestHelper t) {
        World world = new World(t);
        Atlas atlas = AtlasTests.atlas(t, 1);
        var structures = world.registries.registryOrThrow(Registries.STRUCTURE);
        for (String set : List.of("ruins", "tunnels")) {
            var placement = world.placement(set);
            var structure = structures.getOrThrow(ResourceKey.create(Registries.STRUCTURE, Subvoid.id(set.substring(0, set.length() - 1))));
            var state = world.generator.createState(world.registries.lookupOrThrow(Registries.STRUCTURE_SET), world.random, 1);
            int stands = 0, reach = 64;
            List<String> where = new ArrayList<>();
            for (int i = -reach / placement.spacing(); i <= reach / placement.spacing(); i++) for (int j = -reach / placement.spacing(); j <= reach / placement.spacing(); j++) {
                ChunkPos chunk = placement.getPotentialStructureChunk(1, i * placement.spacing(), j * placement.spacing());
                if (!placement.isStructureChunk(state, chunk.x, chunk.z)) continue;
                var start = structure.generate(world.registries, world.generator, world.generator.getBiomeSource(), world.random, t.getLevel().getStructureManager(), 1, chunk, 0, LevelHeightAccessor.create(-128, 448), structure.biomes()::contains);
                if (!start.isValid()) continue;
                stands++;
                start.getPieces().stream().filter(piece -> piece instanceof PartPiece part && part.part().startsWith(Ruin.FOLDER + "/")).forEach(piece -> t.assertTrue(atlas.clear(piece.getBoundingBox()), "A pylon stands in " + piece.getBoundingBox()));
                where.add(start.getPieces().getFirst().getBoundingBox().getCenter().toShortString() + " " + ((PartPiece) start.getPieces().stream().filter(piece -> piece instanceof PartPiece part && part.part().startsWith(Ruin.FOLDER)).findFirst().orElseThrow()).part().substring(5));
            }
            LOG.info("RUINS {} {} within {} chunks: {}", stands, set, reach, where);
            t.assertTrue(stands >= (set.equals("ruins") ? 40 : 10), "Only " + stands + " " + set);
        }
        t.succeed();
    }

    /** Places to stand just outside a building. */
    private static Set<BlockKey> around(BlockKey corner, BlockKey size) {
        Set<BlockKey> around = new HashSet<>();
        for (int x = -2; x <= size.x() + 1; x++) for (int z = -2; z <= size.z() + 1; z++) if (x < 0 || z < 0 || x >= size.x() || z >= size.z()) around.add(corner.plus(new BlockKey(x, 1, z)));
        return around;
    }

    private static final class Lamp {
        static boolean broken(BlockState state) { return state.hasProperty(subvoid.mod.content.Glass.STATE) && state.getValue(subvoid.mod.content.Glass.STATE) == subvoid.mod.content.Glass.State.BROKEN; }
    }

    private static long lit(ServerLevel level, List<BlockPos> lamps) { return lamps.stream().filter(lamp -> active(level, lamp)).count(); }

    private static boolean active(ServerLevel level, BlockPos pos) { return level.getBlockState(pos).getValue(MachineBlock.ACTIVE); }

    private static BlockKey link(Plan plan, int spot) { return plan.spots().get(spot).in(Part.get(plan.spots().get(spot).part()).links().get(Part.POWER)); }

    /** Our planet, although the tests run in a flat world. */
    private static final class World {
        final net.minecraft.core.RegistryAccess registries;
        final NoiseBasedChunkGenerator generator;
        final RandomState random;
        final Land land;
        final int water;

        World(GameTestHelper t) {
            registries = t.getLevel().registryAccess();
            generator = (NoiseBasedChunkGenerator) registries.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).createWorldDimensions().get(LevelStem.OVERWORLD).orElseThrow().generator();
            random = RandomState.create(generator.generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), 1);
            land = Terrain.of(generator, random);
            water = generator.getSeaLevel();
        }

        RandomSpreadStructurePlacement placement(String set) { return (RandomSpreadStructurePlacement) registries.registryOrThrow(Registries.STRUCTURE_SET).getOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, Subvoid.id(set))).placement(); }
    }

    /** Where people can go between the blocks of a plan. They open every door, climb ladders, and crawl where it is low. */
    private static final class Ground {
        /** Half blocks, so that a slab is half of one. What is not in here is rock. */
        private final Map<BlockKey, Integer> high = new HashMap<>();
        private final Set<BlockKey> ladders = new HashSet<>();

        Ground(Plan plan) {
            for (Plan.Spot spot : plan.spots()) for (Part.Placed block : Part.get(spot.part()).blocks()) {
                BlockKey at = spot.in(block.at());
                high.put(at, height(block.state()));
                if (climbs(block.state())) ladders.add(at);
                else ladders.remove(at);
            }
        }

        /** Level ground around a building, and air over it, where the building does not say what is there. */
        void flat(BlockKey corner, BlockKey size) {
            for (int x = -2; x <= size.x() + 1; x++) for (int z = -2; z <= size.z() + 1; z++) for (int y = 0; y < 12; y++) high.putIfAbsent(corner.plus(new BlockKey(x, y, z)), y == 0 ? 2 : 0);
        }

        private static boolean climbs(BlockState state) { return state.is(BlockTags.CLIMBABLE) || state.getBlock() instanceof Structures.Ladder || state.getBlock() instanceof Structures.Hatch; }

        private static int height(BlockState state) {
            Block block = state.getBlock();
            if (block instanceof DoorBlock || block instanceof TrapDoorBlock || climbs(state) || state.is(Content.DOOR_PANEL.get())) return 0;
            VoxelShape shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            // Thin things stand in a corner of their block or hang from above
            if (shape.isEmpty() || shape.bounds().getXsize() * shape.bounds().getZsize() < 0.3 || shape.min(Direction.Axis.Y) > 0.5) return 0;
            return shape.max(Direction.Axis.Y) > 0.55 ? 2 : shape.max(Direction.Axis.Y) > 0.1 ? 1 : 0;
        }

        private boolean free(BlockKey at) { return high.getOrDefault(at, high.containsKey(at.plus(new BlockKey(0, -1, 0))) ? 0 : 2) < 2; }

        private boolean stands(BlockKey at) { return free(at) && (high.getOrDefault(at, 0) == 1 || high.getOrDefault(at.plus(new BlockKey(0, -1, 0)), 2) == 2 || ladders.contains(at) || ladders.contains(at.plus(new BlockKey(0, -1, 0)))); }

        Set<BlockKey> walk(Set<BlockKey> start) {
            Set<BlockKey> seen = new HashSet<>();
            Deque<BlockKey> next = new ArrayDeque<>();
            for (BlockKey at : start) if (seen.add(at)) next.add(at);
            while (!next.isEmpty()) {
                BlockKey at = next.remove();
                for (int side = 0; side < 6; side++) for (int up = -2; up <= 1; up++) {
                    if (side >= 4 && up != 0) continue;
                    BlockKey to = side >= 4 ? at.plus(new BlockKey(0, side == 4 ? 1 : -1, 0)) : at.plus(new BlockKey(side == 0 ? 1 : side == 1 ? -1 : 0, up, side == 2 ? 1 : side == 3 ? -1 : 0));
                    if (!high.containsKey(to) || !stands(to)) continue;
                    if (side >= 4 && !ladders.contains(to) && !ladders.contains(at)) continue;
                    // The space over the lower one of the two has to be open
                    boolean open = true;
                    for (int y = Math.min(at.y(), to.y()) + 1; y <= Math.max(at.y(), to.y()); y++) open &= side >= 4 || free(new BlockKey(at.y() < to.y() ? at.x() : to.x(), y, at.y() < to.y() ? at.z() : to.z()));
                    if (open && seen.add(to)) next.add(to);
                }
            }
            return seen;
        }

        /** All marks for things to take without a place beside them where someone can be. */
        List<String> unreached(Plan plan, Set<BlockKey> start, String name) {
            Set<BlockKey> seen = walk(start);
            List<String> wrong = new ArrayList<>();
            for (Plan.Spot spot : plan.spots()) for (Part.Mark mark : Part.get(spot.part()).loot()) {
                BlockKey at = spot.in(mark.at());
                boolean near = false;
                for (int dx = -2; dx <= 2; dx++) for (int dy = -2; dy <= 1; dy++) for (int dz = -2; dz <= 2; dz++) near |= Math.abs(dx) + Math.abs(dz) <= 2 && seen.contains(at.plus(new BlockKey(dx, dy, dz)));
                if (!near) wrong.add(mark.name() + " at " + mark.at() + " in " + spot.part() + " of " + name);
            }
            return wrong;
        }
    }
}
