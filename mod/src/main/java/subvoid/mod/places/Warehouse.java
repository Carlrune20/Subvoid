package subvoid.mod.places;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntBinaryOperator;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import subvoid.api.BlockKey;
import subvoid.api.Wire;
import subvoid.mod.Convert;
import subvoid.mod.land.Terrain;
import subvoid.mod.wiring.Wiring;
import subvoid.sim.land.Land;

/** A warehouse or a depot on the most level place nearby. There is none where all of the ground is too steep or too wet. */
public final class Warehouse extends Structure {
    public static final MapCodec<Warehouse> CODEC = simpleCodec(Warehouse::new);

    /** The ground under it may be this uneven, from the lowest to the highest place, in blocks. The slope around it makes up for that. */
    private static final int UNEVEN = 9;
    /** Blocks above the water that the lowest place has to be. */
    private static final int DRY = 2;
    private static final int SAMPLE = 6, STEP = 16;
    /** One of this many is a depot although there is room for more. */
    private static final int DEPOTS = 4;

    /** A place for a building.
     * @param uneven how many blocks the ground there rises
     */
    private record Site(BlockPos origin, int quarters, BoundingBox box, int uneven) {}

    public Warehouse(StructureSettings settings) { super(settings); }

    @Override public StructureType<?> type() { return Places.WAREHOUSE.get(); }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        RandomSource random = context.random();
        int bays = random.nextInt(DEPOTS) == 0 ? 0 : Plan.FEWEST + random.nextInt(Plan.MOST - Plan.FEWEST + 1);
        IntBinaryOperator ground = ground(context);
        Site site = site(context, ground, bays, random);
        for (int fewer = bays - 1; site == null && bays > 0; fewer--) {
            bays = fewer < Plan.FEWEST ? 0 : fewer;
            site = site(context, ground, bays, random);
        }
        if (site == null) return Optional.empty();
        Site found = site;
        int size = bays;
        long seed = random.nextLong();
        return Optional.of(new GenerationStub(found.box.getCenter().atY(found.origin.getY()), builder -> pieces(found.box, found.origin, found.quarters, size, RandomSource.create(seed)).forEach(builder::addPiece)));
    }

    /** Height of the highest block of ground. Our planet knows it at once, and other worlds have to look. */
    private static IntBinaryOperator ground(GenerationContext context) {
        Land land = Terrain.of(context.chunkGenerator(), context.randomState());
        IntBinaryOperator height = land != null ? (x, z) -> Mth.floor(land.at(x, z).height()) : (x, z) -> context.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());
        // The places for a building overlap a lot
        Map<Long, Integer> known = new HashMap<>();
        return (x, z) -> known.computeIfAbsent(ChunkPos.asLong(x, z), at -> height.applyAsInt(x, z));
    }

    /** The most level place near the middle of the chunk, or null. */
    private static Site site(GenerationContext context, IntBinaryOperator ground, int bays, RandomSource random) {
        BlockKey size = Plan.size(bays);
        int turn = random.nextInt(4), water = context.chunkGenerator().getSeaLevel();
        Site best = null;
        for (int i = 0; i < 4; i++) for (int dx = -STEP; dx <= STEP; dx += STEP) for (int dz = -STEP; dz <= STEP; dz += STEP) {
            int quarters = (turn + i) % 4;
            BoundingBox around = PartPiece.box(BlockPos.ZERO, size, quarters);
            BlockPos corner = new BlockPos(context.chunkPos().getMiddleBlockX() + dx - around.getCenter().getX(), 0, context.chunkPos().getMiddleBlockZ() + dz - around.getCenter().getZ());
            BoundingBox box = around.moved(corner.getX(), 0, corner.getZ());
            int[] heights = heights(ground, box);
            int low = heights[0], uneven = heights[heights.length - 1] - low;
            if (low < water + DRY || uneven > UNEVEN || best != null && uneven >= best.uneven) continue;
            int floor = heights[heights.length / 2];
            best = new Site(corner.atY(floor), quarters, box.moved(0, floor, 0), uneven);
        }
        return best;
    }

    /** Heights on a grid that is the same for all buildings, from the lowest to the highest. */
    private static int[] heights(IntBinaryOperator ground, BoundingBox box) {
        return steps(box.minX(), box.maxX()).flatMap(x -> steps(box.minZ(), box.maxZ()).map(z -> ground.applyAsInt(x, z))).sorted().toArray();
    }

    private static IntStream steps(int from, int to) { return IntStream.rangeClosed(Math.floorDiv(from, SAMPLE), Math.ceilDiv(to, SAMPLE)).map(i -> i * SAMPLE); }

    /** All pieces, with the one that levels the ground first.
     * @param origin the corner that it turns about, on the height of the floor
     */
    static List<StructurePiece> pieces(BoundingBox box, BlockPos origin, int quarters, int bays, RandomSource random) {
        Plan plan = Plan.of(bays, random);
        BlockKey corner = Convert.key(origin);
        List<Wire> wires = Joiner.join(plan, random).stream().map(wire -> Wiring.moved(wire, wire.id(), quarters, corner)).toList();
        List<StructurePiece> pieces = new ArrayList<>();
        pieces.add(new GroundPiece(box, origin.getY(), wires));
        int wall = random.nextInt(PartPiece.WALLS.size());
        long seed = random.nextLong();
        for (Plan.Spot spot : plan.spots()) pieces.add(new PartPiece(spot.part(), Convert.pos(spot.at().turned(quarters).plus(corner)), quarters, wall, seed, plan.strength()));
        return pieces;
    }
}
