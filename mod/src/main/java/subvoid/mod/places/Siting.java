package subvoid.mod.places;

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntBinaryOperator;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.mod.land.Terrain;
import subvoid.sim.land.Land;

/** Looks for level ground near the middle of a chunk. */
final class Siting {
    /** Blocks above the water that the lowest place has to be. */
    private static final int DRY = 2;
    private static final int SAMPLE = 6, STEP = 16;

    /** A place for a building.
     * @param uneven how many blocks the ground there rises
     */
    record Site(BlockPos origin, int quarters, BoundingBox box, int uneven) {}

    private final Structure.GenerationContext context;
    private final IntBinaryOperator ground;

    Siting(Structure.GenerationContext context, IntBinaryOperator ground) {
        this.context = context;
        this.ground = ground;
    }

    static int height(Land land, int x, int z) { return Mth.floor(land.at(x, z).height()); }

    /** Height of the highest block of ground. Our planet knows it at once, and other worlds have to look. */
    static IntBinaryOperator ground(Structure.GenerationContext context) {
        Land land = Terrain.of(context.chunkGenerator(), context.randomState());
        IntBinaryOperator height = land != null ? (x, z) -> height(land, x, z) : (x, z) -> context.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
        // The places for a building overlap a lot
        Map<Long, Integer> known = new HashMap<>();
        return (x, z) -> known.computeIfAbsent(ChunkPos.asLong(x, z), at -> height.applyAsInt(x, z));
    }

    /** The most level place for something of this size, turned in any of four ways, or null.
     * @param uneven how many blocks the ground may rise there
     */
    @Nullable Site find(BlockKey size, int uneven, RandomSource random) { return find(size, uneven, random, box -> true); }

    /** @param free whether nothing else is in the way there */
    @Nullable Site find(BlockKey size, int uneven, RandomSource random, Predicate<BoundingBox> free) {
        int turn = random.nextInt(4), water = context.chunkGenerator().getSeaLevel();
        Site best = null;
        for (int i = 0; i < 4; i++) for (int dx = -STEP; dx <= STEP; dx += STEP) for (int dz = -STEP; dz <= STEP; dz += STEP) {
            int quarters = (turn + i) % 4;
            BoundingBox around = PartPiece.box(BlockPos.ZERO, size, quarters);
            BlockPos corner = new BlockPos(context.chunkPos().getMiddleBlockX() + dx - around.getCenter().getX(), 0, context.chunkPos().getMiddleBlockZ() + dz - around.getCenter().getZ());
            BoundingBox box = around.moved(corner.getX(), 0, corner.getZ());
            int[] heights = heights(box);
            int low = heights[0], rise = heights[heights.length - 1] - low;
            if (low < water + DRY || rise > uneven || best != null && rise >= best.uneven || !free.test(box)) continue;
            int floor = heights[heights.length / 2];
            best = new Site(corner.atY(floor), quarters, box.moved(0, floor, 0), rise);
        }
        return best;
    }

    /** Heights on a grid that is the same for all buildings, from the lowest to the highest. */
    private int[] heights(BoundingBox box) {
        return steps(box.minX(), box.maxX()).flatMap(x -> steps(box.minZ(), box.maxZ()).map(z -> ground.applyAsInt(x, z))).sorted().toArray();
    }

    private static IntStream steps(int from, int to) { return IntStream.rangeClosed(Math.floorDiv(from, SAMPLE), Math.ceilDiv(to, SAMPLE)).map(i -> i * SAMPLE); }
}
