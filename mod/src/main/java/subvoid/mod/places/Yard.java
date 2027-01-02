package subvoid.mod.places;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.registries.DeferredBlock;
import subvoid.mod.content.Building;
import subvoid.mod.content.Content;
import subvoid.mod.content.HighVoltage;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.Structures;
import subvoid.mod.grid.Line;

/**
 * The little power station where the cables of a site end: a transformer and a gantry on a slab, with a fence around it. Zero is the middle of the slab, and cables come from the north.
 *
 * @param transformer the one that joins the site to the grid
 * @param clamps on the gantry, from the west to the east
 * @param bushings the clamps on the transformer
 */
public record Yard(Map<BlockPos, BlockState> blocks, BlockPos transformer, List<BlockPos> clamps, List<BlockPos> bushings, List<Line> lines) {
    /** Blocks from the middle to the edges. */
    static final int REACH = 6;
    static final int HEIGHT = 12;
    private static final int GANTRY = -2, BEAM = 9;

    private static final Yard NORTH = draw();

    @SuppressWarnings("deprecation")
    public static Yard of(Rotation rotation) {
        Map<BlockPos, BlockState> turned = new HashMap<>();
        NORTH.blocks.forEach((at, state) -> turned.put(at.rotate(rotation), state.rotate(rotation)));
        return new Yard(turned, NORTH.transformer.rotate(rotation), NORTH.clamps.stream().map(at -> at.rotate(rotation)).toList(), NORTH.bushings.stream().map(at -> at.rotate(rotation)).toList(), NORTH.lines.stream().map(line -> new Line(line.a().rotate(rotation), line.b().rotate(rotation), line.sag(), false)).toList());
    }

    private static Yard draw() {
        Map<BlockPos, BlockState> all = new HashMap<>();
        for (int x = -REACH; x <= REACH; x++) for (int z = -REACH; z <= REACH; z++) {
            boolean edge = Math.max(Math.abs(x), Math.abs(z)) == REACH;
            all.put(new BlockPos(x, 0, z), edge || Math.abs(x) < 4 && z > 0 && z < 5 ? Building.RAW_CONCRETE.get().defaultBlockState() : Blocks.GRAVEL.defaultBlockState());
        }
        fence(all);
        // The transformer: a tank of three by two, with fins on three sides
        for (int x = -1; x <= 1; x++) for (int y = 1; y <= 2; y++) for (int z = 2; z <= 3; z++) all.put(new BlockPos(x, y, z), HighVoltage.TANK.get().defaultBlockState());
        BlockPos transformer = new BlockPos(0, 1, 3);
        all.put(transformer, Content.TRANSFORMER.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.SOUTH));
        for (int y = 1; y <= 2; y++) {
            for (int z = 2; z <= 3; z++) {
                all.put(new BlockPos(-2, y, z), fins(Direction.WEST));
                all.put(new BlockPos(2, y, z), fins(Direction.EAST));
            }
            for (int x = -1; x <= 1; x++) all.put(new BlockPos(x, y, 1), fins(Direction.NORTH));
            for (int x = -1; x <= 1; x += 2) all.put(new BlockPos(x, y, 4), fins(Direction.SOUTH));
        }
        List<BlockPos> tops = new ArrayList<>(), clamps = new ArrayList<>();
        List<Line> lines = new ArrayList<>();
        // The gantry, on two posts
        for (int side = -1; side <= 1; side += 2) {
            all.put(new BlockPos(4 * side, 1, GANTRY), HighVoltage.FOOTING.get().defaultBlockState());
            for (int y = 2; y <= BEAM; y++) all.put(new BlockPos(4 * side, y, GANTRY), stacked(y > 2, y < BEAM));
            all.put(new BlockPos(4 * side, BEAM + 1, GANTRY), HighVoltage.RED_LIGHT.get().defaultBlockState());
        }
        for (int x = -3; x <= 3; x++) all.put(new BlockPos(x, BEAM, GANTRY), Building.CROSS_BRACE.get().defaultBlockState());
        for (int i = -1; i <= 1; i++) {
            BlockPos foot = new BlockPos(i, 3, 2 + Math.abs(i)), top = foot.above(2);
            held(all, foot, HighVoltage.CERAMIC_INSULATOR, Direction.UP);
            held(all, foot.above(), HighVoltage.CERAMIC_INSULATOR, Direction.UP);
            held(all, top, HighVoltage.CLAMP, Direction.UP);
            tops.add(top);
            BlockPos hung = new BlockPos(2 * i, BEAM - 1, GANTRY);
            held(all, hung, HighVoltage.CERAMIC_INSULATOR, Direction.DOWN);
            held(all, hung.below(), HighVoltage.CERAMIC_INSULATOR, Direction.DOWN);
            held(all, hung.below(2), HighVoltage.CLAMP, Direction.DOWN);
            clamps.add(hung.below(2));
            lines.add(new Line(hung.below(2), top, 10, false));
        }
        // A box with switches beside it, and a light to work by
        all.put(new BlockPos(4, 1, 3), HighVoltage.TANK.get().defaultBlockState());
        all.put(new BlockPos(4, 2, 3), HighVoltage.TANK.get().defaultBlockState());
        held(all, new BlockPos(4, 3, 3), HighVoltage.CREAM_INSULATOR, Direction.UP);
        held(all, new BlockPos(4, 4, 3), HighVoltage.AMBER_LIGHT, Direction.UP);
        return new Yard(all, transformer, clamps, tops, lines);
    }

    private static BlockState stacked(boolean down, boolean up) { return Building.LATTICE_TRUSS.get().defaultBlockState().setValue(BlockStateProperties.DOWN, down).setValue(BlockStateProperties.UP, up); }

    private static BlockState fins(Direction to) { return HighVoltage.FINS.get().defaultBlockState().setValue(Structures.Turned.FACING, to); }

    private static void held(Map<BlockPos, BlockState> all, BlockPos at, DeferredBlock<? extends Block> block, Direction to) { all.put(at, block.get().defaultBlockState().setValue(HighVoltage.Held.FACING, to)); }

    /** Two blocks high, with a light on each corner and a gap to walk in on the south side. */
    private static void fence(Map<BlockPos, BlockState> all) {
        for (int i = -REACH; i <= REACH; i++) for (int y = 1; y <= 2; y++) {
            post(all, i, y, -REACH);
            post(all, -REACH, y, i);
            post(all, REACH, y, i);
            if (Math.abs(i + 4) > 0) post(all, i, y, REACH);
        }
        Map<BlockPos, BlockState> joined = new HashMap<>();
        all.forEach((at, state) -> {
            if (!(state.getBlock() instanceof IronBarsBlock)) return;
            joined.put(at, state.setValue(IronBarsBlock.NORTH, there(all, at.north())).setValue(IronBarsBlock.SOUTH, there(all, at.south())).setValue(IronBarsBlock.WEST, there(all, at.west())).setValue(IronBarsBlock.EAST, there(all, at.east())));
        });
        all.putAll(joined);
        for (int x = -REACH; x <= REACH; x += 2 * REACH) for (int z = -REACH; z <= REACH; z += 2 * REACH) held(all, new BlockPos(x, 3, z), HighVoltage.AMBER_LIGHT, Direction.UP);
    }

    private static boolean there(Map<BlockPos, BlockState> all, BlockPos at) { return all.containsKey(at) && all.get(at).getBlock() instanceof IronBarsBlock; }

    private static void post(Map<BlockPos, BlockState> all, int x, int y, int z) { all.put(new BlockPos(x, y, z), HighVoltage.FENCE.get().defaultBlockState()); }
}
