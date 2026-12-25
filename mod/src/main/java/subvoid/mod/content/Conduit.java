package subvoid.mod.content;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A duct or a wide pipe. It is straight by itself, and becomes a bend or a junction when others are joined to it. For looks only. */
public final class Conduit extends Block {
    private static final double FLANGE = 2;
    private final Map<BlockState, VoxelShape> shapes = new HashMap<>();

    /**
     * @param body how far its walls are from the sides of the block, in pixels
     * @param flange the same for the wide rings at its ends
     */
    public Conduit(Properties properties, double body, double flange) {
        super(properties);
        registerDefaultState(with(Set.of(Direction.NORTH, Direction.SOUTH)));
        for (BlockState state : stateDefinition.getPossibleStates()) {
            VoxelShape shape = box(body, body, body, 16 - body, 16 - body, 16 - body);
            for (Direction side : open(state)) shape = Shapes.or(shape, arm(side, flange));
            shapes.put(state, shape);
        }
    }

    private static VoxelShape arm(Direction side, double flange) {
        double[] low = {flange, flange, flange}, high = {16 - flange, 16 - flange, 16 - flange};
        int axis = side.getAxis().ordinal();
        boolean far = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        low[axis] = far ? 16 - FLANGE : 0;
        high[axis] = far ? 16 : FLANGE;
        return box(low[0], low[1], low[2], high[0], high[1], high[2]);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(builder::add); }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return shapes.get(state); }

    private BlockState with(Set<Direction> open) {
        BlockState state = stateDefinition.any();
        for (Direction side : Direction.values()) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), open.contains(side));
        return state;
    }

    private static Set<Direction> open(BlockState state) {
        Set<Direction> open = EnumSet.noneOf(Direction.class);
        for (Direction side : Direction.values()) if (state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) open.add(side);
        return open;
    }

    /** Whether the block on this side reaches over here. */
    private boolean joined(BlockGetter level, BlockPos pos, Direction side) {
        BlockState other = level.getBlockState(pos.relative(side));
        return other.is(this) && open(other).contains(side.getOpposite());
    }

    /** With one neighbor it goes straight on, and with more it reaches only to them. */
    private BlockState through(Set<Direction> joined) {
        Set<Direction> open = EnumSet.copyOf(joined);
        if (open.size() == 1) open.add(open.iterator().next().getOpposite());
        return with(open);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction.Axis axis = context.getClickedFace().getAxis();
        Set<Direction> joined = EnumSet.noneOf(Direction.class);
        for (Direction side : Direction.values())
            if (joined(context.getLevel(), context.getClickedPos(), side) || side.getAxis() == axis && context.getLevel().getBlockState(context.getClickedPos().relative(side)).is(this)) joined.add(side);
        return joined.isEmpty() ? with(Set.of(Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE), Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE))) : through(joined);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction changed, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos at) {
        Set<Direction> joined = EnumSet.noneOf(Direction.class);
        for (Direction side : Direction.values()) if (side == changed ? neighbor.is(this) && open(neighbor).contains(side.getOpposite()) : joined(level, pos, side)) joined.add(side);
        return joined.isEmpty() ? state : through(joined);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        Set<Direction> open = EnumSet.noneOf(Direction.class);
        for (Direction side : open(state)) open.add(rotation.rotate(side));
        return with(open);
    }
}
