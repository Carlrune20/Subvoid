package subvoid.mod.content;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import subvoid.api.Bus;
import subvoid.api.Flow;
import subvoid.api.Port;
import subvoid.api.Side;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Wiring;

/** A block with ports. Its block entity does the work. */
public abstract class MachineBlock extends Block implements EntityBlock {
    /** Creates the machine for a newly placed or loaded block. */
    public interface Factory {
        MachineBlockEntity create(BlockPos pos, BlockState state);
    }

    private final Factory factory;

    protected MachineBlock(Properties properties, Factory factory) {
        super(properties);
        this.factory = factory;
    }

    public abstract List<Port> ports(BlockState state);

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return factory.create(pos, state); }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof MachineBlockEntity machine) || !machine.usable()) return InteractionResult.PASS;
        if (!level.isClientSide) machine.use();
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level instanceof ServerLevel server) Wiring.cutAt(server, pos, null);
        super.onRemove(state, level, pos, next, moved);
    }

    /** A machine that faces one of four ways and can be on or off. */
    public static final class Facing extends MachineBlock {
        public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
        public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

        private final List<Port> ports;

        /** @param ports where the ports are when the block faces north */
        public Facing(Properties properties, Factory factory, Port... ports) {
            super(properties, factory);
            this.ports = List.of(ports);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ACTIVE, false));
        }

        @Override
        public List<Port> ports(BlockState state) {
            Side facing = Convert.side(state.getValue(FACING));
            return ports.stream().map(port -> port.turned(facing)).toList();
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, ACTIVE); }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }

        @Override
        protected BlockState mirror(BlockState state, Mirror mirror) { return state.setValue(FACING, mirror.mirror(state.getValue(FACING))); }
    }

    /** A shaft along one axis, with a rotation port at each end. */
    public static final class Shaft extends MachineBlock {
        public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;

        public Shaft(Properties properties, Factory factory) {
            super(properties, factory);
            registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Y));
        }

        @Override
        public List<Port> ports(BlockState state) {
            Side end = Convert.side(Direction.fromAxisAndDirection(state.getValue(AXIS), Direction.AxisDirection.POSITIVE));
            return List.of(new Port("a", Bus.ROTATION, Flow.BOTH, end, 3, 3, 0), new Port("b", Bus.ROTATION, Flow.BOTH, end.opposite(), 3, 3, 0));
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return switch (state.getValue(AXIS)) {
                case X -> box(0, 6, 6, 16, 10, 10);
                case Y -> box(6, 0, 6, 10, 16, 10);
                case Z -> box(6, 6, 0, 10, 10, 16);
            };
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(AXIS); }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(AXIS, context.getClickedFace().getAxis());
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) { return RotatedPillarBlock.rotatePillar(state, rotation); }
    }
}
