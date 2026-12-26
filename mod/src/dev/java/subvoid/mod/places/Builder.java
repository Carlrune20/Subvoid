package subvoid.mod.places;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;

/** Puts buildings where tests and pictures want them. */
public final class Builder {
    private Builder() {}

    /** A warehouse with four sections of a kind, such as {@code bunker}, whose lowest corner is here. */
    public static void warehouse(ServerLevel level, String kind, BlockPos origin) {
        RandomSource random = RandomSource.create(1);
        Plan plan = Plan.warehouse(Plan.Kind.valueOf(kind.toUpperCase(java.util.Locale.ROOT)), Plan.MOST, random);
        BoundingBox box = PartPiece.box(origin, plan.size(), 0);
        build(level, chunks(box), Warehouse.pieces(box, origin, 0, plan, random), origin);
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
