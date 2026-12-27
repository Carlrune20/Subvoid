package subvoid.mod.places;

import java.util.List;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;

/** Puts buildings where tests and pictures want them. */
public final class Builder {
    /** Nanoseconds. A test has about 300 ticks to look, so this gives the files six seconds. */
    private static final long WAIT = 20_000_000;

    private Builder() {}

    /** A warehouse with four sections of a kind, such as {@code bunker}, whose lowest corner is here. */
    public static void warehouse(ServerLevel level, String kind, BlockPos origin) {
        RandomSource random = RandomSource.create(1);
        Plan plan = Plan.warehouse(Plan.Kind.valueOf(kind.toUpperCase(java.util.Locale.ROOT)), Plan.MOST, random);
        BoundingBox box = PartPiece.box(origin, plan.size(), 0);
        build(level, chunks(box), Warehouse.pieces(box, origin, 0, plan, random), origin);
    }

    /**
     * Fails until the people in all of these chunks are there. Their files load in real time, while a test can go through hundreds of ticks in less than that, so
     * each look that comes too early waits a moment.
     */
    static void awaitPeople(GameTestHelper t, List<ChunkPos> chunks) {
        for (ChunkPos chunk : chunks) {
            if (t.getLevel().areEntitiesLoaded(chunk.toLong())) continue;
            LockSupport.parkNanos(WAIT);
            t.fail("The people in the chunk " + chunk + " are not there yet");
        }
    }

    static List<ChunkPos> chunks(BoundingBox box) {
        return ChunkPos.rangeClosed(new ChunkPos(box.minX() - GroundPiece.SLOPE >> 4, box.minZ() - GroundPiece.SLOPE >> 4), new ChunkPos(box.maxX() + GroundPiece.SLOPE >> 4, box.maxZ() + GroundPiece.SLOPE >> 4)).toList();
    }

    /** One chunk after another, like the world does. */
    static void build(ServerLevel level, List<ChunkPos> chunks, List<StructurePiece> pieces, BlockPos origin) {
        for (ChunkPos chunk : chunks) {
            level.getChunk(chunk.x, chunk.z);
            BoundingBox reach = new BoundingBox(chunk.getMinBlockX(), level.getMinBuildHeight(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxBuildHeight() - 1, chunk.getMaxBlockZ());
            for (var piece : pieces) if (piece.getBoundingBox().intersects(reach)) piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), level.random, reach, chunk, origin);
        }
    }
}
