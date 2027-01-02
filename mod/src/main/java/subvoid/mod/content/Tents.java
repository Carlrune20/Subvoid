package subvoid.mod.content;

import java.util.Map;
import java.util.EnumMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The parts of a tent that are more than a sheet of canvas. Its roof rises one block for each block. */
public final class Tents {
    /** How thick canvas is, and how wide the steps are that stand for a slope, in sixteenths of a block. */
    static final double THICK = 1.5, STEP = 2;

    private Tents() {}

    /** One side of a roof, which rises to the north. */
    static VoxelShape slope() {
        VoxelShape all = Shapes.empty();
        for (double z = 0; z < 16; z += STEP) all = Shapes.or(all, Block.box(0, 14 - z, z, 16, 16 - z, z + STEP));
        return all;
    }

    /** Where both sides meet, half a block high. */
    static VoxelShape ridge() {
        VoxelShape all = Shapes.empty();
        for (double x = 0; x < 8; x += STEP) all = Shapes.or(all, Block.box(x, x, 0, x + STEP, x + STEP, 16), Block.box(14 - x, x, 0, 16 - x, x + STEP, 16));
        return all;
    }

    /** What closes the end of a roof. The sheet hangs on the side that it faces, below a slope. */
    public static final class Gable extends Structures.Turned {
        /** Where the roof over it is higher, for someone who looks at the sheet from inside its block. */
        public enum Part implements StringRepresentable {
            LEFT, RIGHT, MIDDLE;
            @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }

            private double high(double x) { return this == LEFT ? 16 - x : this == RIGHT ? x + STEP : Math.min(x + STEP, 16 - x); }
        }

        public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
        private final Map<Part, Map<Direction, VoxelShape>> sheets = new EnumMap<>(Part.class);

        Gable(Properties properties) {
            super(properties, false, Shapes.block());
            for (Part part : Part.values()) {
                VoxelShape all = Shapes.empty();
                for (double x = 0; x < 16; x += STEP) all = Shapes.or(all, Block.box(x, 0, 0, x + STEP, part.high(x), THICK));
                sheets.put(part, Structures.around(all));
            }
            registerDefaultState(defaultBlockState().setValue(PART, Part.LEFT));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(PART);
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return sheets.get(state.getValue(PART)).get(state.getValue(FACING)); }

        /** The third of the block that people click decides. */
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState state = super.getStateForPlacement(context);
            Direction right = state.getValue(FACING).getClockWise();
            Vec3 click = context.getClickLocation().subtract(Vec3.atCenterOf(context.getClickedPos()));
            double aside = click.x * right.getStepX() + click.z * right.getStepZ();
            return state.setValue(PART, aside < -1 / 6.0 ? Part.LEFT : aside > 1 / 6.0 ? Part.RIGHT : Part.MIDDLE);
        }
    }

    /** A rope that holds a tent. It rises the way that it faces, and its lowest block has a peg. Nobody trips over it. */
    public static final class Rope extends Structures.Turned {
        public static final BooleanProperty PEG = BooleanProperty.create("peg");

        Rope(Properties properties) {
            super(properties.noCollission(), false, slopeOfRope());
            registerDefaultState(defaultBlockState().setValue(PEG, false));
        }

        private static VoxelShape slopeOfRope() {
            VoxelShape all = Shapes.empty();
            for (double z = 0; z < 16; z += 4) all = Shapes.or(all, Block.box(7, 12 - z, z, 9, 16 - z, z + 4));
            return all;
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(PEG);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockPos below = context.getClickedPos().below();
            return super.getStateForPlacement(context).setValue(PEG, context.getLevel().getBlockState(below).isFaceSturdy(context.getLevel(), below, Direction.UP));
        }
    }
}
