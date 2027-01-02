package subvoid.mod.places;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Wire;
import subvoid.dev.BusTests;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Locker;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Terminal;
import subvoid.mod.guard.Guard;
import subvoid.mod.land.Terrain;
import subvoid.mod.wiring.WireStorage;
import subvoid.sim.land.Land;

/** The buildings that the world makes by itself. They are too big for the usual place of a test, so they stand far away from it. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class PlaceTests {
    private static final Logger LOG = LoggerFactory.getLogger(PlaceTests.class);
    private static final ResourceKey<Structure> WAREHOUSE = ResourceKey.create(Registries.STRUCTURE, Subvoid.id("warehouse"));
    private static final int SEEDS = 12, BUILDINGS = 36;

    private PlaceTests() {}

    /** Whatever pieces a building has, power and data get from each to the next. */
    @GameTest(template = "empty")
    public static void allPiecesFitTogether(GameTestHelper t) {
        Set<String> used = new HashSet<>();
        for (int seed = 0; seed < SEEDS; seed++) for (int i = 0; i < 1 + 3 * Plan.Kind.values().length; i++) {
            RandomSource random = RandomSource.create(seed);
            Plan plan = i == 0 ? Plan.of(0, random) : Plan.warehouse(Plan.Kind.values()[(i - 1) / 3], Plan.FEWEST + (i - 1) % 3, random);
            int expected = 0;
            for (Plan.Joint joint : plan.joints()) {
                Set<String> shared = new HashSet<>(Part.get(plan.spots().get(joint.a()).part()).links().keySet());
                shared.retainAll(Part.get(plan.spots().get(joint.b()).part()).links().keySet());
                t.assertTrue(shared.contains("power"), "No power from " + plan.spots().get(joint.a()) + " to " + plan.spots().get(joint.b()));
                expected += shared.size();
            }
            t.assertValueEqual(Joiner.join(plan, RandomSource.create(seed)).size(), expected, "wires in the building " + plan.spots());
            t.assertTrue(plan.spots().stream().anyMatch(spot -> Part.get(spot.part()).spawns().stream().anyMatch(mark -> mark.name().equals("leader"))), "It can stand empty: " + plan.spots());
            for (Plan.Spot spot : plan.spots()) {
                used.add(spot.part());
                var size = Part.get(spot.part()).size();
                t.assertTrue(spot.at().x() + size.x() <= plan.size().x() && spot.at().y() + size.y() <= plan.size().y() && spot.at().z() + size.z() <= plan.size().z(), spot + " stands out of the building");
            }
        }
        t.assertValueEqual(used.size(), 45, "pieces that are in use");
        t.succeed();
    }

    /** A building has the same secrets in all of its rooms, and another building has others. */
    @GameTest(template = "empty")
    public static void codesBelongToABuilding(GameTestHelper t) {
        String text = "{code:armory} {code:safe} {name:a} {name:b} {site}", first = new Story(1, 1).fill(text);
        t.assertFalse(first.contains("{"), "A blank is left in " + first);
        t.assertTrue(first.matches("\\d{4} \\d{4} .*"), "The codes are " + first);
        t.assertValueEqual(new Story(1, 1).fill(text), first, "secrets of the same building");
        t.assertFalse(new Story(2, 1).fill(text).equals(first), "Two buildings have the same secrets");
        t.succeed();
    }

    /** Whoever reads the notes and searches the files can open everything, whatever the building. */
    @GameTest(template = "empty")
    public static void codesCanBeFound(GameTestHelper t) {
        for (int strength = Puzzle.EASIEST; strength <= Puzzle.HARDEST; strength++) for (int seed = 0; seed < 50; seed++) {
            Story story = new Story(seed, strength);
            Puzzle puzzle = story.puzzle();
            String where = " with strength " + strength + " and seed " + seed, notes = String.join("\n", puzzle.notes(Puzzle.CAGE));
            t.assertValueEqual(puzzle.password(Puzzle.CAGE).isEmpty(), strength == 1, "whether the computer is open" + where);
            if (strength == 2) t.assertTrue(notes.contains(puzzle.password(Puzzle.CAGE)) || notes.contains(puzzle.password(Puzzle.CAGE).replaceAll("\\d", "")), "No note has the password" + where);
            Map<String, String> below = puzzle.files(Puzzle.CAGE);
            if (strength > 2) t.assertTrue(String.join("", below.values()).contains(puzzle.password(Puzzle.SAFE)), "Nobody knows the password of the computer upstairs" + where);
            for (String computer : List.of(Puzzle.CAGE, Puzzle.SAFE, Puzzle.STORE, Puzzle.VAULT)) {
                String code = story.fill("{code:" + (computer.equals(Puzzle.CAGE) ? "armory" : computer) + "}");
                Map<String, String> files = puzzle.files(computer);
                t.assertTrue(files.size() > 50, "Only " + files.size() + " files");
                for (String folder : List.of("log", "mail", "lists")) {
                    int letters = files.entrySet().stream().filter(file -> file.getKey().startsWith("/home/" + folder + "/")).mapToInt(file -> file.getValue().length()).sum();
                    t.assertTrue(letters > 2000 && letters < 28_000, "/home/" + folder + " has " + letters + " letters, and a computer has to search all of them at once");
                }
                t.assertValueEqual(solve(files, computer), code, "what the files say about the " + computer + where);
            }
        }
        t.succeed();
    }

    /** What someone does with the files of a computer. */
    private static String solve(Map<String, String> files, String what) {
        List<String> lines = new TreeMap<>(files).values().stream().flatMap(String::lines).filter(line -> line.contains("the " + what)).toList();
        String code = "";
        for (String line : lines) {
            var found = Pattern.compile("(?:opens with|new code for the \\w+:|code for the \\w+:|starts with) (\\d+)").matcher(line);
            if (found.find()) code = found.group(1);
        }
        for (String line : lines) if (line.contains(" ends with ")) code += line.replaceAll("\\D", "");
        return lines.stream().anyMatch(line -> line.contains("backwards")) ? new StringBuilder(code).reverse().toString() : code;
    }

    /** On a real terminal: the password from the note, then a search through all files. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aTerminalKeepsItsArchive(GameTestHelper t) {
        BlockPos at = new BlockPos(8, 2, 12);
        BusTests.floor(t);
        BusTests.generator(t);
        Story story = new Story(7, 2);
        CompoundTag settings = new CompoundTag();
        settings.putString("disk", "hdd");
        settings.putString("archive", Puzzle.CAGE);
        CompoundTag saved = new CompoundTag();
        saved.put("settings", story.settings(settings));
        Terminal terminal = BusTests.terminal(t, at, saved);
        t.startSequence().thenWaitUntil(() -> t.assertTrue("Password: ".equals(terminal.current().prompt()), "It asks for no password but shows " + terminal.current().prompt())).thenExecute(() -> {
            terminal.act(ComputerMachine.Action.TYPE, story.puzzle().password(Puzzle.CAGE));
        }).thenIdle(20).thenExecute(() -> terminal.act(ComputerMachine.Action.TYPE, "cat /home/log/* | grep 'the cage'"))
                .thenWaitUntil(() -> t.assertTrue(terminal.current().lines().stream().anyMatch(line -> line.contains(story.fill("{code:armory}"))), "It shows " + terminal.current().lines())).thenSucceed();
    }

    /** Someone who crawls is as small as people get, and still does not fit through any opening of a vault. */
    @GameTest(template = "empty")
    public static void nobodyCrawlsOutOfAVault(GameTestHelper t) {
        for (Plan.Kind kind : Plan.Kind.values()) {
            String part = Plan.warehouse(kind, Plan.MOST, RandomSource.create(1)).spots().stream().map(Plan.Spot::part).filter(name -> name.endsWith("_vault")).findFirst().orElseThrow();
            Vec3 out = wayOut(Part.get(part), new Vec3(3.5, 1, 3.7), new AABB(0, 0, 0, 8, 5, 6));
            t.assertTrue(out == null, "Someone gets out of " + part + " at " + out);
        }
        t.succeed();
    }

    /** Where someone who crawls gets out of a room, or null if they do not. It looks at all places that they can float to, a sixteenth of a block apart. */
    private static @Nullable Vec3 wayOut(Part part, Vec3 from, AABB room) {
        double step = 1 / 16.0, half = 0.3, high = 0.6;
        Map<BlockKey, List<AABB>> shapes = new HashMap<>();
        part.states().forEach((at, state) -> shapes.put(at, state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).move(at.x(), at.y(), at.z()).toAabbs()));
        Deque<BlockPos> open = new ArrayDeque<>(List.of(BlockPos.ZERO));
        Set<BlockPos> seen = new HashSet<>(open);
        while (!open.isEmpty()) {
            BlockPos at = open.poll();
            Vec3 feet = from.add(at.getX() * step, at.getY() * step, at.getZ() * step);
            AABB body = new AABB(feet.x - half, feet.y, feet.z - half, feet.x + half, feet.y + high, feet.z + half).deflate(1e-6);
            boolean fits = BlockPos.betweenClosedStream(body).noneMatch(pos -> shapes.getOrDefault(Convert.key(pos), List.of()).stream().anyMatch(body::intersects));
            if (at.equals(BlockPos.ZERO) && !fits) throw new IllegalArgumentException("There is no room at " + from);
            if (!fits) continue;
            if (!room.contains(feet)) return feet;
            for (Direction way : Direction.values()) if (seen.add(at.relative(way))) open.add(at.relative(way));
        }
        return null;
    }

    @GameTest(template = "empty", batch = "warehouse_north", timeoutTicks = 400)
    public static void warehouseWorks(GameTestHelper t) { build(t, Plan.Kind.HALL, 3, 0, new BlockPos(3000, 0, 3000), 11); }

    @GameTest(template = "empty", batch = "warehouse_turned", timeoutTicks = 400)
    public static void turnedWarehouseWorks(GameTestHelper t) { build(t, Plan.Kind.HALL, 4, 1, new BlockPos(3507, 0, 3003), 5); }

    @GameTest(template = "empty", batch = "warehouse_depot", timeoutTicks = 400)
    public static void depotWorks(GameTestHelper t) { build(t, null, 0, 2, new BlockPos(4009, 0, 3009), 3); }

    @GameTest(template = "empty", batch = "warehouse_containers", timeoutTicks = 400)
    public static void containerYardWorks(GameTestHelper t) { build(t, Plan.Kind.CONTAINERS, 4, 3, new BlockPos(3001, 0, 5005), 1); }

    @GameTest(template = "empty", batch = "warehouse_cold", timeoutTicks = 400)
    public static void coldStoreWorks(GameTestHelper t) { build(t, Plan.Kind.COLD, 4, 0, new BlockPos(3509, 0, 5010), 2); }

    @GameTest(template = "empty", batch = "warehouse_bunker", timeoutTicks = 400)
    public static void bunkerWorks(GameTestHelper t) { build(t, Plan.Kind.BUNKER, 4, 1, new BlockPos(4003, 0, 5000), 4); }

    /** @param kind null for a depot */
    private static void build(GameTestHelper t, @Nullable Plan.Kind kind, int bays, int quarters, BlockPos corner, long seed) {
        ServerLevel level = t.getLevel();
        // The world stays from one run to the next, and a building on top of itself would cut its own wires
        BlockPos origin = corner.offset(level.random.nextInt(4000) * 16, 0, 0).atY(t.absolutePos(BlockPos.ZERO).getY() + 4);
        BoundingBox box = PartPiece.box(origin, Plan.size(bays), quarters);
        List<ChunkPos> chunks = Builder.chunks(box);
        for (ChunkPos chunk : chunks) level.setChunkForced(chunk.x, chunk.z, true);
        RandomSource random = RandomSource.create(seed);
        var pieces = Warehouse.pieces(box, origin, quarters, kind == null ? Plan.of(0, random) : Plan.warehouse(kind, bays, random), random);
        Builder.build(level, chunks, pieces, origin);
        t.startSequence().thenIdle(100).thenWaitUntil(() -> Builder.awaitPeople(t, chunks)).thenExecute(() -> {
            Map<UUID, Wire> wires = new HashMap<>();
            Map<String, Integer> states = new HashMap<>();
            int containers = 0, computers = 0, locked = 0;
            for (ChunkPos at : chunks) {
                for (Wire wire : level.getChunk(at.x, at.z).getData(WireStorage.WIRES)) wires.put(wire.id(), wire);
                for (BlockEntity entity : level.getChunk(at.x, at.z).getBlockEntities().values()) {
                    // The world of the tests can still have an older building in the ground
                    if (!box.isInside(entity.getBlockPos())) continue;
                    if (entity instanceof RandomizableContainer container && container.getContainerSize() > 0) {
                        t.assertTrue(container.getLootTable() != null || !container.isEmpty(), "Nothing is in " + entity.getBlockState() + " at " + entity.getBlockPos().subtract(origin));
                        if (container.getLootTable() != null) t.assertTrue(level.getServer().reloadableRegistries().getLootTable(container.getLootTable()) != LootTable.EMPTY, "There is no " + container.getLootTable());
                        containers++;
                    }
                    if (entity instanceof Locker locker && locker.shut()) locked++;
                    if (entity instanceof ComputerMachine) computers++;
                    if (entity instanceof MachineBlockEntity machine) states.merge(entity.getBlockState().getBlock().getDescriptionId().replace("block.subvoid.", "") + ": " + machine.reading(), 1, Integer::sum);
                }
            }
            for (Wire wire : wires.values()) for (var end : List.of(wire.a(), wire.b()))
                t.assertTrue(level.getBlockEntity(Convert.pos(end.block())) instanceof MachineBlockEntity, "A wire ends in the air at " + end);
            int guards = level.getEntitiesOfClass(Guard.class, AABB.of(box).inflate(8)).size();
            LOG.info("PLACES {} {} bays: {} wires, {} containers, {} computers, {} locked, {} guards", kind, bays, wires.size(), containers, computers, locked, guards);
            new TreeMap<>(states).forEach((state, count) -> LOG.info("PLACES   {} x {}", count, state));
            t.assertTrue(wires.values().stream().anyMatch(wire -> wire.bus() == Bus.DATA), "There are no data wires");
            t.assertTrue(guards > 0, "Nobody guards it");
            t.assertTrue(states.keySet().stream().noneMatch(state -> state.contains("crystal")), "Crystals are too good for a warehouse: " + states.keySet());
            t.assertTrue(states.keySet().stream().filter(state -> state.startsWith("lithium_power_rig")).allMatch(state -> state.endsWith("sealed")), "The batteries are in use: " + states.keySet());
            t.assertTrue(states.keySet().stream().noneMatch(state -> state.contains(": 0 W of")), "Something has no power: " + states.keySet());
            t.assertTrue(containers > 5 && computers > 0, containers + " containers and " + computers + " computers");
        }).thenExecute(() -> {
            level.getEntitiesOfClass(Guard.class, AABB.of(box).inflate(30)).forEach(Guard::discard);
            for (ChunkPos chunk : chunks) level.setChunkForced(chunk.x, chunk.z, false);
        }).thenSucceed();
    }

    /** On the planet, most of the places that could have a warehouse do, and it stands on ground that is close to level. */
    @GameTest(template = "empty")
    public static void warehousesStandOnLevelGround(GameTestHelper t) {
        var registries = t.getLevel().registryAccess();
        var generator = (NoiseBasedChunkGenerator) registries.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).createWorldDimensions().get(LevelStem.OVERWORLD).orElseThrow().generator();
        RandomState random = RandomState.create(generator.generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), 1);
        LevelHeightAccessor whole = LevelHeightAccessor.create(-128, 448);
        Structure warehouse = registries.registryOrThrow(Registries.STRUCTURE).getOrThrow(WAREHOUSE);
        Land land = Terrain.of(generator, random);
        t.assertTrue(land != null, "This is not the planet");
        List<ChunkPos> chunks = warehouses(t, generator, random, whole, BUILDINGS);
        int stands = 0, depots = 0;
        List<Integer> uneven = new ArrayList<>();
        List<String> where = new ArrayList<>();
        long spent = 0;
        for (ChunkPos chunk : chunks) {
            long since = System.nanoTime();
            StructureStart start = warehouse.generate(registries, generator, generator.getBiomeSource(), random, t.getLevel().getServer().getStructureManager(), 1, chunk, 0, whole, warehouse.biomes()::contains);
            spent += System.nanoTime() - since;
            if (!start.isValid()) continue;
            stands++;
            BoundingBox box = start.getPieces().getFirst().getBoundingBox().inflatedBy(-GroundPiece.SLOPE);
            if (start.getPieces().size() < 9) depots++;
            // This also finds the mouths of caves, which the building closes
            int low = 1000, high = -1000;
            for (int x = box.minX(); x <= box.maxX(); x += 8) for (int z = box.minZ(); z <= box.maxZ(); z += 8) {
                int ground = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, whole, random);
                low = Math.min(low, ground);
                high = Math.max(high, ground);
            }
            uneven.add(high - low);
            if (Math.abs(box.getCenter().getX()) < 1200 && Math.abs(box.getCenter().getZ()) < 1200) where.add(box.getCenter().getX() + "," + box.getCenter().getZ() + " (" + ((PartPiece) start.getPieces().get(start.getPieces().size() - 3)).part() + ", " + box.getXSpan() + "x" + box.getZSpan() + ", rises " + (high - low) + ")");
        }
        uneven.sort(null);
        LOG.info("PLACES {} of {} places have a building, {} of them depots, in {} ms. The ground rises {}. Near the middle: {}", stands, chunks.size(), depots, spent / 1_000_000, uneven, where);
        t.assertValueEqual(stands, BUILDINGS, "warehouses that stand where they are planned");
        t.assertTrue(uneven.get(uneven.size() / 2) <= 5, "The ground rises " + uneven);
        t.succeed();
    }

    /** Chunks that warehouses start in, closest to the middle first. */
    private static List<ChunkPos> warehouses(GameTestHelper t, NoiseBasedChunkGenerator generator, RandomState random, LevelHeightAccessor size, int count) {
        Atlas atlas = Atlas.of(t.getLevel().registryAccess(), generator, generator.getBiomeSource(), random, t.getLevel().getServer().getStructureManager(), 1, size);
        List<ChunkPos> found = List.of();
        for (int reach = 1000; found.size() < count && reach < 20_000; reach *= 2)
            found = atlas.groupsNear(BlockPos.ZERO, reach).stream().flatMap(group -> group.sites().stream()).filter(site -> site.kind().equals("warehouse")).map(Atlas.Site::chunk)
                    .sorted(Comparator.comparingInt(chunk -> chunk.x * chunk.x + chunk.z * chunk.z)).limit(count).toList();
        return found;
    }

    /** What people see from far away is the building that they find there. */
    @GameTest(template = "empty")
    public static void outlinesAreThoseOfTheRealBuildings(GameTestHelper t) {
        var registries = t.getLevel().registryAccess();
        var generator = (NoiseBasedChunkGenerator) registries.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).createWorldDimensions().get(LevelStem.OVERWORLD).orElseThrow().generator();
        RandomState random = RandomState.create(generator.generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), 1);
        LevelHeightAccessor whole = LevelHeightAccessor.create(-128, 448);
        Structure warehouse = registries.registryOrThrow(Registries.STRUCTURE).getOrThrow(WAREHOUSE);
        for (ChunkPos chunk : warehouses(t, generator, random, whole, 3)) {
            List<Map<BlockPos, String>> seen = new ArrayList<>();
            for (boolean real : new boolean[] {true, false}) {
                Map<BlockPos, String> blocks = new HashMap<>();
                Runnable plan = () -> Outline.draw(warehouse.generate(registries, generator, generator.getBiomeSource(), random, t.getLevel().getServer().getStructureManager(), 1, chunk, 0, whole, warehouse.biomes()::contains).getPieces(), new Outline.Drawer() {
                    @Override public void ground(BoundingBox building, int floor, boolean gravel, int slope, double steepness) { blocks.put(building.getCenter().atY(floor), building.toString()); }

                    @Override public void block(BlockPos pos, BlockState state) { blocks.put(pos.immutable(), state.toString()); }
                });
                if (real) plan.run();
                else Outline.plan(plan);
                seen.add(blocks);
            }
            t.assertTrue(seen.getFirst().equals(seen.getLast()), "The building at " + chunk + " looks different from far away");
            t.assertFalse(seen.getFirst().isEmpty(), "There is no building at " + chunk);
        }
        t.succeed();
    }
}
