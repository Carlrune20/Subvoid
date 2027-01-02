package subvoid.mod.places;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.guard.Guard;
import subvoid.mod.guard.Guards;
import subvoid.mod.places.MachineryTests.Stand;

/** Guards on their way through the doors and elevators of real places. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class WayTests {
    private WayTests() {}

    private static Guard guard(GameTestHelper t, BlockPos at) {
        Guard guard = Guards.GUARD.get().spawn(t.getLevel(), at, MobSpawnType.COMMAND);
        guard.lead(false);
        guard.outfit("rifleman");
        return guard;
    }

    /** Shuts a room on both sides of a wall with a door, so that there is no way around it. */
    private static void rooms(GameTestHelper t, Stand stand, int wall, int from, int to, int floor, int door, int wide) {
        for (int x = from; x <= to; x++) for (int z = wall - 5; z <= wall + 7; z++) for (int y = floor - 1; y < floor + 4; y++) {
            boolean edge = y < floor || x == from || x == to || z == wall - 5 || z == wall + 7 || z == wall;
            BlockPos at = stand.at(x, y, z);
// The doorway itself stays as it is, and what is over it
            boolean way = z == wall && x >= door && x < door + wide;
            // A sliding door needs the room beside it, so the wall there is in front of it and behind it
            boolean pocket = !stand.part().contains("gate_") && x >= wide && x < 2 * wide;
            if (pocket && z == wall) continue;
            edge |= pocket && Math.abs(z - wall) == 1;
            if (edge && !way && t.getLevel().getBlockState(at).isAir()) t.getLevel().setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
        }
    }

    /** They wait for a door that opens by itself, and turn the switch of a blast door. */
    @GameTest(template = "empty", batch = "way_doors", timeoutTicks = 2400)
    public static void guardsGoThroughSlidingAndBlastDoors(GameTestHelper t) {
        List<Stand> stands = MachineryTests.stands(t, 46000, name -> name.equals("door_steel_left") || name.equals("gate_armor") || name.equals("gate_slim_steel"));
        List<Guard> guards = new ArrayList<>();
        t.startSequence().thenIdle(100).thenExecute(() -> {
            for (Stand stand : stands) {
                boolean gate = stand.part().contains("gate_");
                int wall = gate ? 2 : 1, floor = gate ? 1 : 0, width = Part.get(stand.part()).size().x();
                rooms(t, stand, wall, -2, width + 1, floor, gate ? 2 : 0, gate ? width - 4 : 2);
                int middle = gate ? width / 2 : 1;
                Guard guard = guard(t, stand.at(middle, floor, wall + 5));
                guard.route(List.of(stand.at(middle, floor, wall - 3)));
                guards.add(guard);
            }
        }).thenWaitUntil(() -> {
            for (int i = 0; i < stands.size(); i++) {
                Stand stand = stands.get(i);
                int wall = stand.part().contains("gate_") ? 2 : 1, floor = wall - 1;
                boolean over = guards.get(i).blockPosition().closerThan(stand.at(stand.part().contains("gate_") ? Part.get(stand.part()).size().x() / 2 : 1, floor, wall - 3), 2.5);
                t.assertTrue(over, "The guard at " + stand + " is still at " + guards.get(i).blockPosition().subtract(stand.origin()) + ", " + guards.get(i).getNavigation().getPath() + ", " + stand.machines(t.getLevel(), stand.part().contains("gate_") ? Content.ROPE_PULLEY.get() : Content.DOOR_DRIVE.get()).getFirst().reading());
            }
        }).thenExecute(() -> {
            guards.forEach(Guard::discard);
            MachineryTests.clear(t, stands);
        }).thenSucceed();
    }

    /** Someone whose post is one level up goes back there by elevator. */
    @GameTest(template = "empty", batch = "way_lifts", timeoutTicks = 3000)
    public static void guardsTakeTheElevator(GameTestHelper t) {
        List<Stand> stands = MachineryTests.stands(t, 47000, name -> name.equals("lift") || name.equals("cage"));
        List<Guard> guards = new ArrayList<>();
        Set<Integer> up = new HashSet<>();
        t.startSequence().thenIdle(100).thenExecute(() -> {
            for (Stand stand : stands) {
                MachineryTests.guards(t, stand).forEach(Guard::discard);
                var size = Part.get(stand.part()).size();
                // No way out but the elevator
                for (int y : new int[] {1, 2, 3, Deep.LEVEL + 1, Deep.LEVEL + 2, Deep.LEVEL + 3}) for (int x = 0; x < size.x(); x++) for (int z = 0; z < size.z(); z++) {
                    BlockPos at = stand.at(x, y, z);
                    if ((x == 0 || z == 0 || x == size.x() - 1 || z == size.z() - 1) && t.getLevel().getBlockState(at).isAir()) t.getLevel().setBlockAndUpdate(at, Content.CONCRETE.get().defaultBlockState());
                }
                Guard guard = guard(t, stand.at(size.x() / 2, 1, size.z() - 3));
                guard.home(stand.at(size.x() / 2, Deep.LEVEL + 1, size.z() - 3));
                guards.add(guard);
            }
        }).thenWaitUntil(() -> {
            // Whoever is done first may take it down again on a patrol
            for (int i = 0; i < stands.size(); i++) if (guards.get(i).getY() > stands.get(i).origin().getY() + Deep.LEVEL + 0.9 && guards.get(i).getNavigation().isDone()) up.add(i);
            for (int i = 0; i < stands.size(); i++) t.assertTrue(up.contains(i), "The guard at " + stands.get(i) + " is at " + guards.get(i).position().subtract(stands.get(i).origin().getCenter()));
        }).thenExecute(() -> {
            guards.forEach(Guard::discard);
            MachineryTests.clear(t, stands);
        }).thenSucceed();
    }
}
