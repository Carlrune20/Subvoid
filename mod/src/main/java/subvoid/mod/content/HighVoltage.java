package subvoid.mod.content;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;
import subvoid.mod.grid.Lines;

/** What pylons and transformer yards are made of. */
public final class HighVoltage {
    private static final List<DeferredBlock<?>> ALL = new ArrayList<>();

    public static final DeferredBlock<Bars.Strut> STRUT = block("steel_strut", () -> new Bars.Strut(steel()));
    public static final DeferredBlock<Bars.Brace> BRACE = block("steel_brace", () -> new Bars.Brace(steel()));
    public static final DeferredBlock<Block> FOOTING = block("pylon_footing", () -> new Block(BlockBehaviour.Properties.of().strength(3, 9).sound(SoundType.STONE)));
    public static final DeferredBlock<Held> GLASS_INSULATOR = insulator("glass_insulator"), CERAMIC_INSULATOR = insulator("ceramic_insulator"), CREAM_INSULATOR = insulator("cream_insulator");
    /** The only thing that a high-voltage cable goes to. */
    public static final DeferredBlock<Clamp> CLAMP = block("line_clamp", () -> new Clamp(steel()));
    public static final DeferredBlock<Held> AMBER_LIGHT = light("amber_marker_light"), GREEN_LIGHT = light("green_marker_light"), RED_LIGHT = light("red_marker_light");
    public static final DeferredBlock<Block> TANK = block("transformer_tank", () -> new Block(BlockBehaviour.Properties.of().strength(4, 12).sound(SoundType.METAL)));
    public static final DeferredBlock<Structures.Turned> FINS = block("transformer_fins", () -> new Structures.Turned(steel(), true, Block.box(0, 1, 1, 16, 15, 16)));
    public static final DeferredBlock<Fence> FENCE = block("chain_link_fence", () -> new Fence(steel()));

    private HighVoltage() {}

    /** All but the transformer, in the order of the creative menu. */
    public static List<DeferredBlock<?>> all() { return List.copyOf(ALL); }

    /** Makes sure that they are there. */
    static void register() {}

    private static BlockBehaviour.Properties steel() { return BlockBehaviour.Properties.of().strength(4, 12).sound(SoundType.METAL).noOcclusion().isViewBlocking((state, level, pos) -> false).isSuffocating((state, level, pos) -> false); }

    private static DeferredBlock<Held> insulator(String name) {
        return block(name, () -> new Held(BlockBehaviour.Properties.of().strength(1.5f, 2).sound(SoundType.GLASS).noOcclusion().isViewBlocking((state, level, pos) -> false).isSuffocating((state, level, pos) -> false), Block.box(3, 0, 3, 13, 16, 13)));
    }

    private static DeferredBlock<Held> light(String name) { return block(name, () -> new Held(BlockBehaviour.Properties.of().strength(1, 1).sound(SoundType.LANTERN).noOcclusion().lightLevel(state -> 7), Block.box(4.5, 0, 4.5, 11.5, 7.6, 11.5))); }

    private static <T extends Block> DeferredBlock<T> block(String name, Supplier<T> maker) {
        DeferredBlock<T> block = Content.block(name, maker);
        ALL.add(block);
        return block;
    }

    /** Sits on a side of something, also of thin things, and breaks without it. It faces away from there. */
    public static class Held extends Block {
        public static final DirectionProperty FACING = BlockStateProperties.FACING;
        private final Map<Direction, VoxelShape> shapes = new java.util.EnumMap<>(Direction.class);

        @SuppressWarnings("this-escape")
        Held(Properties properties, VoxelShape up) {
            super(properties);
            for (Direction to : Direction.values()) shapes.put(to, turned(up, to));
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP));
        }

        /** Whether this is one that faces this way. */
        static boolean sits(BlockState state, Direction facing) { return state.getBlock() instanceof Held && state.getValue(FACING) == facing; }

        private static VoxelShape turned(VoxelShape up, Direction to) {
            var b = up.bounds();
            return switch (to) {
                case UP -> up;
                case DOWN -> Shapes.box(b.minX, 1 - b.maxY, b.minZ, b.maxX, 1 - b.minY, b.maxZ);
                case NORTH -> Shapes.box(b.minX, b.minZ, 1 - b.maxY, b.maxX, b.maxZ, 1 - b.minY);
                case SOUTH -> Shapes.box(b.minX, b.minZ, b.minY, b.maxX, b.maxZ, b.maxY);
                case WEST -> Shapes.box(1 - b.maxY, b.minX, b.minZ, 1 - b.minY, b.maxX, b.maxZ);
                case EAST -> Shapes.box(b.minY, b.minX, b.minZ, b.maxY, b.maxX, b.maxZ);
            };
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return shapes.get(state.getValue(FACING)); }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState state = defaultBlockState().setValue(FACING, context.getClickedFace());
            return canSurvive(state, context.getLevel(), context.getClickedPos()) ? state : null;
        }

        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) { return Bars.holds(level.getBlockState(Bars.behind(pos, state.getValue(FACING)))); }

        @Override
        protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos at) {
            return side == state.getValue(FACING).getOpposite() && !Bars.holds(neighbor) ? Blocks.AIR.defaultBlockState() : state;
        }

        @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
        @SuppressWarnings("deprecation")
        @Override protected BlockState mirror(BlockState state, Mirror mirror) { return state.rotate(mirror.getRotation(state.getValue(FACING))); }
    }

    /** Holds the ends of high-voltage cables. They fall when it does. */
    public static final class Clamp extends Held {
        Clamp(Properties properties) { super(properties, Block.box(4.4, 0, 4.4, 11.6, 11, 11.6)); }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
            if (!state.is(next.getBlock()) && level instanceof ServerLevel server) Lines.cutAt(server, pos);
            super.onRemove(state, level, pos, next, moved);
        }
    }

    /** Joins whatever iron bars join. */
    public static final class Fence extends IronBarsBlock {
        Fence(Properties properties) { super(properties); }
    }
}
