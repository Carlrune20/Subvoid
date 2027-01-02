package subvoid.mod.places;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import subvoid.api.BlockKey;
import subvoid.api.Wire;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Content;
import subvoid.mod.content.Directory;
import subvoid.mod.content.Locker;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Structures;
import subvoid.mod.content.Transformer;
import subvoid.mod.guard.Guard;
import subvoid.mod.wiring.WireStorage;
import subvoid.sim.net.Net;
import subvoid.sim.shell.Disk;

/** All kinds of {@link Compound}. They stand far away from the usual place of a test, like the warehouses in {@link PlaceTests}. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class CompoundTests {
    private static final Logger LOG = LoggerFactory.getLogger(CompoundTests.class);
    private static final int SEEDS = 12, PLANS = 300;
    /** Ticks until all computers sent a report, and the collected ones are in a file. */
    private static final int REPORTS = 3000;
    /** Ticks until the reactor makes power again after people come back. */
    private static final int BACK = 1200;
    /** Ticks that the dynamos need to fill half of the empty transformers. */
    private static final int DRAWN = 120;
    /** How far the floor of a car is under its pulley on the upper floor. */
    private static final int LIFTED = 5;

    private CompoundTests() {}

    /** Whatever pieces a compound has, power and data get from each to the next. */
    @GameTest(template = "empty", timeoutTicks = 2000)
    public static void allCompoundsFitTogether(GameTestHelper t) {
        for (CompoundKind kind : CompoundKind.values()) {
            Set<String> used = new HashSet<>();
            for (int seed = 0; seed < SEEDS; seed++) {
                int size = kind.smallest + seed % (kind.largest - kind.smallest + 1);
                Plan plan = kind.plan(size, RandomSource.create(seed));
                int expected = 0;
                for (Plan.Joint joint : plan.joints()) {
                    Set<String> shared = new HashSet<>(Part.get(plan.spots().get(joint.a()).part()).links().keySet());
                    shared.retainAll(Part.get(plan.spots().get(joint.b()).part()).links().keySet());
                    if (joint.below()) {
                        t.assertTrue(plan.spots().get(joint.b()).part().contains("/lamp_"), "A router leads to " + plan.spots().get(joint.b()));
                        if (Part.get(plan.spots().get(joint.a()).part()).links().containsKey(Part.BELOW)) expected++;
                        continue;
                    }
                    if (joint.apart()) shared.remove(Part.POWER);
                    // A hall has its own batteries
                    t.assertTrue(joint.apart() || shared.contains(Part.POWER) || plan.spots().get(joint.b()).part().endsWith("_deep/hall"), "No power from " + plan.spots().get(joint.a()) + " to " + plan.spots().get(joint.b()));
                    expected += shared.size();
                }
                t.assertValueEqual(Joiner.join(plan, RandomSource.create(seed)).size(), expected, "wires in the compound " + plan.spots());
                String settings = plan.spots().stream().flatMap(spot -> Part.get(spot.part()).blocks().stream()).filter(block -> block.settings() != null).map(block -> block.settings().toString()).collect(Collectors.joining());
                for (String computer : List.of(Puzzle.CAGE, Puzzle.SAFE, Puzzle.STORE, Puzzle.VAULT)) {
                    String code = "{code:" + (computer.equals(Puzzle.CAGE) ? "armory" : computer) + "}";
                    t.assertTrue(!settings.contains(code) || settings.contains(ComputerMachine.ARCHIVE + ":\"" + computer), "No computer knows " + code + " in " + plan.spots());
                    boolean paper = plan.spots().stream().flatMap(spot -> Part.get(spot.part()).loot().stream()).anyMatch(mark -> mark.name().equals(Puzzle.NOTE + computer));
                    // The password for these is in the files of another computer
                    boolean files = computer.equals(Puzzle.SAFE) || computer.equals(Puzzle.VAULT);
                    t.assertTrue(!settings.contains(code) || paper || kind.strength == Puzzle.EASIEST || files && settings.contains(ComputerMachine.ARCHIVE + ":\"" + Puzzle.CAGE), "No paper has the password for " + code + " in " + plan.spots());
                }
                for (Plan.Spot spot : plan.spots()) {
                    used.add(spot.part());
                    BoundingBox box = PartPiece.box(Convert.pos(spot.at()), Part.get(spot.part()).size(), spot.quarters());
                    t.assertTrue(spot.at().y() < 0 || box.minX() >= 0 && box.minZ() >= 0 && box.maxX() < plan.size().x() && box.maxZ() < plan.size().z(), spot + " stands out of the compound");
                }
                Set<String> names = new HashSet<>();
                for (Plan.Spot spot : plan.spots()) for (Part.Placed block : Part.get(spot.part()).blocks()) {
                    if (!(block.state().getBlock() instanceof MachineBlock) || block.settings() == null || !block.settings().contains(ComputerMachine.ARCHIVE)) continue;
                    String name = new Story(0, 1, Home.alone(0, "base"), Deep.level(spot), 0).fill(block.settings().getString(MachineBlockEntity.NAME));
                    t.assertTrue(name.matches(Disk.NAME) && names.add(name), "Two computers have the name " + name + ", or it is not a name, in " + plan.spots());
                }
                Set<BlockKey> walked = walked(plan);
                for (Plan.Spot spot : plan.spots()) {
                    if (!Deep.under(spot.part())) continue;
                    for (Part.Mark guard : Part.get(spot.part()).spawns()) t.assertTrue(walked.contains(spot.in(guard.at())), "Nobody can walk to " + guard + " in " + spot + ", seed " + seed + " of " + kind);
                }
            }
            LOG.info("PLACES {} uses {} pieces: {}", kind.getSerializedName(), used.size(), used.stream().sorted().toList());
        }
        t.succeed();
    }

    /** The levels under a place find room, whatever comes out. */
    @GameTest(template = "empty", timeoutTicks = 2000)
    public static void deepLevelsAlwaysFit(GameTestHelper t) {
        for (CompoundKind kind : List.of(CompoundKind.BASE, CompoundKind.PLANT, CompoundKind.LAB)) for (int size = kind.smallest; size <= kind.largest; size++) {
            int fewest = Integer.MAX_VALUE, most = 0;
            for (int seed = 0; seed < PLANS; seed++) {
                Plan plan = kind.plan(size, RandomSource.create(seed));
                Set<BlockKey> taken = new HashSet<>();
                for (Plan.Spot spot : plan.spots()) t.assertTrue(taken.add(new BlockKey(spot.at().x() * 4 + spot.quarters(), spot.at().y(), spot.at().z())), "Two pieces are at " + spot);
                // Later pieces replace earlier ones, so what closes a doorway has to come after its room, and no lamp may stand in a blast door
                List<BoundingBox> boxes = plan.spots().stream().map(spot -> PartPiece.box(Convert.pos(spot.at()), Part.get(spot.part()).size(), spot.quarters())).toList();
                for (int i = 0; i < boxes.size(); i++) if (plan.spots().get(i).part().contains("/plug_"))
                    for (int j = i + 1; j < boxes.size(); j++) t.assertFalse(boxes.get(i).intersects(boxes.get(j)), plan.spots().get(j) + " opens " + plan.spots().get(i));
                for (int i = 0; i < boxes.size(); i++) if (plan.spots().get(i).part().contains("/gate_"))
                    for (int j = i + 1; j < boxes.size(); j++) t.assertFalse(boxes.get(i).intersects(boxes.get(j)) && Stream.of("/lamp_", "/alcove_", "/square_", "/gate_").anyMatch(plan.spots().get(j).part()::contains), plan.spots().get(j) + " is in " + plan.spots().get(i));
                int rooms = (int) plan.spots().stream().filter(spot -> Deep.under(spot.part()) && Part.get(spot.part()).size().x() > 1 && !Passage.is(spot.part()) && Stream.of("/lamp_", "/plug_", "/door", "/alcove_", "/square_", "/gate_").noneMatch(spot.part()::contains)).count();
                fewest = Math.min(fewest, rooms);
                most = Math.max(most, rooms);
            }
            LOG.info("PLACES {} with {} columns has {} to {} rooms under it", kind.getSerializedName(), size, fewest, most);
            t.assertTrue(fewest > 0, "Nothing is under it");
        }
        t.succeed();
    }

    /** Everywhere under the ground that one can walk to from the way down, and nothing if there is none. Every door counts as open. */
    private static Set<BlockKey> walked(Plan plan) {
        Plan.Spot descent = plan.spots().stream().filter(spot -> spot.part().endsWith("/" + Deep.DESCENT)).findFirst().orElse(null);
        if (descent == null) return Set.of();
        Set<BlockKey> full = new HashSet<>();
        for (Plan.Spot spot : plan.spots()) {
            if (spot.at().y() >= 0) continue;
            // Blast doors and sliding ones are welded
            boolean moves = spot.part().contains("/door_") || spot.part().contains("/gate_");
            for (Part.Placed block : Part.get(spot.part()).blocks()) {
                if (moves && Part.get(spot.part()).welds().stream().anyMatch(weld -> weld.contains(block.at())) || block.state().getBlock() instanceof Structures.ContainerDoor || block.state().is(Content.DOOR_PANEL.get()) || block.state().getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) full.remove(spot.in(block.at()));
                else full.add(spot.in(block.at()));
            }
        }
        BlockKey start = Part.get(descent.part()).spawns().stream().map(mark -> descent.in(mark.at())).min(Comparator.comparingInt(BlockKey::y)).orElseThrow();
        Set<BlockKey> seen = new HashSet<>(Set.of(start));
        Deque<BlockKey> next = new ArrayDeque<>(seen);
        while (!next.isEmpty()) {
            BlockKey at = next.remove();
            for (int side = 0; side < 4; side++) for (int up = -1; up <= 1; up++) {
                BlockKey to = new BlockKey(at.x() + (side == 0 ? 1 : side == 1 ? -1 : 0), at.y() + up, at.z() + (side == 2 ? 1 : side == 3 ? -1 : 0));
                boolean fits = !full.contains(to) && !full.contains(new BlockKey(to.x(), to.y() + 1, to.z())), stands = full.contains(new BlockKey(to.x(), to.y() - 1, to.z()));
                if (fits && stands && seen.add(to)) next.add(to);
            }
        }
        return seen;
    }

    /** The shape of every block turns with its building. Otherwise what stands beside it, like a wire in the channel of a beam, would be in its way. */
    @GameTest(template = "empty")
    public static void allBlocksTurn(GameTestHelper t) {
        Set<String> stuck = new TreeSet<>();
        BuiltInRegistries.BLOCK.stream().filter(block -> BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(Subvoid.ID)).flatMap(block -> block.getStateDefinition().getPossibleStates().stream()).forEach(state -> {
            VoxelShape before = state.getShape(t.getLevel(), BlockPos.ZERO), after = state.rotate(t.getLevel(), BlockPos.ZERO, Rotation.CLOCKWISE_90).getShape(t.getLevel(), BlockPos.ZERO);
            VoxelShape turned = before.toAabbs().stream().map(box -> Shapes.box(1 - box.maxZ, box.minY, box.minX, 1 - box.minZ, box.maxY, box.maxX)).reduce(Shapes.empty(), Shapes::or);
            if (Shapes.joinIsNotEmpty(turned, after, BooleanOp.NOT_SAME)) stuck.add(state.toString());
        });
        t.assertTrue(stuck.isEmpty(), "These do not turn: " + stuck);
        t.succeed();
    }

    /** A dish finds all computers of a place that nobody visited, and each level has one router. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void surveyFindsWholePlaces(GameTestHelper t) {
        for (CompoundKind kind : List.of(CompoundKind.BASE, CompoundKind.PLANT, CompoundKind.LAB)) {
            RandomSource random = RandomSource.create(41);
            Plan plan = kind.plan(kind.largest, random);
            BlockPos origin = new BlockPos(3000, 64, 30000);
            var pieces = Warehouse.pieces(PartPiece.box(origin, plan.size(), 0), origin, 0, plan, random);
            Directory directory = new Directory();
            Survey.note(t.getLevel(), directory, pieces);
            List<BlockPos> dishes = new ArrayList<>(), computers = new ArrayList<>();
            for (var piece : pieces) if (piece instanceof PartPiece part) part.machines(t.getLevel(), (pos, state, settings, level) -> {
                if (state.is(Content.DISH.get())) dishes.add(pos);
                if (Directory.computer(state) && !settings.getString(MachineBlockEntity.NAME).isEmpty()) computers.add(pos);
            });
            t.assertValueEqual(dishes.size(), 1, "dishes of " + kind);
            List<Net.Route> nets = directory.behind(dishes.getFirst());
            int levels = 1 + plan.spots().stream().mapToInt(Deep::level).max().orElseThrow();
            t.assertValueEqual(nets.size(), levels, "routers of " + kind);
            t.assertValueEqual((int) nets.stream().map(Net.Route::net).distinct().count(), levels, "subnets of " + kind);
            for (BlockPos pos : computers) t.assertTrue(directory.knows(pos), "The computer at " + pos.subtract(origin) + " of " + kind + " was not found");
        }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "outpost", timeoutTicks = 400)
    public static void outpostWorks(GameTestHelper t) { build(t, CompoundKind.OUTPOST, 1, new BlockPos(3000, 0, 9000), 21); }

    @GameTest(template = "empty", batch = "base", timeoutTicks = 1200)
    public static void baseWorks(GameTestHelper t) { build(t, CompoundKind.BASE, 0, new BlockPos(3000, 0, 12000), 22); }

    @GameTest(template = "empty", batch = "station", timeoutTicks = 400)
    public static void stationWorks(GameTestHelper t) { build(t, CompoundKind.STATION, 3, new BlockPos(3000, 0, 15000), 23); }

    @GameTest(template = "empty", batch = "plant", timeoutTicks = 9000)
    public static void plantWorks(GameTestHelper t) { build(t, CompoundKind.PLANT, 2, new BlockPos(3000, 0, 18000), 24); }

    @GameTest(template = "empty", batch = "lab", timeoutTicks = 1200)
    public static void labWorks(GameTestHelper t) { build(t, CompoundKind.LAB, 1, new BlockPos(3000, 0, 21000), 25); }

    @GameTest(template = "empty", batch = "airfield", timeoutTicks = 400)
    public static void airfieldWorks(GameTestHelper t) { build(t, CompoundKind.AIRFIELD, 3, new BlockPos(3000, 0, 24000), 26); }

    /** @param seed another one than any other test has. Wires get their ids from it, and two with the same id cannot be loaded at once */
    private static void build(GameTestHelper t, CompoundKind kind, int quarters, BlockPos corner, long seed) {
        ServerLevel level = t.getLevel();
        // A building on top of another one would cut its wires
        BlockPos ground = corner.offset(level.random.nextInt(4000) * 16, 0, 0).atY(t.absolutePos(BlockPos.ZERO).getY() + 4);
        RandomSource random = RandomSource.create(seed);
        Plan plan = kind.plan(kind.largest, random);
        // There is little under the ground in the world of the tests, so whatever goes down starts higher
        BlockPos origin = ground.above(-plan.spots().stream().mapToInt(spot -> spot.at().y()).min().orElseThrow());
        BoundingBox box = PartPiece.box(origin, kind.size(kind.largest), quarters);
        var pieces = Warehouse.pieces(box, origin, quarters, plan, random);
        // The first one is the ground, which reaches as far as all others
        BoundingBox whole = pieces.getFirst().getBoundingBox();
        List<ChunkPos> chunks = ChunkPos.rangeClosed(new ChunkPos(whole.minX() >> 4, whole.minZ() >> 4), new ChunkPos(whole.maxX() >> 4, whole.maxZ() >> 4)).toList();
        for (ChunkPos chunk : chunks) level.setChunkForced(chunk.x, chunk.z, true);
        for (ChunkPos chunk : chunks) {
            level.getChunk(chunk.x, chunk.z);
            BoundingBox reach = new BoundingBox(chunk.getMinBlockX(), level.getMinBuildHeight(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxBuildHeight() - 1, chunk.getMaxBlockZ());
            for (var piece : pieces) if (piece.getBoundingBox().intersects(reach)) piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), level.random, reach, chunk, origin);
        }
        t.startSequence().thenIdle(100).thenWaitUntil(() -> Builder.awaitPeople(t, chunks)).thenExecute(() -> {
            Map<UUID, Wire> wires = new HashMap<>();
            Map<String, Integer> states = new TreeMap<>(), loot = new TreeMap<>();
            Set<String> dark = new HashSet<>();
            int computers = 0, locked = 0;
            for (ChunkPos at : chunks) {
                for (Wire wire : level.getChunk(at.x, at.z).getData(WireStorage.WIRES)) wires.put(wire.id(), wire);
                for (BlockEntity entity : level.getChunk(at.x, at.z).getBlockEntities().values()) {
                    if (!whole.isInside(entity.getBlockPos())) continue;
                    if (entity instanceof RandomizableContainer container && container.getLootTable() != null) {
                        t.assertTrue(level.getServer().reloadableRegistries().getLootTable(container.getLootTable()) != LootTable.EMPTY, "There is no " + container.getLootTable());
                        loot.merge(container.getLootTable().location().getPath().replace("places/", ""), 1, Integer::sum);
                    }
                    if (entity instanceof Locker locker && locker.shut()) locked++;
                    if (entity instanceof ComputerMachine) computers++;
                    if (entity instanceof MachineBlockEntity machine) {
                        String name = entity.getBlockState().getBlock().getDescriptionId().replace("block.subvoid.", "") + ": " + machine.reading();
                        states.merge(name, 1, Integer::sum);
                        if (name.contains(": 0 W of")) dark.add(name + " at " + entity.getBlockPos().subtract(origin).toShortString());
                    }
                }
            }
            List<String> torn = new ArrayList<>();
            for (Wire wire : wires.values()) for (var end : List.of(wire.a(), wire.b())) {
                if (level.getBlockEntity(Convert.pos(end.block())) instanceof MachineBlockEntity) continue;
                torn.add(wire.type() + " from " + Stream.of(wire.a(), wire.b()).filter(other -> !other.port().isEmpty()).map(other -> Convert.pos(other.block()).subtract(origin).toShortString() + " " + other.port()).toList() + " to " + Convert.pos(end.block()).subtract(origin).toShortString() + " where " + level.getBlockState(Convert.pos(end.block())) + " is");
            }
            t.assertTrue(torn.isEmpty(), "Wires end in the air: " + torn);
            int guards = level.getEntitiesOfClass(Guard.class, AABB.of(whole)).size();
            LOG.info("PLACES {}: {} wires, {} computers, {} locked, {} guards, loot {}", kind.getSerializedName(), wires.size(), computers, locked, guards, loot);
            states.forEach((state, count) -> LOG.info("PLACES   {} x {}", count, state));
            t.assertTrue(dark.isEmpty(), "Something has no power: " + dark);
            t.assertTrue(guards > 0, "Nobody guards it");
            t.assertTrue(states.keySet().stream().noneMatch(state -> state.contains("crystal")), "Crystals power it: " + states.keySet());
            t.assertTrue(states.keySet().stream().filter(state -> state.startsWith("lithium_power_rig")).allMatch(state -> state.endsWith("sealed")), "The batteries are in use: " + states.keySet());
            // Someone calls each lift to its upper floor, and stands in front of each door that opens by itself
            if (kind == CompoundKind.PLANT || !kind.deep()) return;
            List<MachineBlockEntity> machines = machines(level, chunks);
            t.assertTrue(only(machines, Content.ELEVATOR_PULLEY.get()).count() > 0 && only(machines, Content.DOOR_DRIVE.get()).count() > 0, "Nothing moves here");
            // Guards on patrol take the lifts too, and would send them elsewhere
            level.getEntitiesOfClass(Guard.class, AABB.of(whole).inflate(30)).forEach(Guard::discard);
            panels(machines, true).forEach(MachineBlockEntity::use);
            for (MachineBlockEntity shift : only(machines, Content.GEARSHIFT.get()).filter(shift -> only(machines, Content.DOOR_DRIVE.get()).anyMatch(door -> door.getBlockPos().distManhattan(shift.getBlockPos()) == 1)).toList()) {
                Pig pig = EntityType.PIG.create(level);
                pig.setNoAi(true);
                pig.moveTo(Vec3.atBottomCenterOf(shift.getBlockPos().below(2)));
                level.addFreshEntity(pig);
            }
        }).thenWaitUntil(() -> {
            if (kind == CompoundKind.PLANT || !kind.deep()) return;
            List<MachineBlockEntity> machines = machines(level, chunks);
            t.assertTrue(only(machines, Content.DOOR_DRIVE.get()).allMatch(door -> door.reading().startsWith("open")), "Doors stay shut: " + readings(machines, Content.DOOR_DRIVE.get()));
            t.assertTrue(only(machines, Content.ELEVATOR_PULLEY.get()).allMatch(lift -> lift.reading().startsWith("at height " + (lift.getBlockPos().getY() - LIFTED))), "Lifts stay down: " + readings(machines, Content.ELEVATOR_PULLEY.get()));
        }).thenExecute(() -> {
            if (kind == CompoundKind.PLANT || !kind.deep()) return;
            level.getEntitiesOfClass(Pig.class, AABB.of(whole)).forEach(Pig::discard);
            // The same panel again sends it on
            panels(machines(level, chunks), true).forEach(MachineBlockEntity::use);
        }).thenWaitUntil(() -> {
            if (kind == CompoundKind.PLANT || !kind.deep()) return;
            List<MachineBlockEntity> machines = machines(level, chunks);
            t.assertTrue(only(machines, Content.DOOR_DRIVE.get()).allMatch(door -> door.reading().startsWith("closed")), "Doors stay open: " + readings(machines, Content.DOOR_DRIVE.get()));
            t.assertTrue(only(machines, Content.ELEVATOR_PULLEY.get()).allMatch(lift -> lift.reading().startsWith("at height " + (lift.getBlockPos().getY() - LIFTED - Deep.LEVEL))), "Lifts stay up: " + readings(machines, Content.ELEVATOR_PULLEY.get()));
        }).thenIdle(kind == CompoundKind.PLANT ? REPORTS : 0).thenExecute(() -> {
            if (kind != CompoundKind.PLANT) return;
            // By now the computers of each level sent something to the one that collects reports
            Map<String, Long> reports = new TreeMap<>();
            for (ChunkPos at : chunks) for (BlockEntity entity : level.getChunk(at.x, at.z).getBlockEntities().values()) {
                if (!(entity instanceof ComputerMachine computer) || !computer.address().startsWith(Desk.GATE)) continue;
                String text = computer.disks().getFirst().contents().getOrDefault("home/reports", "");
                LOG.info("PLACES {} has {}", computer.address(), text.replace("\n", " | "));
                reports.put(computer.address(), text.lines().filter(line -> line.contains(" letters")).count());
            }
            t.assertTrue(reports.size() == 4 && reports.values().stream().allMatch(count -> count > 0), "Computers do not talk: " + reports);
            // The routers gave each computer an address, and the dish on the roof knows the way to all levels
            Directory directory = Directory.of(level);
            List<String> lost = new ArrayList<>();
            List<Net.Route> nets = List.of();
            for (var piece : pieces) if (piece instanceof PartPiece part) for (Part.Placed block : Part.get(part.part()).blocks()) {
                if (!block.state().is(Content.DISH.get())) continue;
                nets = directory.behind(part.world(block.at()));
            }
            // Some desks in the offices have a computer that nobody plugged in
            Set<BlockPos> wired = new HashSet<>();
            for (var piece : pieces) if (piece instanceof PartPiece part) for (Wire wire : Part.get(part.part()).wires()) for (BlockKey end : List.of(wire.a().block(), wire.b().block())) wired.add(part.world(end));
            for (ChunkPos at : chunks) for (BlockEntity entity : level.getChunk(at.x, at.z).getBlockEntities().values()) {
                if (wired.contains(entity.getBlockPos()) && entity instanceof ComputerMachine computer && Directory.computer(entity.getBlockState()) && computer.address().matches(Disk.NAME) && !directory.knows(entity.getBlockPos())) lost.add(computer.address());
            }
            LOG.info("PLACES the dish knows {}, and without an address are {}", nets, lost);
            t.assertTrue(lost.isEmpty(), "Computers without an address: " + lost);
            t.assertValueEqual(nets.size(), 1 + plan.spots().stream().mapToInt(Deep::level).max().orElseThrow(), "networks behind the dish");
            checkReactor(t, machines(level, chunks));
            // The other sites of a group would take all that its transformers hold
            only(machines(level, chunks), Content.TRANSFORMER.get()).forEach(transformer -> ((Transformer) transformer).stored(0));
        }).thenIdle(kind == CompoundKind.PLANT ? DRAWN : 0).thenExecute(() -> {
            if (kind != CompoundKind.PLANT) return;
            List<Integer> watts = readings(machines(level, chunks), Content.DYNAMO.get()).stream().map(reading -> Integer.parseInt(reading.substring(0, reading.indexOf(' ')).replace(",", ""))).sorted().toList();
            LOG.info("PLACES the plant makes {} W", watts);
            t.assertTrue(watts.stream().mapToInt(each -> each).sum() >= 60_000, "The plant is too weak: " + watts);
            // People go away and come back
            for (ChunkPos chunk : chunks) level.setChunkForced(chunk.x, chunk.z, false);
        }).thenWaitUntil(() -> {
            if (kind != CompoundKind.PLANT) return;
            List<String> there = chunks.stream().filter(chunk -> level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null).map(chunk -> chunk.getMinBlockX() - origin.getX() + " " + (chunk.getMinBlockZ() - origin.getZ())).toList();
            t.assertTrue(there.isEmpty(), "Still loaded: " + there);
        }).thenExecute(() -> {
            if (kind != CompoundKind.PLANT) return;
            for (ChunkPos chunk : chunks) level.setChunkForced(chunk.x, chunk.z, true);
        }).thenIdle(kind == CompoundKind.PLANT ? BACK : 0).thenExecute(() -> {
            if (kind != CompoundKind.PLANT) return;
            checkReactor(t, machines(level, chunks));
            watch(machines(level, chunks)).act(ComputerMachine.Action.TYPE, "echo 0 > /dev/pump_a; echo 0 > /dev/pump_b");
        }).thenWaitUntil(() -> {
            if (kind == CompoundKind.PLANT) checkStop(t, machines(level, chunks));
        }).thenExecute(() -> {
            level.getEntitiesOfClass(Guard.class, AABB.of(whole).inflate(30)).forEach(Guard::discard);
            for (ChunkPos chunk : chunks) level.setChunkForced(chunk.x, chunk.z, false);
        }).thenSucceed();
    }

    private static List<MachineBlockEntity> machines(ServerLevel level, List<ChunkPos> chunks) {
        return chunks.stream().flatMap(at -> level.getChunk(at.x, at.z).getBlockEntities().values().stream()).filter(MachineBlockEntity.class::isInstance).map(MachineBlockEntity.class::cast).toList();
    }

    private static Stream<MachineBlockEntity> only(List<MachineBlockEntity> machines, Block block) { return machines.stream().filter(machine -> machine.getBlockState().is(block)); }

    /** The call panels on the upper or on the lower floor of all lifts. */
    private static Stream<MachineBlockEntity> panels(List<MachineBlockEntity> machines, boolean upper) {
        return only(machines, Content.CALL_PANEL.get()).filter(panel -> only(machines, Content.ELEVATOR_PULLEY.get()).anyMatch(lift -> lift.getBlockPos().closerThan(panel.getBlockPos(), Deep.LEVEL / 2 + 1) == upper));
    }

    private static List<String> readings(List<MachineBlockEntity> machines, MachineBlock block) { return machines.stream().filter(machine -> machine.getBlockState().is(block)).map(MachineBlockEntity::reading).toList(); }

    private static ComputerMachine watch(List<MachineBlockEntity> machines) {
        return machines.stream().filter(ComputerMachine.class::isInstance).map(ComputerMachine.class::cast).filter(computer -> computer.address().startsWith("reactor-")).findFirst().orElseThrow();
    }

    /** It has run since the place was made, makes power, and its computer has the numbers. Nobody touched it. */
    private static void checkReactor(GameTestHelper t, List<MachineBlockEntity> machines) {
        List<String> core = readings(machines, Content.VESSEL_OUTLET.get()), rods = readings(machines, Content.ROD_DRIVE.get()), dynamos = readings(machines, Content.DYNAMO.get());
        String status = watch(machines).disks().getFirst().contents().getOrDefault("home/status", "");
        LOG.info("PLACES the reactor: {}, rods {}, dynamo {}, pumps {}, tanks {}, status {}", core, rods, dynamos, readings(machines, Content.WATER_PUMP.get()), readings(machines, Content.WATER_TANK.get()), status.replace("\n", " | "));
        // One under the ground, and two in each of the two houses
        t.assertTrue(dynamos.size() == 5 && dynamos.stream().noneMatch(dynamo -> dynamo.contains(" 0 rpm")) && dynamos.stream().filter(dynamo -> !dynamo.startsWith("0 W")).count() >= 3, "The dynamos make nothing: " + dynamos);
        // Nobody uses all of it, so the rods can be in for a moment
        t.assertTrue(status.contains("normal") && !status.contains("Power   0 W"), "Its computer does not watch it: " + status);
    }

    /** The computer lets the rods fall in when nothing cools the reactor any more. */
    private static void checkStop(GameTestHelper t, List<MachineBlockEntity> machines) {
        String status = watch(machines).disks().getFirst().contents().getOrDefault("home/status", "");
        t.assertTrue(status.contains("Rods    0 %"), "It goes on without its pumps: " + status + readings(machines, Content.VESSEL_OUTLET.get()));
    }
}
