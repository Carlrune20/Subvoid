package subvoid.mod.places;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import subvoid.api.BlockKey;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.Crank;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.guard.Guard;

/** What moves in the pieces under the ground, one piece at a time and turned each way. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class MachineryTests {
    private static final Logger LOG = LoggerFactory.getLogger(MachineryTests.class);
    private static final int APART = 48;
    private static final List<String> FOLDERS = List.of("plant_deep", "base_deep", "lab_deep");
    /** For each piece with something on a rope, how far the lowest block of that is under the pulley when it is up, and when it is down. */
    private static final Map<String, int[]> ROPES = Map.of("gate_armor", new int[] {3, 6}, "gate_steel", new int[] {3, 6}, "gate_slim_armor", new int[] {3, 6}, "gate_slim_steel", new int[] {3, 6}, "hoist", new int[] {2, 7}, "gearworks", new int[] {2, 4}, "hall", new int[] {4, 15}, "turbine", new int[] {3, 9});

    private MachineryTests() {}

    private record Stand(String part, BlockPos origin, int quarters) {
        BlockPos at(int x, int y, int z) { return Convert.pos(new BlockKey(x, y, z).turned(quarters).plus(Convert.key(origin))); }

        MachineBlockEntity machine(GameTestHelper t, int x, int y, int z) {
            if (t.getLevel().getBlockEntity(at(x, y, z)) instanceof MachineBlockEntity machine) return machine;
            throw new IllegalStateException("No machine at " + x + " " + y + " " + z + " of " + this);
        }

        List<MachineBlockEntity> machines(ServerLevel level, Block block) {
            return Part.get(part).states().keySet().stream().map(at -> level.getBlockEntity(at(at.x(), at.y(), at.z()))).filter(MachineBlockEntity.class::isInstance).map(MachineBlockEntity.class::cast).filter(machine -> machine.getBlockState().is(block)).toList();
        }
    }

    /** All pieces that this is about, in a row far away from everything else. */
    private static List<Stand> stands(GameTestHelper t, int z, Predicate<String> which) {
        ServerLevel level = t.getLevel();
        List<Stand> stands = new ArrayList<>();
        int y = t.absolutePos(BlockPos.ZERO).getY() + 4;
        for (String folder : FOLDERS) for (String name : List.of("door_armor_left", "door_armor_right", "door_glass_left", "door_glass_right", "door_steel_left", "door_steel_right", "door_shutter_left", "door_shutter_right", "gate_armor", "gate_steel", "gate_slim_armor", "gate_slim_steel", "hoist", "gearworks", "cage", "lift", "fans"))
            if (which.test(name)) stands.add(new Stand(folder + "/" + name, new BlockPos(40000 + APART * stands.size(), y, z), stands.size() % 4));
        // Only the power plant has cranes
        for (String crane : List.of("plant_deep/hall", "plant/turbine")) if (which.test(crane.substring(crane.indexOf('/') + 1))) stands.add(new Stand(crane, new BlockPos(40000 + APART * stands.size(), y, z), stands.size() % 4));
        for (Stand stand : stands) {
            PartPiece piece = new PartPiece(stand.part, stand.origin, stand.quarters, 0, 9000 + z + stands.indexOf(stand), 3, 1, 0, Atlas.NOWHERE);
            BoundingBox box = piece.getBoundingBox();
            List<ChunkPos> chunks = chunks(stand);
            for (ChunkPos chunk : chunks) level.setChunkForced(chunk.x, chunk.z, true);
            // Someone has to stand somewhere
            BlockPos.betweenClosed(box.minX() - 2, box.minY() - 1, box.minZ() - 2, box.maxX() + 2, box.minY() - 1, box.maxZ() + 2).forEach(at -> level.setBlock(at, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS));
            Builder.build(level, chunks, List.of(piece), stand.origin);
        }
        return stands;
    }

    private static List<ChunkPos> chunks(Stand stand) { return Builder.chunks(PartPiece.box(stand.origin, Part.get(stand.part).size(), stand.quarters)); }

    private static List<Guard> guards(GameTestHelper t, Stand stand) { return t.getLevel().getEntitiesOfClass(Guard.class, AABB.of(PartPiece.box(stand.origin, Part.get(stand.part).size(), stand.quarters)).inflate(4)); }

    private static void clear(GameTestHelper t, List<Stand> stands) {
        for (Stand stand : stands) {
            guards(t, stand).forEach(Guard::discard);
            for (ChunkPos chunk : chunks(stand)) t.getLevel().setChunkForced(chunk.x, chunk.z, false);
        }
    }

    private static void check(GameTestHelper t, List<Stand> stands, Block block, String want, BiPredicate<Stand, MachineBlockEntity> right) {
        List<String> wrong = new ArrayList<>();
        for (Stand stand : stands) {
            List<MachineBlockEntity> machines = stand.machines(t.getLevel(), block);
            if (machines.isEmpty()) wrong.add(stand.part + " has none");
            for (MachineBlockEntity machine : machines) if (!right.test(stand, machine)) wrong.add(stand.part + " turned " + stand.quarters + " at " + (machine.getBlockPos().getY() - stand.origin.getY()) + ": " + machine.reading());
        }
        t.assertTrue(wrong.isEmpty(), "Not " + want + ": " + wrong);
    }

    private static boolean hangs(Stand stand, MachineBlockEntity pulley, boolean up) {
        int under = ROPES.get(stand.part.substring(stand.part.indexOf('/') + 1))[up ? 0 : 1];
        return pulley.reading().startsWith("at height " + (pulley.getBlockPos().getY() - under) + ",");
    }

    /** Sliding doors open for whoever comes from either side, and close again. */
    @GameTest(template = "empty", batch = "machinery_doors", timeoutTicks = 1600)
    public static void slidingDoorsOpen(GameTestHelper t) {
        List<Stand> stands = stands(t, 40000, name -> name.startsWith("door_"));
        List<Pig> pigs = new ArrayList<>();
        t.startSequence().thenIdle(60).thenExecute(() -> check(t, stands, Content.DOOR_DRIVE.get(), "closed", (stand, door) -> door.reading().startsWith("closed"))).thenExecute(() -> {
            for (Stand stand : stands) {
                Pig pig = EntityType.PIG.create(t.getLevel());
                pig.setNoAi(true);
                // In front of the wall for some, and in the room for the others
                pig.moveTo(Vec3.atBottomCenterOf(stand.at(stand.part.endsWith("left") ? 0 : 2, 0, stands.indexOf(stand) / 2 % 2 == 0 ? -1 : 3)));
                t.getLevel().addFreshEntity(pig);
                pigs.add(pig);
            }
        }).thenWaitUntil(() -> check(t, stands, Content.DOOR_DRIVE.get(), "open", (stand, door) -> door.reading().startsWith("open"))).thenExecute(() -> {
            for (Stand stand : stands) for (int x = 0; x < 2; x++) for (int y = 0; y < 2; y++) {
                BlockPos way = stand.at(x + (stand.part.endsWith("left") ? 0 : 2), y, 1);
                t.assertTrue(t.getLevel().getBlockState(way).isAir(), "The way through " + stand + " is not free");
            }
            pigs.forEach(Pig::discard);
        }).thenWaitUntil(() -> check(t, stands, Content.DOOR_DRIVE.get(), "closed", (stand, door) -> door.reading().startsWith("closed"))).thenExecute(() -> clear(t, stands)).thenSucceed();
    }

    /** One switch raises what hangs on a rope, and the other lets it down. */
    @GameTest(template = "empty", batch = "machinery_ropes", timeoutTicks = 3000)
    public static void switchesWorkBlastDoorsHoistsAndCranes(GameTestHelper t) {
        List<Stand> stands = stands(t, 41000, name -> name.startsWith("gate_") || Set.of("hoist", "hall", "turbine").contains(name));
        // Someone under a platform would keep it from coming down
        t.startSequence().thenIdle(100).thenWaitUntil(() -> stands.forEach(stand -> Builder.awaitPeople(t, chunks(stand)))).thenExecute(() -> stands.forEach(stand -> guards(t, stand).forEach(Guard::discard)))
                .thenIdle(100).thenWaitUntil(() -> check(t, stands, Content.ROPE_PULLEY.get(), "down", (stand, pulley) -> hangs(stand, pulley, false)))
                .thenExecute(() -> stands.forEach(stand -> stand.machines(t.getLevel(), Content.SWITCH.get()).getFirst().use()))
                .thenWaitUntil(() -> check(t, stands, Content.ROPE_PULLEY.get(), "up", (stand, pulley) -> hangs(stand, pulley, true)))
                .thenExecute(() -> stands.forEach(stand -> stand.machines(t.getLevel(), Content.SWITCH.get()).getLast().use()))
                .thenWaitUntil(() -> check(t, stands, Content.ROPE_PULLEY.get(), "down", (stand, pulley) -> hangs(stand, pulley, false)))
                .thenExecute(() -> clear(t, stands)).thenSucceed();
    }

    /** The door to the store stays shut until someone puts back the wheel that is missing. */
    @GameTest(template = "empty", batch = "machinery_gears", timeoutTicks = 3000)
    public static void theMissingWheelOpensTheStore(GameTestHelper t) {
        List<Stand> stands = stands(t, 42000, name -> name.equals("gearworks"));
        Player player = t.makeMockPlayer(GameType.SURVIVAL);
        Runnable turn = () -> stands.forEach(stand -> ((Crank) stand.machine(t, 8, 3, 5)).use(player));
        t.startSequence().thenIdle(60).thenExecute(turn).thenIdle(60).thenExecute(() -> {
            check(t, stands, Content.ROPE_PULLEY.get(), "shut", (stand, pulley) -> hangs(stand, pulley, false));
            check(t, stands, Content.FAN.get(), "turning", (stand, fan) -> !fan.reading().contains(" 0 rpm") && !fan.reading().startsWith("0 rpm"));
            stands.forEach(stand -> stand.machine(t, 9, 4, 5).insert(player, BuiltInRegistries.ITEM.get(Subvoid.id("basic_small_cogwheel")).getDefaultInstance()));
        }).thenIdle(20).thenWaitUntil(() -> {
            if (t.getTick() % 5 == 0) turn.run();
            check(t, stands, Content.ROPE_PULLEY.get(), "open", (stand, pulley) -> hangs(stand, pulley, true));
        }).thenExecute(() -> clear(t, stands)).thenSucceed();
    }

    /** All fans run once the second row is coupled. */
    @GameTest(template = "empty", batch = "machinery_fans", timeoutTicks = 1200)
    public static void oneMotorTurnsAllFans(GameTestHelper t) {
        List<Stand> stands = stands(t, 43000, name -> name.equals("fans"));
        t.startSequence().thenIdle(100).thenExecute(() -> stands.forEach(stand -> stand.machine(t, 4, 2, 1).use())).thenIdle(100).thenExecute(() -> {
            for (Stand stand : stands) LOG.info("PLACES fans {}: {}", stand, stand.machines(t.getLevel(), Content.FAN.get()).stream().map(MachineBlockEntity::reading).toList());
        }).thenWaitUntil(() -> check(t, stands, Content.FAN.get(), "turning", (stand, fan) -> fan.reading().contains("90 rpm"))).thenExecute(() -> clear(t, stands)).thenSucceed();
    }

    /** Both kinds of lift come when someone calls. */
    @GameTest(template = "empty", batch = "machinery_lifts", timeoutTicks = 3000)
    public static void liftsGoToBothFloors(GameTestHelper t) {
        List<Stand> stands = stands(t, 44000, name -> name.equals("cage") || name.equals("lift"));
        Runnable call = () -> stands.forEach(stand -> stand.machines(t.getLevel(), Content.CALL_PANEL.get()).stream().max(Comparator.comparingInt(panel -> panel.getBlockPos().getY())).orElseThrow().use());
        t.startSequence().thenIdle(60).thenExecute(call).thenWaitUntil(() -> check(t, stands, Content.ELEVATOR_PULLEY.get(), "up", (stand, lift) -> lift.reading().startsWith("at height " + (stand.origin.getY() + Deep.LEVEL) + ",")))
                .thenExecute(call).thenWaitUntil(() -> check(t, stands, Content.ELEVATOR_PULLEY.get(), "down", (stand, lift) -> lift.reading().startsWith("at height " + stand.origin.getY() + ","))).thenExecute(() -> clear(t, stands)).thenSucceed();
    }
}
