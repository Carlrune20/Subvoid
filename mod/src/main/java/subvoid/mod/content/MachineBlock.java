package subvoid.mod.content;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.world.AuxiliaryLightManager;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Bus;
import subvoid.api.Flow;
import subvoid.api.Gear;
import subvoid.api.Port;
import subvoid.api.Side;
import subvoid.mod.Convert;
import subvoid.mod.arms.MeleeItem;
import subvoid.mod.wiring.Wiring;

/** A block with ports. Its block entity does the work. */
public abstract class MachineBlock extends Block implements EntityBlock {
    /** Creates the machine for a newly placed or loaded block. */
    public interface Factory {
        MachineBlockEntity create(BlockPos pos, BlockState state);
    }

    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    private final Factory factory;
    private int most;
    private @Nullable Outlets outlets;
    private List<String> led = List.of();

    protected MachineBlock(Properties properties, Factory factory) {
        super(properties);
        this.factory = factory;
    }

    /** Opens a machine's screen on a client. Set by client code only. */
    public static Consumer<MachineBlockEntity> OPENER = machine -> {};

    public abstract List<Port> ports(BlockState state);

    /** Where a port is in this state, if it is given for a machine that faces north. */
    Port stand(Port port, BlockState state) { return port; }

    /** Lets people choose where wires end. Its ports are where they always were until someone puts it down or uses a wrench. @param names the ports that this moves, side by side */
    final MachineBlock leads(Outlets outlets, String... names) {
        this.outlets = outlets;
        led = List.of(names);
        return this;
    }

    final @Nullable Outlets outlets() { return outlets; }

    /** The ports that people move, on this side as if it faced north. */
    final List<Port> led(BlockState state, Side side) {
        List<Port> all = ports(state);
        return IntStream.range(0, led.size()).mapToObj(i -> stand(outlets.at(all.stream().filter(port -> port.name().equals(led.get(i))).findFirst().orElseThrow(), side, i), state)).toList();
    }

    /** For a machine that says itself how much light it gives. @param most how much that is at most */
    final MachineBlock dimmed(int most) {
        this.most = most;
        return this;
    }

    @Override public boolean hasDynamicLightEmission(BlockState state) { return most > 0; }

    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        if (most == 0) return super.getLightEmission(state, level, pos);
        AuxiliaryLightManager lights = level.getAuxLightManager(pos);
        // The block editor asks without a world
        return lights != null ? lights.getLightAt(pos) : state.hasProperty(ACTIVE) && state.getValue(ACTIVE) && Glass.works(state) ? most : 0;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return factory.create(pos, state); }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer != null && level.getBlockEntity(pos) instanceof MachineBlockEntity machine) machine.placed(placer);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof MachineBlockEntity machine) || !machine.usable(player, hit.getLocation())) return InteractionResult.PASS;
        if (level.isClientSide) OPENER.accept(machine);
        else machine.use(player, hit.getLocation());
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (MeleeItem.wrench(stack) && level.getBlockEntity(pos) instanceof MachineBlockEntity cracked && cracked.damaged()) {
            if (!level.isClientSide) cracked.glass().repair();
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (outlets != null && MeleeItem.wrench(stack) && level.getBlockEntity(pos) instanceof MachineBlockEntity led) {
            if (!level.isClientSide) led.lead(player, hit.getLocation());
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!(level.getBlockEntity(pos) instanceof MachineBlockEntity machine) || !machine.accepts(stack, player, hit.getLocation())) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) machine.insert(player, stack, hit.getLocation());
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level instanceof ServerLevel server) {
            Wiring.cutAt(server, pos, null);
            if (level.getBlockEntity(pos) instanceof MachineBlockEntity machine) machine.broken();
        }
        super.onRemove(state, level, pos, next, moved);
    }

    /** It drops itself, with what it remembers. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        ItemStack stack = new ItemStack(this);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof MachineBlockEntity machine) stack.applyComponents(machine.collectComponents());
        return List.of(stack);
    }

    /** A machine that faces one of four ways and can be on or off. */
    public static class Facing extends MachineBlock {
        public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

        private final List<Port> ports;
        private final VoxelShape[] shapes;

        /**
         * @param shape its size when it faces north, in pixels
         * @param ports where the ports are when it faces north
         */
        @SuppressWarnings("this-escape")
        public Facing(Properties properties, Factory factory, AABB shape, Port... ports) {
            super(properties, factory);
            shapes = Direction.Plane.HORIZONTAL.stream().sorted(Comparator.comparingInt(Direction::get2DDataValue)).map(d -> turned(shape, d, 0)).toArray(VoxelShape[]::new);
            this.ports = List.of(ports);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ACTIVE, false));
        }

        @Override
        public List<Port> ports(BlockState state) { return ports.stream().map(port -> stand(port, state)).toList(); }

        @Override
        Port stand(Port port, BlockState state) { return port.turned(Convert.side(state.getValue(FACING))); }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return shapes[state.getValue(FACING).get2DDataValue()]; }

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

    /** A small machine on a floor, wall or ceiling. On a wall it stands like a {@link Facing} machine. */
    public static class Mounted extends MachineBlock {
        public static final EnumProperty<AttachFace> FACE = BlockStateProperties.ATTACH_FACE;

        private final List<Port> ports;
        private final AABB shape;
        private final Map<BlockState, VoxelShape> shapes = new ConcurrentHashMap<>();

        /**
         * @param shape its size on a wall when it faces north, in pixels
         * @param ports where the ports are then
         */
        @SuppressWarnings("this-escape")
        public Mounted(Properties properties, Factory factory, AABB shape, Port... ports) {
            super(properties, factory);
            this.ports = List.of(ports);
            this.shape = shape;
            registerDefaultState(stateDefinition.any().setValue(Facing.FACING, Direction.NORTH).setValue(FACE, AttachFace.WALL).setValue(ACTIVE, false));
        }

        /** Quarters it tips from the wall. The block state files must say the same. */
        private static int tip(BlockState state) {
            return switch (state.getValue(FACE)) {
                case WALL -> 0;
                case CEILING -> 1;
                case FLOOR -> 3;
            };
        }

        @Override
        public List<Port> ports(BlockState state) { return ports.stream().map(port -> stand(port, state)).toList(); }

        @Override
        Port stand(Port port, BlockState state) { return port.tipped(tip(state)).turned(Convert.side(state.getValue(Facing.FACING))); }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return shapes.computeIfAbsent(state, s -> turned(shape, s.getValue(Facing.FACING), tip(s)));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(Facing.FACING, FACE, ACTIVE); }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction side = context.getClickedFace();
            BlockState state = defaultBlockState();
            if (side.getAxis().isHorizontal()) return state.setValue(Facing.FACING, side);
            return state.setValue(FACE, side == Direction.UP ? AttachFace.FLOOR : AttachFace.CEILING).setValue(Facing.FACING, context.getHorizontalDirection().getOpposite());
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(Facing.FACING, rotation.rotate(state.getValue(Facing.FACING))); }

        @Override
        protected BlockState mirror(BlockState state, Mirror mirror) { return state.setValue(Facing.FACING, mirror.mirror(state.getValue(Facing.FACING))); }
    }

    /** A full block that turns its front to whoever places it, also up or down. Its state says that like a {@link Mounted} machine. */
    public static final class Aimed extends Mounted {
        public Aimed(Properties properties, Factory factory, Port... ports) { super(properties.dynamicShape(), factory, new AABB(0, 0, 0, 16, 16, 16), ports); }

        /** It is hollow, so its inside gets the light of its own place instead of that behind the walls. Without a dynamic shape the game never asks. */
        @Override
        protected boolean isCollisionShapeFullBlock(BlockState state, BlockGetter level, BlockPos pos) { return false; }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction front = context.getNearestLookingDirection().getOpposite();
            if (front.getAxis().isHorizontal()) return defaultBlockState().setValue(Facing.FACING, front);
            return defaultBlockState().setValue(FACE, front == Direction.UP ? AttachFace.FLOOR : AttachFace.CEILING).setValue(Facing.FACING, context.getHorizontalDirection().getOpposite());
        }
    }

    /** Tips a box from facing north, and then turns it. */
    private static VoxelShape turned(AABB box, Direction facing, int tip) {
        AABB b = box;
        for (int i = 0; i < tip; i++) b = new AABB(b.minX, b.minZ, 16 - b.maxY, b.maxX, b.maxZ, 16 - b.minY);
        for (Direction d = Direction.NORTH; d != facing; d = d.getClockWise()) b = new AABB(16 - b.maxZ, b.minY, b.minX, 16 - b.minZ, b.maxY, b.maxX);
        return box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
    }

    /** A shaft along one axis, with a rotation port at each end. */
    public static final class Shaft extends MachineBlock {
        public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;

        private final boolean covered;

        public Shaft(Properties properties, Factory factory, boolean covered) {
            super(properties, factory);
            this.covered = covered;
            registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Y));
        }

        @Override
        public List<Port> ports(BlockState state) {
            Side end = Convert.side(Direction.fromAxisAndDirection(state.getValue(AXIS), Direction.AxisDirection.POSITIVE));
            return List.of(new Port("a", Bus.ROTATION, Flow.BOTH, end, 3, 3, 0), new Port("b", Bus.ROTATION, Flow.BOTH, end.opposite(), 3, 3, 0));
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            if (covered) return Shapes.block();
            VoxelShape shape = along(state, 6, 0);
            if (!(level.getBlockEntity(pos) instanceof GearedShaft shaft) || shaft.gear() == null) return shape;
            return Shapes.or(shape, along(state, Math.max(0, 8 - 16.0 * shaft.gear().gear.size().teeth / Gear.BESIDE), 5.5));
        }

        /** A wheel on its own axle is all there is. */
        @Override
        protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof GearedShaft shaft && shaft.own() ? List.of() : super.getDrops(state, params);
        }

        @Override
        public ItemStack getCloneItemStack(BlockState state, HitResult hit, LevelReader level, BlockPos pos, Player player) {
            return level.getBlockEntity(pos) instanceof GearedShaft shaft && shaft.own() && shaft.gear() != null ? new ItemStack(shaft.gear().item()) : super.getCloneItemStack(state, hit, level, pos, player);
        }

        /** People walk through a cogwheel, but not through the shaft. */
        @Override
        protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return covered ? Shapes.block() : along(state, 6, 0); }

        /** A box in the middle, this far from the sides and the ends of the block. */
        private static VoxelShape along(BlockState state, double side, double end) {
            return switch (state.getValue(AXIS)) {
                case X -> box(end, side, side, 16 - end, 16 - side, 16 - side);
                case Y -> box(side, end, side, 16 - side, 16 - end, 16 - side);
                case Z -> box(side, side, end, 16 - side, 16 - side, 16 - end);
            };
        }

        /** A bare shaft is drawn turning, by the client's block entity renderer. */
        @Override
        protected RenderShape getRenderShape(BlockState state) { return covered ? RenderShape.MODEL : RenderShape.ENTITYBLOCK_ANIMATED; }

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
