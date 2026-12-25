package subvoid.dev;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.neoforge.registries.DeferredBlock;
import subvoid.mod.content.Building;
import subvoid.mod.content.Content;
import subvoid.mod.sky.Skies;

/** Building blocks for pictures: all of them in rows, and a small outpost that uses them. */
final class Yard {
    static final int LONG = 26;
    private final ServerLevel level;
    private final BlockPos at;

    private Yard(ServerLevel level, BlockPos at) {
        this.level = level;
        this.at = at;
    }

    private void set(int x, int y, int z, BlockState state) { level.setBlockAndUpdate(at.offset(x, y, z), state); }

    private void set(int x, int y, int z, DeferredBlock<?> block) { set(x, y, z, block.get().defaultBlockState()); }

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block block) { for (BlockPos pos : BlockPos.betweenClosed(at.offset(x0, y0, z0), at.offset(x1, y1, z1))) level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS); }

    private static BlockState facing(DeferredBlock<?> block, Direction facing) { return block.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing); }

    private static <T extends Comparable<T>> BlockState with(DeferredBlock<?> block, Property<T> property, T value) { return block.get().defaultBlockState().setValue(property, value); }

    private void clear(int deep) {
        level.getServer().tickRateManager().setFrozen(false);
        level.setDayTime(1700);
        Skies.set(level, "overcast_ash");
        fill(-2, 0, -2, LONG + 1, 9, deep, Blocks.AIR);
        fill(-2, -1, -2, LONG + 1, -1, deep, Content.CONCRETE.get());
    }

    /** Every block by itself, toward the south. */
    static void rows(ServerLevel level, BlockPos at) {
        Yard yard = new Yard(level, at);
        yard.clear(16);
        int i = 0;
        for (var block : Building.all()) {
            BlockState state = block.get().defaultBlockState();
            if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
            yard.set(i % 12 * 2 + 1, 2 * (4 - i / 12), 0, state);
            i++;
        }
    }

    private void conduit(DeferredBlock<?> block, int x, int y, int z, Direction... sides) {
        BlockState state = block.get().defaultBlockState().setValue(PipeBlock.NORTH, false).setValue(PipeBlock.SOUTH, false);
        for (Direction side : sides) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), true);
        level.setBlock(at.offset(x, y, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    static void outpost(ServerLevel level, BlockPos at) {
        Yard yard = new Yard(level, at);
        yard.clear(16);
        yard.build();
    }

    private void build() {
        fill(0, -1, 4, 25, -1, 12, Building.INDUSTRIAL_FLOOR.get());
        fill(8, -1, 3, 13, -1, 8, Building.RAISED_FLOOR.get());
        fill(14, -1, 5, 16, -1, 12, Building.DIAMOND_PLATE.get());
        // A bunker with a slit, a window and a hazard stripe
        fill(0, 0, 2, 6, 3, 2, Building.RAW_CONCRETE.get());
        for (int x = 0; x < 7; x++) {
            set(x, 0, 2, Building.HAZARD_CONCRETE);
            set(x, 3, 2, Building.REINFORCED_CONCRETE);
        }
        for (int x : new int[] {2, 3}) set(x, 1, 2, Building.EMBRASURE);
        set(5, 1, 2, Building.VIEWPORT);
        for (int y = 0; y < 4; y++) for (int x : new int[] {-1, 7}) set(x, y, 3, Building.CONCRETE_PILLAR);
        // A control room behind glass
        for (int x = 8; x < 13; x++) {
            set(x, 0, 2, Building.BUNKER_WALL);
            for (int y = 1; y < 3; y++) set(x, y, 2, x < 10 ? Building.REINFORCED_GLASS : x < 11 ? Building.TINTED_GLASS : x < 12 ? Building.CONTAINMENT_GLASS : Building.WIRE_GLASS);
            set(x, 3, 2, Building.RIVETED_ARMOR);
        }
        for (int x = 7; x < 14; x++) set(x, 4, 3, with(Building.I_BEAM, RotatedPillarBlock.AXIS, Direction.Axis.X));
        for (int y = 0; y < 4; y++) set(13, y, 3, Building.H_COLUMN);
        // A container with its doors open, and a closed one
        for (int c = 0; c < 2; c++) {
            int x = 19 + c * 3, z = 4;
            DeferredBlock<?> wall = c == 0 ? Building.OLIVE_CONTAINER : Building.SLATE_CONTAINER;
            for (int y = 0; y < 2; y++) {
                for (int d = 0; d < 3; d++) {
                    set(x, y, z - d, facing(wall, Direction.WEST));
                    set(x + 1, y, z - d, facing(wall, Direction.EAST));
                }
                for (int side = 0; side < 2; side++)
                    set(x + side, y, z + 1, facing(Building.CONTAINER_DOOR, Direction.SOUTH).setValue(BlockStateProperties.DOOR_HINGE, side == 0 ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT).setValue(BlockStateProperties.OPEN, c == 0));
            }
        }
        // A tank, and pipes from it
        for (int y = 0; y < 3; y++) {
            set(2, y, 6, facing(Building.SILO, Direction.NORTH));
            set(3, y, 6, facing(Building.SILO, Direction.EAST));
            set(3, y, 7, facing(Building.SILO, Direction.SOUTH));
            set(2, y, 7, facing(Building.SILO, Direction.WEST));
        }
        conduit(Building.HEAVY_PIPE, 4, 0, 7, Direction.WEST, Direction.EAST);
        conduit(Building.HEAVY_PIPE, 5, 0, 7, Direction.WEST, Direction.EAST, Direction.UP);
        conduit(Building.HEAVY_PIPE, 6, 0, 7, Direction.WEST, Direction.SOUTH);
        conduit(Building.HEAVY_PIPE, 6, 0, 8, Direction.NORTH, Direction.SOUTH);
        conduit(Building.HEAVY_PIPE, 5, 1, 7, Direction.DOWN, Direction.UP);
        conduit(Building.VENT_DUCT, 8, 5, 3, Direction.EAST, Direction.SOUTH);
        for (int x = 9; x < 13; x++) conduit(Building.VENT_DUCT, x, 5, 3, Direction.WEST, Direction.EAST);
        conduit(Building.VENT_DUCT, 13, 5, 3, Direction.WEST, Direction.UP);
        // A walkway with stairs and ladders
        for (int x = 14; x < 18; x++) set(x, 2, 2, x < 16 ? Building.GRATING : Building.CROSS_BRACE);
        for (int y = 0; y < 2; y++) {
            set(15, y, 2 + 2 - y, facing(Building.GRATE_STAIRS, Direction.NORTH));
            set(17, y, 3, facing(y == 0 ? Building.LADDER : Building.CAGED_LADDER, Direction.SOUTH));
            set(17, y, 2, Building.LATTICE_TRUSS);
            set(14, y, 2, Building.LATTICE_TRUSS);
        }
        set(15, 0, 3, Building.GUSSET_FRAME);
        // Loose things
        set(9, 0, 6, facing(Building.STORAGE_CRATE, Direction.SOUTH));
        set(10, 0, 6, facing(Building.STORAGE_CRATE, Direction.SOUTH));
        set(12, 0, 6, facing(Building.EXHAUST_FAN, Direction.SOUTH));
        set(17, 0, 8, Building.FLOOR_HATCH);
        set(18, 0, 8, with(Building.FLOOR_HATCH, BlockStateProperties.OPEN, true).setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
        for (int x = 20; x < 24; x++) for (int y = 0; y < 2; y++) set(x, y, 8, Building.RETAINING_WALL);
        set(24, 0, 9, Building.FOOTING);
        set(25, 0, 6, Building.CONTAINER_POST);
        for (int x = 8; x < 12; x++) set(x, 4, 5, with(Building.CABLE_TRAY, BlockStateProperties.HORIZONTAL_AXIS, Direction.Axis.X));
        for (int x = 0; x < 26; x++) for (int y = 0; y < 7; y++) set(x, y, -1, x < 4 ? Building.CINDERBLOCK : x < 8 ? Building.CORRUGATED_STEEL : x < 12 ? Building.OLIVE_SIDING : x < 16 ? Building.FORMWORK : x < 20 ? Building.OCHRE_SIDING : x < 23 ? Building.SLATE_SIDING : Building.BOLTED_PLATE);
    }
}
