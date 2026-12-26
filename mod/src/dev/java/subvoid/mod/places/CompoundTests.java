package subvoid.mod.places;

import java.util.ArrayList;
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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import subvoid.api.Wire;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Locker;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.guard.Guard;
import subvoid.mod.wiring.WireStorage;

/** All kinds of {@link Compound}. They stand far away from the usual place of a test, like the warehouses in {@link PlaceTests}. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class CompoundTests {
    private static final Logger LOG = LoggerFactory.getLogger(CompoundTests.class);
    private static final int SEEDS = 12;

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
                    t.assertTrue(shared.contains(Part.POWER), "No power from " + plan.spots().get(joint.a()) + " to " + plan.spots().get(joint.b()));
                    expected += shared.size();
                }
                t.assertValueEqual(Joiner.join(plan, RandomSource.create(seed)).size(), expected, "wires in the compound " + plan.spots());
                String settings = plan.spots().stream().flatMap(spot -> Part.get(spot.part()).blocks().stream()).filter(block -> block.settings() != null).map(block -> block.settings().toString()).collect(Collectors.joining());
                for (String computer : List.of(Puzzle.CAGE, Puzzle.SAFE, Puzzle.STORE, Puzzle.VAULT)) {
                    String code = "{code:" + (computer.equals(Puzzle.CAGE) ? "armory" : computer) + "}";
                    t.assertTrue(!settings.contains(code) || settings.contains(ComputerMachine.ARCHIVE + ":\"" + computer), "No computer knows " + code + " in " + plan.spots());
                    boolean paper = plan.spots().stream().flatMap(spot -> Part.get(spot.part()).loot().stream()).anyMatch(mark -> mark.name().equals(Puzzle.NOTE + computer));
                    t.assertTrue(!settings.contains(code) || paper || kind.strength == Puzzle.EASIEST || computer.equals(Puzzle.SAFE), "No paper has the password for " + code + " in " + plan.spots());
                }
                for (Plan.Spot spot : plan.spots()) {
                    used.add(spot.part());
                    BoundingBox box = PartPiece.box(Convert.pos(spot.at()), Part.get(spot.part()).size(), spot.quarters());
                    t.assertTrue(box.minX() >= 0 && box.minZ() >= 0 && box.maxX() < plan.size().x() && box.maxZ() < plan.size().z(), spot + " stands out of the compound");
                }
            }
            LOG.info("PLACES {} uses {} pieces: {}", kind.getSerializedName(), used.size(), used.stream().sorted().toList());
        }
        t.succeed();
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

    @GameTest(template = "empty", batch = "outpost", timeoutTicks = 400)
    public static void outpostWorks(GameTestHelper t) { build(t, CompoundKind.OUTPOST, 1, new BlockPos(3000, 0, 9000), 21); }

    @GameTest(template = "empty", batch = "base", timeoutTicks = 400)
    public static void baseWorks(GameTestHelper t) { build(t, CompoundKind.BASE, 0, new BlockPos(3000, 0, 12000), 22); }

    @GameTest(template = "empty", batch = "station", timeoutTicks = 400)
    public static void stationWorks(GameTestHelper t) { build(t, CompoundKind.STATION, 3, new BlockPos(3000, 0, 15000), 23); }

    @GameTest(template = "empty", batch = "plant", timeoutTicks = 400)
    public static void plantWorks(GameTestHelper t) { build(t, CompoundKind.PLANT, 2, new BlockPos(3000, 0, 18000), 24); }

    @GameTest(template = "empty", batch = "lab", timeoutTicks = 400)
    public static void labWorks(GameTestHelper t) { build(t, CompoundKind.LAB, 1, new BlockPos(3000, 0, 21000), 25); }

    @GameTest(template = "empty", batch = "airfield", timeoutTicks = 400)
    public static void airfieldWorks(GameTestHelper t) { build(t, CompoundKind.AIRFIELD, 3, new BlockPos(3000, 0, 24000), 26); }

    /** @param seed another one than any other test has. Wires get their ids from it, and two with the same id cannot be loaded at once */
    private static void build(GameTestHelper t, CompoundKind kind, int quarters, BlockPos corner, long seed) {
        ServerLevel level = t.getLevel();
        // A building on top of another one would cut its wires
        BlockPos origin = corner.offset(level.random.nextInt(4000) * 16, 0, 0).atY(t.absolutePos(BlockPos.ZERO).getY() + 4);
        BoundingBox box = PartPiece.box(origin, kind.size(kind.largest), quarters);
        List<ChunkPos> chunks = ChunkPos.rangeClosed(new ChunkPos(box.minX() - GroundPiece.SLOPE >> 4, box.minZ() - GroundPiece.SLOPE >> 4), new ChunkPos(box.maxX() + GroundPiece.SLOPE >> 4, box.maxZ() + GroundPiece.SLOPE >> 4)).toList();
        for (ChunkPos chunk : chunks) level.setChunkForced(chunk.x, chunk.z, true);
        RandomSource random = RandomSource.create(seed);
        var pieces = Warehouse.pieces(box, origin, quarters, kind.plan(kind.largest, random), random);
        for (ChunkPos chunk : chunks) {
            level.getChunk(chunk.x, chunk.z);
            BoundingBox reach = new BoundingBox(chunk.getMinBlockX(), level.getMinBuildHeight(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxBuildHeight() - 1, chunk.getMaxBlockZ());
            for (var piece : pieces) if (piece.getBoundingBox().intersects(reach)) piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), level.random, reach, chunk, origin);
        }
        t.startSequence().thenIdle(100).thenExecute(() -> {
            Map<UUID, Wire> wires = new HashMap<>();
            Map<String, Integer> states = new TreeMap<>(), loot = new TreeMap<>();
            Set<String> dark = new HashSet<>();
            int computers = 0, locked = 0;
            BoundingBox whole = new BoundingBox(box.minX(), box.minY() - GroundPiece.DEPTH, box.minZ(), box.maxX(), box.maxY(), box.maxZ());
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
                torn.add(wire.type() + " from " + Stream.of(wire.a(), wire.b()).filter(other -> !other.port().isEmpty()).map(other -> Convert.pos(other.block()).subtract(origin).toShortString() + " " + other.port()).toList());
            }
            t.assertTrue(torn.isEmpty(), "Wires end in the air: " + torn);
            int guards = level.getEntitiesOfClass(Guard.class, AABB.of(box).inflate(8)).size();
            LOG.info("PLACES {}: {} wires, {} computers, {} locked, {} guards, loot {}", kind.getSerializedName(), wires.size(), computers, locked, guards, loot);
            states.forEach((state, count) -> LOG.info("PLACES   {} x {}", count, state));
            t.assertTrue(dark.isEmpty(), "Something has no power: " + dark);
            t.assertTrue(guards > 0, "Nobody guards it");
            t.assertTrue(states.keySet().stream().noneMatch(state -> state.contains("crystal")), "Crystals power it: " + states.keySet());
            t.assertTrue(states.keySet().stream().filter(state -> state.startsWith("lithium_power_rig")).allMatch(state -> state.endsWith("sealed")), "The batteries are in use: " + states.keySet());
        }).thenExecute(() -> {
            level.getEntitiesOfClass(Guard.class, AABB.of(box).inflate(30)).forEach(Guard::discard);
            for (ChunkPos chunk : chunks) level.setChunkForced(chunk.x, chunk.z, false);
        }).thenSucceed();
    }
}
