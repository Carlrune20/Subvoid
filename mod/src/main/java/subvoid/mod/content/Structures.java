package subvoid.mod.content;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** The ways in which building blocks stand, and those that open. Shapes are given for a block that faces north. */
public final class Structures {
    private Structures() {}

    /** A shape for each way to face, from the one for north. */
    private static Map<Direction, VoxelShape> around(VoxelShape north) {
        Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class);
        VoxelShape shape = north;
        for (Direction facing = Direction.NORTH; !shapes.containsKey(facing); facing = facing.getClockWise()) {
            shapes.put(facing, shape);
            shape = shape.toAabbs().stream().map(b -> Shapes.box(1 - b.maxZ, b.minY, b.minX, 1 - b.minZ, b.maxY, b.maxX)).reduce(Shapes.empty(), Shapes::or);
        }
        return shapes;
    }

    /** Whether there is more of the same above and below. */
    private static final class Ends {
        static final BooleanProperty UP = BlockStateProperties.UP, DOWN = BlockStateProperties.DOWN;

        static BlockState look(BlockState state, BlockGetter level, BlockPos pos) {
            return state.setValue(UP, level.getBlockState(pos.above()).is(state.getBlock())).setValue(DOWN, level.getBlockState(pos.below()).is(state.getBlock()));
        }

        static BlockState changed(BlockState state, Direction side, BlockState neighbor) {
            return side.getAxis() != Direction.Axis.Y ? state : state.setValue(side == Direction.UP ? UP : DOWN, neighbor.is(state.getBlock()));
        }

        static VoxelShape shape(BlockState state, VoxelShape middle, VoxelShape foot, VoxelShape head) {
            VoxelShape shape = state.getValue(DOWN) ? middle : Shapes.or(middle, foot);
            return state.getValue(UP) ? shape : Shapes.or(shape, head);
        }
    }

    /** Has a front, which is toward whoever puts it down, or away from them. */
    public static class Turned extends Block {
        public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
        private final Map<Direction, VoxelShape> shapes;
        private final boolean towardPlayer;

        @SuppressWarnings("this-escape")
        public Turned(Properties properties, boolean towardPlayer, VoxelShape north) {
            super(properties);
            this.towardPlayer = towardPlayer;
            shapes = around(north);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return shapes.get(state.getValue(FACING)); }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction look = context.getHorizontalDirection();
            return defaultBlockState().setValue(FACING, towardPlayer ? look.getOpposite() : look);
        }

        @Override protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    }

    /** A desk. Its front is where someone sits, and it has no legs where the next one stands. */
    public static final class Desk extends Turned {
        public static final BooleanProperty LEFT = BooleanProperty.create("left"), RIGHT = BooleanProperty.create("right");

        public Desk(Properties properties) {
            super(properties, true, Shapes.or(box(0, 14, 0, 16, 16, 16), box(0, 6, 14.5, 16, 14, 15.5)));
            registerDefaultState(defaultBlockState().setValue(LEFT, false).setValue(RIGHT, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(LEFT, RIGHT);
        }

        /** Sides as someone sees them who stands in front. */
        private static Direction side(BlockState state, BooleanProperty side) { return side == LEFT ? state.getValue(FACING).getClockWise() : state.getValue(FACING).getCounterClockWise(); }

        private static boolean joins(BlockState state, BlockState other) { return (other.getBlock() instanceof Desk || other.is(Building.DESK_DRAWERS)) && other.getValue(FACING) == state.getValue(FACING); }

        private static BlockState join(BlockState state, BlockGetter level, BlockPos pos) {
            for (BooleanProperty side : List.of(LEFT, RIGHT)) state = state.setValue(side, joins(state, level.getBlockState(pos.relative(side(state, side)))));
            return state;
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return join(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos()); }

        @Override
        protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos other) {
            for (BooleanProperty each : List.of(LEFT, RIGHT)) if (side == side(state, each)) return state.setValue(each, joins(state, neighbor));
            return state;
        }
    }

    /** The same from the front and the back. */
    public static class Along extends Block {
        public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
        private final Direction.Axis drawn;
        private final Map<Direction, VoxelShape> shapes;

        /**
         * @param drawn which way its shape and its model run. Those along z go away from whoever puts them down, and those along x across.
         */
        @SuppressWarnings("this-escape")
        public Along(Properties properties, Direction.Axis drawn, VoxelShape shape) {
            super(properties);
            this.drawn = drawn;
            shapes = around(shape);
            registerDefaultState(stateDefinition.any().setValue(AXIS, drawn));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(AXIS); }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return shapes.get(quarter(state)); }

        /** Which way it would face if it had a front. */
        final Direction quarter(BlockState state) { return state.getValue(AXIS) == drawn ? Direction.NORTH : Direction.EAST; }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction look = context.getHorizontalDirection();
            return defaultBlockState().setValue(AXIS, (drawn == Direction.Axis.Z ? look : look.getClockWise()).getAxis());
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(AXIS, rotation.rotate(Direction.fromAxisAndDirection(state.getValue(AXIS), Direction.AxisDirection.POSITIVE)).getAxis());
        }
    }

    /** A column. */
    public static final class Stack extends Block {
        private final VoxelShape middle, foot, head;

        public Stack(Properties properties, VoxelShape middle, VoxelShape foot, VoxelShape head) {
            super(properties);
            this.middle = middle;
            this.foot = foot;
            this.head = head;
            registerDefaultState(stateDefinition.any().setValue(Ends.UP, false).setValue(Ends.DOWN, false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(Ends.UP, Ends.DOWN); }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return Ends.shape(state, middle, foot, head); }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return Ends.look(defaultBlockState(), context.getLevel(), context.getClickedPos()); }

        @Override protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos at) { return Ends.changed(state, side, neighbor); }
    }

    /** A wall with a foot. */
    public static final class AlongStack extends Along {
        private final Map<Direction, VoxelShape> feet, heads;

        public AlongStack(Properties properties, Direction.Axis drawn, VoxelShape middle, VoxelShape foot, VoxelShape head) {
            super(properties, drawn, middle);
            feet = around(foot);
            heads = around(head);
            registerDefaultState(defaultBlockState().setValue(Ends.UP, false).setValue(Ends.DOWN, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Ends.UP, Ends.DOWN);
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return Ends.shape(state, super.getShape(state, level, pos, context), feet.get(quarter(state)), heads.get(quarter(state)));
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return Ends.look(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos()); }

        @Override protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos at) { return Ends.changed(state, side, neighbor); }
    }

    /** A thin wall at the front of its block. */
    public static final class TurnedStack extends Turned {
        private final Map<Direction, VoxelShape> feet, heads;

        public TurnedStack(Properties properties, VoxelShape middle, VoxelShape foot, VoxelShape head) {
            super(properties, true, middle);
            feet = around(foot);
            heads = around(head);
            registerDefaultState(defaultBlockState().setValue(Ends.UP, false).setValue(Ends.DOWN, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Ends.UP, Ends.DOWN);
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return Ends.shape(state, super.getShape(state, level, pos, context), feet.get(state.getValue(FACING)), heads.get(state.getValue(FACING)));
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return Ends.look(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos()); }

        @Override protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos at) { return Ends.changed(state, side, neighbor); }
    }

    /** Lies with its flanges at the top and the bottom. An upright one is open to the north and the south, or to the east and the west if it is turned. */
    public static final class Beam extends RotatedPillarBlock {
        public static final BooleanProperty TURNED = BooleanProperty.create("turned");

        private final Map<Direction, VoxelShape> upright, lying;

        /** @param lying along z */
        public Beam(Properties properties, VoxelShape upright, VoxelShape lying) {
            super(properties);
            this.upright = around(upright);
            this.lying = around(lying);
            registerDefaultState(defaultBlockState().setValue(TURNED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(TURNED);
        }

        /** An upright one is open to whoever puts it down. */
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState state = super.getStateForPlacement(context);
            return state.setValue(TURNED, state.getValue(AXIS) == Direction.Axis.Y && context.getHorizontalDirection().getAxis() == Direction.Axis.X);
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) {
            boolean quarter = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
            return quarter && state.getValue(AXIS) == Direction.Axis.Y ? state.cycle(TURNED) : super.rotate(state, rotation);
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return switch (state.getValue(AXIS)) {
                case X -> lying.get(Direction.EAST);
                case Y -> upright.get(state.getValue(TURNED) ? Direction.EAST : Direction.NORTH);
                case Z -> lying.get(Direction.NORTH);
            };
        }
    }

    /** People climb it with their feet in its block. */
    public static final class Ladder extends Turned {
        public Ladder(Properties properties, VoxelShape north) { super(properties, true, north); }

        @Override public boolean isLadder(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) { return true; }
    }

    /** One corner of something round. Its middle is the corner of the block away from whoever puts it down. */
    public static final class Quarter extends Turned {
        private static final double OUTER = 15, WALL = 2, STEP = 1.5;

        public Quarter(Properties properties) { super(properties, true, curve()); }

        /** Bulges to the north west. */
        private static VoxelShape curve() {
            VoxelShape shape = Shapes.empty();
            for (double x = 0; x < OUTER; x += STEP) {
                double far = Math.sqrt(OUTER * OUTER - x * x), inner = OUTER - WALL, near = x + STEP >= inner ? 0 : Math.sqrt(inner * inner - (x + STEP) * (x + STEP));
                shape = Shapes.or(shape, box(16 - x - STEP, 0, 16 - far, 16 - x, 16, 16 - near));
            }
            return shape;
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            float yaw = context.getRotation();
            // Someone who looks south east stands north west of it.
            return defaultBlockState().setValue(FACING, Direction.fromYRot(yaw + 45).getOpposite());
        }
    }

    /** A short shaft. People open its lid, climb through, and close it. */
    public static final class Hatch extends Turned {
        public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
        private static final VoxelShape WALLS = Shapes.or(box(0, 0, 0, 16, 16, 2), box(0, 0, 14, 16, 16, 16), box(0, 0, 2, 2, 16, 14), box(14, 0, 2, 16, 16, 14)), LID = box(2, 14, 2, 14, 16, 14), CLOSED = Shapes.or(WALLS, LID);

        public Hatch(Properties properties) {
            super(properties, true, WALLS);
            registerDefaultState(defaultBlockState().setValue(OPEN, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(OPEN);
        }

        @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return state.getValue(OPEN) ? WALLS : CLOSED; }

        /** People can click it anywhere, also when they look down into it. */
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return Shapes.block(); }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (level.isClientSide) return InteractionResult.SUCCESS;
            boolean open = state.getValue(OPEN);
            // Nobody gets stuck in the lid.
            if (open && !level.getEntitiesOfClass(LivingEntity.class, LID.bounds().move(pos)).isEmpty()) return InteractionResult.CONSUME;
            level.setBlock(pos, state.setValue(OPEN, !open), UPDATE_ALL);
            level.playSound(null, pos, open ? SoundEvents.IRON_TRAPDOOR_CLOSE : SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1, 0.8f);
            return InteractionResult.CONSUME;
        }

        @Override public boolean isLadder(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) { return state.getValue(OPEN); }
    }

    /** One leaf of a container's doors, as high as people stack it. It opens as a whole, together with the leaf beside it. */
    public static final class ContainerDoor extends Turned {
        public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
        /** As seen by someone in front of it. */
        public static final EnumProperty<DoorHingeSide> HINGE = BlockStateProperties.DOOR_HINGE;
        private static final int TALLEST = 8;

        public ContainerDoor(Properties properties) {
            super(properties, true, box(0, 0, 0, 16, 16, 3.2));
            registerDefaultState(defaultBlockState().setValue(OPEN, false).setValue(HINGE, DoorHingeSide.LEFT));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(OPEN, HINGE);
        }

        private static Direction left(BlockState state) { return state.getValue(FACING).getClockWise(); }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            Direction hinge = state.getValue(HINGE) == DoorHingeSide.LEFT ? left(state) : left(state).getOpposite();
            return super.getShape(state.getValue(OPEN) ? state.setValue(FACING, hinge) : state, level, pos, context);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState state = super.getStateForPlacement(context);
            Level level = context.getLevel();
            BlockPos pos = context.getClickedPos();
            for (BlockPos beside : List.of(pos.below(), pos.above())) {
                BlockState other = level.getBlockState(beside);
                if (other.is(this) && other.getValue(FACING) == state.getValue(FACING)) return other;
            }
            Direction left = left(state);
            for (DoorHingeSide hinge : DoorHingeSide.values()) {
                BlockState other = level.getBlockState(pos.relative(hinge == DoorHingeSide.LEFT ? left : left.getOpposite()));
                if (other.is(this) && other.getValue(FACING) == state.getValue(FACING) && other.getValue(HINGE) == hinge) return other.setValue(HINGE, other(hinge));
            }
            double along = left.getStepX() * (context.getClickLocation().x - pos.getX() - 0.5) + left.getStepZ() * (context.getClickLocation().z - pos.getZ() - 0.5);
            return state.setValue(HINGE, along >= 0 ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT);
        }

        private static DoorHingeSide other(DoorHingeSide hinge) { return hinge == DoorHingeSide.LEFT ? DoorHingeSide.RIGHT : DoorHingeSide.LEFT; }

        /** Whatever opens together with one block of a door. */
        private List<BlockPos> leaves(BlockGetter level, BlockPos pos, BlockState state) {
            Direction free = state.getValue(HINGE) == DoorHingeSide.LEFT ? left(state).getOpposite() : left(state);
            List<BlockPos> all = new ArrayList<>();
            for (Direction way : List.of(Direction.UP, Direction.DOWN))
                for (int i = way == Direction.UP ? 0 : 1; i < TALLEST; i++) {
                    BlockPos at = pos.relative(way, i);
                    if (!same(level.getBlockState(at), state, state.getValue(HINGE))) break;
                    all.add(at);
                    if (same(level.getBlockState(at.relative(free)), state, other(state.getValue(HINGE)))) all.add(at.relative(free));
                }
            return all;
        }

        private boolean same(BlockState other, BlockState state, DoorHingeSide hinge) { return other.is(this) && other.getValue(FACING) == state.getValue(FACING) && other.getValue(HINGE) == hinge; }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (level.isClientSide) return InteractionResult.SUCCESS;
            if (!state.getValue(OPEN) && locked(level, pos, state)) {
                player.displayClientMessage(Component.translatable("subvoid.lock.door"), true);
                level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.8f, 0.6f);
                return InteractionResult.CONSUME;
            }
            open(level, pos, state, !state.getValue(OPEN));
            return InteractionResult.CONSUME;
        }

        /** Opens or closes all of a door, which can be several blocks high and have two leaves. */
        public void open(Level level, BlockPos pos, BlockState state, boolean open) {
            for (BlockPos at : leaves(level, pos, state)) level.setBlock(at, level.getBlockState(at).setValue(OPEN, open), UPDATE_CLIENTS | UPDATE_NEIGHBORS);
            level.playSound(null, pos, open ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1, 0.7f);
        }

        /** Whether a door lock beside any block of it is shut. */
        private boolean locked(BlockGetter level, BlockPos pos, BlockState state) {
            return leaves(level, pos, state).stream().anyMatch(at -> Arrays.stream(Direction.values()).anyMatch(side -> level.getBlockEntity(at.relative(side)) instanceof Locker lock && lock.kind.door() && lock.shut()));
        }

        /** Opens the door that a lock is beside. */
        static void openBeside(Level level, BlockPos lock) {
            for (Direction side : Direction.values()) {
                BlockPos at = lock.relative(side);
                BlockState state = level.getBlockState(at);
                if (!(state.getBlock() instanceof ContainerDoor door)) continue;
                if (!state.getValue(OPEN)) door.open(level, at, state, true);
                return;
            }
        }

        /** A locked door cannot be dug up. */
        @Override
        protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) { return !state.getValue(OPEN) && locked(level, pos, state) ? 0 : super.getDestroyProgress(state, player, level, pos); }

        /** Those who can open doors can plan a way through. */
        @Override public PathType getBlockPathType(BlockState state, BlockGetter level, BlockPos pos, @Nullable Mob mob) { return state.getValue(OPEN) ? PathType.DOOR_OPEN : PathType.DOOR_WOOD_CLOSED; }
    }
}
