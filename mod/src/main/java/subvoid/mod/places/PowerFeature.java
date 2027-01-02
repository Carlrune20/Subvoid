package subvoid.mod.places;

import com.mojang.serialization.Codec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import subvoid.mod.content.Building;
import subvoid.mod.content.HighVoltage;
import subvoid.mod.grid.Grid;
import subvoid.mod.grid.Line;
import subvoid.mod.grid.Lines;

/** Builds the part of every {@link Power} grid that is in one chunk, after the trees have grown. */
final class PowerFeature extends Feature<NoneFeatureConfiguration> {
    /** How far from its group a line can be. */
    private static final int REACH = 600;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    PowerFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        ChunkPos chunk = new ChunkPos(context.origin());
        Atlas atlas = Atlas.of(level.getLevel());
        if (atlas == null) return false;
        BoundingBox here = new BoundingBox(chunk.getMinBlockX(), level.getMinBuildHeight(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxBuildHeight() - 1, chunk.getMaxBlockZ());
        for (Atlas.Group group : atlas.groupsNear(chunk.getMiddleBlockPosition(0), REACH)) {
            Power power = atlas.power(group);
            for (Power.Station station : power.stations()) if (station.box().inflatedBy(Yard.REACH).intersects(here)) yard(level, here, station);
            for (Power.Tower tower : power.towers()) if (tower.box().intersects(here)) tower(level, here, tower);
            Lines.generate(level, chunk, power.lines().stream().filter(line -> crosses(line, here) && !Grid.missing(level.getLevel(), line)).toList());
            for (Line line : power.lines()) if (crosses(line, here)) clear(level, here, line);
        }
        return true;
    }

    private static boolean crosses(Line line, BoundingBox box) { return box.intersects(Math.min(line.a().getX(), line.b().getX()), Math.min(line.a().getZ(), line.b().getZ()), Math.max(line.a().getX(), line.b().getX()), Math.max(line.a().getZ(), line.b().getZ())); }

    private static void draw(WorldGenLevel level, BoundingBox here, Map<BlockPos, BlockState> blocks, BlockPos at) {
        blocks.forEach((offset, state) -> {
            BlockPos pos = at.offset(offset);
            if (here.isInside(pos)) level.setBlock(pos, state, FLAGS);
        });
    }

    private static void tower(WorldGenLevel level, BoundingBox here, Power.Tower tower) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        // Trees between its legs
        for (int dx = -Pylon.HALF - 1; dx <= Pylon.HALF + 1; dx++) for (int dz = -Pylon.HALF - 1; dz <= Pylon.HALF + 1; dz++) {
            int x = tower.at().getX() + dx, z = tower.at().getZ() + dz;
            if (!here.isInside(pos.set(x, 0, z))) continue;
            for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y > tower.at().getY() - 12 && !ground(level.getBlockState(pos.setY(y))); y--) if (plant(level.getBlockState(pos))) level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
        }
        draw(level, here, tower.pylon().blocks(), tower.at());
        for (int i = 0; i < tower.feet().length; i++) {
            BlockPos foot = tower.at().offset(tower.pylon().feet().get(i).atY(-1));
            if (!here.isInside(foot)) continue;
            level.setBlock(foot, HighVoltage.FOOTING.get().defaultBlockState(), FLAGS);
            // A pier, down into the ground
            int into = 0;
            for (pos.set(foot).move(0, -1, 0); into < Power.DEEP && pos.getY() > level.getMinBuildHeight(); pos.move(0, -1, 0)) {
                if (ground(level.getBlockState(pos))) into++;
                level.setBlock(pos, Building.RAW_CONCRETE.get().defaultBlockState(), FLAGS);
            }
        }
    }

    /** Levels the ground for it, with a slope around it. */
    private static void yard(WorldGenLevel level, BoundingBox here, Power.Station station) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int floor = station.at().getY(), reach = 2 * Yard.REACH;
        for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) {
            int x = station.at().getX() + dx, z = station.at().getZ() + dz, away = Math.max(Math.abs(dx), Math.abs(dz)) - Yard.REACH;
            if (!here.isInside(pos.set(x, floor, z))) continue;
            int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), height = top;
            while (height > floor - 12 && !ground(level.getBlockState(pos.setY(height)))) height--;
            BlockState cover = level.getBlockState(pos.setY(height));
            int most = Math.max(0, away), goal = Math.clamp(height, floor - most, floor + most);
            if (away <= 0 || height > goal) for (int y = Math.max(top, height); y > goal; y--) level.setBlock(pos.setY(y), Blocks.AIR.defaultBlockState(), FLAGS);
            for (int y = height; y < goal; y++) level.setBlock(pos.setY(y), cover.is(Blocks.GRASS_BLOCK) ? Blocks.DIRT.defaultBlockState() : cover, FLAGS);
            if (height != goal) level.setBlock(pos.setY(goal), cover, FLAGS);
        }
        draw(level, here, station.yard().blocks(), station.at());
    }

    /** Cuts branches away from a cable. */
    private static void clear(WorldGenLevel level, BoundingBox here, Line line) {
        for (Vec3 point : line.points(1)) for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(point).offset(-1, -2, -1), BlockPos.containing(point).offset(1, 2, 1)))
            if (here.isInside(pos) && plant(level.getBlockState(pos))) level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
    }

    private static boolean plant(BlockState state) { return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) || state.canBeReplaced() && !state.isAir() && state.getFluidState().isEmpty(); }

    private static boolean ground(BlockState state) { return !state.isAir() && state.getFluidState().isEmpty() && !state.canBeReplaced() && !plant(state) && !state.is(BlockTags.FLOWERS) && !state.is(BlockTags.SAPLINGS); }
}
