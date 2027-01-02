package subvoid.mod.content;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import subvoid.mod.grid.Lines;

/** Bars of steel that run from the middle of one block to the middle of another, also over an edge or a corner. Towers are made of them. */
public final class Bars {
    /** What a model needs to know about the blocks around it. */
    public static final ModelProperty<List<Arm>> ARMS = new ModelProperty<>();

    private Bars() {}

    /**
     * A bar from the middle of a block toward one of its 26 neighbors.
     *
     * @param whole whether it goes all the way to the middle of the neighbor, and not only half of it
     * @param ends whether nothing goes on in the other direction
     */
    public record Arm(Vec3i to, boolean whole, boolean ends) {}

    /** A block that is drawn as bars. */
    public abstract static class Bar extends Block {
        /** Half of its thickness, in blocks. */
        public final double half;

        protected Bar(Properties properties, double half) {
            super(properties.dynamicShape());
            this.half = half;
        }

        public abstract List<Arm> arms(BlockState state, BlockGetter level, BlockPos pos);

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return shape(arms(state, level, pos).stream().map(Arm::to).toList(), half); }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
            if (!state.is(next.getBlock()) && level instanceof ServerLevel server) Lines.cutAt(server, pos);
            super.onRemove(state, level, pos, next, moved);
        }
    }

    private static final Map<List<Object>, VoxelShape> SHAPES = new ConcurrentHashMap<>();

    /** Slanted bars are two steps in each block. */
    private static VoxelShape shape(List<Vec3i> arms, double half) {
        return SHAPES.computeIfAbsent(List.of(half, List.copyOf(arms)), key -> {
            VoxelShape all = Shapes.box(0.5 - half, 0.5 - half, 0.5 - half, 0.5 + half, 0.5 + half, 0.5 + half);
            for (Vec3i to : arms) {
                int axes = Math.abs(to.getX()) + Math.abs(to.getY()) + Math.abs(to.getZ());
                for (int i = axes == 1 ? 0 : 1; i < 3; i += axes == 1 ? 3 : 1) {
                    double from = axes == 1 ? 0 : i * 0.17, until = axes == 1 ? 0.5 : from + 0.01;
                    Vec3 a = Vec3.atLowerCornerOf(to).scale(from).add(0.5, 0.5, 0.5), b = Vec3.atLowerCornerOf(to).scale(until).add(0.5, 0.5, 0.5);
                    all = Shapes.or(all, Shapes.box(low(a.x, b.x, half), low(a.y, b.y, half), low(a.z, b.z, half), high(a.x, b.x, half), high(a.y, b.y, half), high(a.z, b.z, half)));
                }
            }
            return all.optimize();
        });
    }

    private static double low(double a, double b, double half) { return Math.max(0, Math.min(a, b) - half); }
    private static double high(double a, double b, double half) { return Math.min(1, Math.max(a, b) + half); }

    /** A block that may be in land that is not there. Threads that make the world ask too, and would wait for each other if they asked the world itself. */
    private static BlockState at(BlockGetter level, BlockPos pos) {
        if (!(level instanceof ServerLevel whole)) return level.getBlockState(pos);
        LevelChunk chunk = whole.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? Blocks.AIR.defaultBlockState() : chunk.getBlockState(pos);
    }

    /** Reaches to every other one around it, and to the insulators and lights that sit on it. Where two ways lead to the same one, it takes the one along the sides of the blocks. */
    public static final class Strut extends Bar {
        private static final List<Vec3i> AROUND = BlockPos.betweenClosedStream(-1, -1, -1, 1, 1, 1).map(BlockPos::immutable).filter(pos -> !pos.equals(BlockPos.ZERO)).map(pos -> new Vec3i(pos.getX(), pos.getY(), pos.getZ())).toList();

        Strut(Properties properties) { super(properties, 3 / 16.0); }

        @Override
        public List<Arm> arms(BlockState state, BlockGetter level, BlockPos pos) {
            boolean[] there = new boolean[27];
            for (Vec3i to : AROUND) there[number(to.getX(), to.getY(), to.getZ())] = at(level, pos.offset(to)).is(this);
            List<Vec3i> reached = AROUND.stream().filter(to -> there[number(to.getX(), to.getY(), to.getZ())] && !detour(there, to)).toList();
            // One that stands alone is a short post
            if (reached.isEmpty()) reached = List.of(new Vec3i(0, 1, 0), new Vec3i(0, -1, 0));
            else reached = Stream.concat(reached.stream(), Stream.of(Direction.values()).filter(to -> HighVoltage.Held.sits(at(level, pos.relative(to)), to)).map(Direction::getNormal)).toList();
            List<Arm> arms = new ArrayList<>();
            for (Vec3i to : reached) arms.add(new Arm(to, false, !reached.contains(to.multiply(-1))));
            return arms;
        }

        private static boolean detour(boolean[] there, Vec3i to) {
            for (int x = 0; x <= Math.abs(to.getX()); x++) for (int y = 0; y <= Math.abs(to.getY()); y++) for (int z = 0; z <= Math.abs(to.getZ()); z++) {
                Vec3i by = new Vec3i(x * to.getX(), y * to.getY(), z * to.getZ());
                if (!by.equals(Vec3i.ZERO) && !by.equals(to) && there[number(by.getX(), by.getY(), by.getZ())]) return true;
            }
            return false;
        }

        private static int number(int x, int y, int z) { return 9 * (x + 1) + 3 * (y + 1) + z + 1; }
    }

    /** Which way a brace runs. The last three are two that cross. */
    public enum Way implements StringRepresentable {
        X(1, 0, 0), Y(0, 1, 0), Z(0, 0, 1), X_UP(1, 1, 0), X_DOWN(1, -1, 0), Z_UP(0, 1, 1), Z_DOWN(0, -1, 1), FLAT(1, 0, 1), FLAT_BACK(1, 0, -1),
        CORNER_UP(1, 1, 1), CORNER_DOWN(1, -1, 1), CORNER_BACK_UP(1, 1, -1), CORNER_BACK_DOWN(1, -1, -1),
        X_CROSS(1, 1, 0, 1, -1, 0), Z_CROSS(0, 1, 1, 0, -1, 1), FLAT_CROSS(1, 0, 1, 1, 0, -1);

        final List<Vec3i> lines;

        Way(int... numbers) {
            lines = new ArrayList<>();
            for (int i = 0; i < numbers.length; i += 3) lines.add(new Vec3i(numbers[i], numbers[i + 1], numbers[i + 2]));
        }

        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }

        private boolean runs(Vec3i line) { return lines.contains(line) || lines.contains(line.multiply(-1)); }

        /** The one that runs along this, in either direction. */
        public static Way along(int x, int y, int z) {
            Vec3i line = new Vec3i(x, y, z);
            for (Way way : values()) if (way.lines.size() == 1 && way.runs(line)) return way;
            throw new IllegalArgumentException("No brace runs along " + line);
        }

        /** Both of these, or null if they do not cross in a plane. */
        public static Way both(Way a, Way b) {
            for (Way way : values()) if (way.lines.size() == 2 && a != b && a.lines.size() == 1 && b.lines.size() == 1 && way.runs(a.lines.getFirst()) && way.runs(b.lines.getFirst())) return way;
            return null;
        }

        private static Way nearest(Vec3 look) {
            Way best = X;
            double most = 0;
            for (Way way : values()) {
                if (way.lines.size() > 1) continue;
                double dot = Math.abs(look.dot(Vec3.atLowerCornerOf(way.lines.getFirst()).normalize()));
                if (dot <= most) continue;
                most = dot;
                best = way;
            }
            return best;
        }

        private Way turned(java.util.function.UnaryOperator<Vec3i> turn) {
            List<Way> parts = lines.stream().map(turn).map(line -> along(line.getX(), line.getY(), line.getZ())).toList();
            return parts.size() == 1 ? parts.getFirst() : both(parts.getFirst(), parts.getLast());
        }
    }

    /** A thinner bar that runs one way, whatever is beside it. It goes on to the middle of the block where it ends. */
    public static final class Brace extends Bar {
        public static final EnumProperty<Way> WAY = EnumProperty.create("way", Way.class);

        Brace(Properties properties) {
            super(properties, 2 / 16.0);
            registerDefaultState(stateDefinition.any().setValue(WAY, Way.Y));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(WAY); }

        @Override
        public List<Arm> arms(BlockState state, BlockGetter level, BlockPos pos) {
            List<Arm> arms = new ArrayList<>();
            for (Vec3i line : state.getValue(WAY).lines) for (Vec3i to : List.of(line, line.multiply(-1))) {
                BlockState there = at(level, pos.offset(to));
                arms.add(new Arm(to, there.getBlock() instanceof Bar && !(there.is(this) && there.getValue(WAY).runs(line)), false));
            }
            return arms;
        }

        /** The way that people look. A second one in the same place makes a cross. */
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Way way = Way.nearest(context.getPlayer() == null ? Vec3.atLowerCornerOf(context.getClickedFace().getNormal()) : context.getPlayer().getLookAngle());
            BlockState there = context.getLevel().getBlockState(context.getClickedPos());
            Way both = there.is(this) ? Way.both(there.getValue(WAY), way) : null;
            return defaultBlockState().setValue(WAY, both != null ? both : way);
        }

        @Override
        protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
            return context.getItemInHand().is(asItem()) && context.getPlayer() != null && Way.both(state.getValue(WAY), Way.nearest(context.getPlayer().getLookAngle())) != null || super.canBeReplaced(state, context);
        }

        @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(WAY, state.getValue(WAY).turned(line -> new BlockPos(line).rotate(rotation))); }

        @Override
        protected BlockState mirror(BlockState state, Mirror mirror) {
            return state.setValue(WAY, state.getValue(WAY).turned(line -> new Vec3i(mirror == Mirror.FRONT_BACK ? -line.getX() : line.getX(), line.getY(), mirror == Mirror.LEFT_RIGHT ? -line.getZ() : line.getZ())));
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) { lines.add(Component.translatable("subvoid.brace").withStyle(net.minecraft.ChatFormatting.GRAY)); }
    }

    /** Whether something can hang on this side of a block. */
    static boolean holds(BlockState state) { return !state.isAir() && !state.canBeReplaced() && state.getFluidState().isEmpty(); }

    static BlockPos behind(BlockPos pos, Direction facing) { return pos.relative(facing.getOpposite()); }
}
