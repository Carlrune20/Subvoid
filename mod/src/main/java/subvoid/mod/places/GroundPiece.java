package subvoid.mod.places;

import it.unimi.dsi.fastutil.HashCommon;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import subvoid.api.Wire;
import subvoid.mod.wiring.WireStorage;
import subvoid.mod.wiring.Wiring;

/**
 * The first piece of a building. It levels the ground under it and makes a slope around it, so that no building hangs in the air or stands in a hole. It also
 * keeps the wires between the other pieces, because it reaches as far as all of them.
 */
final class GroundPiece extends StructurePiece {
    /** Width of the slope around the building. */
    static final int SLOPE = 8;
    /** How deep holes under a building are filled, and how high hills on it are taken away. */
    static final int DEPTH = 24;
    private static final int HEIGHT = 40;
    /** Blocks up or down for each block to the side. */
    private static final double STEEPNESS = 0.7;
    /** Blocks of soil under what covers the ground. */
    private static final int SOIL = 3;

    private final BoundingBox building;
    private final int floor;
    /** Whether the ground under the building gets a cover of gravel. */
    private final boolean gravel;
    /** In the world, not in the building. */
    private final List<Wire> wires;

    /** @param all what the other pieces fill together. The rooms under the ground can be wider than the building */
    GroundPiece(BoundingBox building, int floor, boolean gravel, List<Wire> wires, BoundingBox all) {
        super(Places.GROUND.get(), 0, BoundingBox.encapsulatingBoxes(List.of(new BoundingBox(building.minX() - SLOPE, floor - DEPTH, building.minZ() - SLOPE, building.maxX() + SLOPE, floor + HEIGHT, building.maxZ() + SLOPE), all)).orElseThrow());
        this.building = building;
        this.floor = floor;
        this.gravel = gravel;
        this.wires = wires;
    }

    GroundPiece(StructurePieceSerializationContext context, CompoundTag tag) {
        super(Places.GROUND.get(), tag);
        building = BoundingBox.CODEC.parse(NbtOps.INSTANCE, tag.get("building")).getOrThrow(IllegalArgumentException::new);
        floor = tag.getInt("floor");
        gravel = tag.getBoolean("gravel");
        wires = WireStorage.CODEC.parse(NbtOps.INSTANCE, tag.get("wires")).getOrThrow(IllegalArgumentException::new);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.put("building", BoundingBox.CODEC.encodeStart(NbtOps.INSTANCE, building).getOrThrow());
        tag.putInt("floor", floor);
        tag.putBoolean("gravel", gravel);
        tag.put("wires", WireStorage.CODEC.encodeStart(NbtOps.INSTANCE, wires).getOrThrow());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox reach, ChunkPos chunk, BlockPos middle) {
        for (int x = Math.max(reach.minX(), boundingBox.minX()); x <= Math.min(reach.maxX(), boundingBox.maxX()); x++)
            for (int z = Math.max(reach.minZ(), boundingBox.minZ()); z <= Math.min(reach.maxZ(), boundingBox.maxZ()); z++) shape(level, x, z);
        Wiring.generate(level, chunk, wires);
    }

    void outline(Outline.Drawer drawer) { drawer.ground(building, floor, gravel, SLOPE, STEEPNESS); }

    private void shape(WorldGenLevel level, int x, int z) {
        double away = Math.hypot(Math.max(0, Math.max(building.minX() - x, x - building.maxX())), Math.max(0, Math.max(building.minZ() - z, z - building.maxZ())));
        if (away > SLOPE) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, 0, z);
        int top = Math.min(level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), floor + HEIGHT), height = top;
        while (height > floor - DEPTH && !ground(level.getBlockState(pos.setY(height)))) height--;
        BlockState cover = level.getBlockState(pos.setY(height)), soil = soil(cover);
        // An even slope looks made by hand, so it is a little rough
        int most = away == 0 ? 0 : (int) (away * STEEPNESS + (HashCommon.mix(pos.asLong()) & 15) / 16.0);
        int goal = Mth.clamp(height, floor - most, floor + most);
        // Trees and hills on the building go. Beside it, only the ground that is too high does, with what grew there
        if (away == 0 || height > goal) for (int y = top; y > goal; y--) level.setBlock(pos.setY(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        if (height < goal) {
            // What grew there would be buried
            for (int y = height + 1; y < goal; y++) level.setBlock(pos.setY(y), goal - y <= SOIL ? soil : Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        if (gravel && away == 0) level.setBlock(pos.setY(goal), Blocks.GRAVEL.defaultBlockState(), Block.UPDATE_CLIENTS);
        else if (height != goal) level.setBlock(pos.setY(goal), cover, Block.UPDATE_CLIENTS);
        if (height > goal) for (int y = goal - 1; y >= goal - SOIL; y--) if (!level.getBlockState(pos.setY(y)).isAir()) level.setBlock(pos, soil, Block.UPDATE_CLIENTS);
        // Caves that come up here
        if (away == 0) for (int y = Math.min(goal, height) - 1; y > floor - DEPTH / 2; y--) if (!ground(level.getBlockState(pos.setY(y)))) level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static BlockState soil(BlockState cover) { return cover.is(Blocks.GRASS_BLOCK) || cover.is(Blocks.PODZOL) || cover.is(Blocks.MYCELIUM) ? Blocks.DIRT.defaultBlockState() : cover; }

    private static boolean ground(BlockState state) { return state.getFluidState().isEmpty() && !state.isAir() && !state.canBeReplaced() && !state.is(BlockTags.FLOWERS) && !state.is(BlockTags.SAPLINGS) && !state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES); }
}
