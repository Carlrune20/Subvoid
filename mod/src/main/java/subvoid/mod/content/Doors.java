package subvoid.mod.content;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import subvoid.api.Frame;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;

/** Small doors that slide into the wall above. A drive there lifts the door panels below it. Larger doors hang on a {@link Pulleys.Pulley}. */
public final class Doors {
    private Doors() {}

    /** One block of a door. While its door is open it is still there, but nobody sees it or bumps into it. */
    public static final class Panel extends Block {
        /** The way across the door, from side to side. */
        public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
        public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
        private static final VoxelShape ALONG_X = box(0, 0, 6, 16, 16, 10), ALONG_Z = box(6, 0, 0, 10, 16, 16);

        public Panel(Properties properties) {
            super(properties);
            registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.X).setValue(OPEN, false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(AXIS, OPEN); }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return state.getValue(OPEN) ? Shapes.empty() : state.getValue(AXIS) == Direction.Axis.X ? ALONG_X : ALONG_Z;
        }

        @Override protected RenderShape getRenderShape(BlockState state) { return state.getValue(OPEN) ? RenderShape.INVISIBLE : RenderShape.MODEL; }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) { return defaultBlockState().setValue(AXIS, context.getHorizontalDirection().getClockWise().getAxis()); }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) {
            boolean swap = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
            return swap ? state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X) : state;
        }
    }

    /** Moves the panels below it. Without power the door stays where it is. */
    public static final class Drive extends MachineBlockEntity {
        private static final int MAX_WIDTH = 3, MAX_HEIGHT = 3, TICKS_PER_BLOCK = 8;
        private static final long MOVING = 300_000, RESTING = 5_000;
        private boolean open, blocked;
        private double share, progress, before;
        /** On a client, when it last heard where the door is. */
        private long heard;
        /** Panels that are open or moving, relative to the drive. */
        private List<BlockPos> panels = List.of();

        Drive(BlockPos pos, BlockState state) { super(pos, state); }

        @Override protected String kind() { return "door"; }
        @Override protected String state() { return open ? "1" : "0"; }
        private double target() { return open ? 1 : 0; }
        @Override public PowerSpec power(String port) { return port.equals("power") ? PowerSpec.load(progress == target() ? RESTING : MOVING, 0) : PowerSpec.NONE; }
        @Override public void powered(String port, PowerResult result) { if (port.equals("power")) share = (double) result.received() / (progress == target() ? RESTING : MOVING); }

        @Override
        public void receive(String port, Frame frame) {
            if (!frame.topic().equals(Frame.SET) || Machines.isOn(frame) == open) return;
            open = !open;
            changed();
        }

        @Override
        protected void run(Outbox outbox) {
            boolean ready = share >= 0.5;
            active(ready);
            if (progress == target() || !ready) return;
            if (progress == 0) {
                panels = find();
                panels.forEach(p -> set(p, true));
                level.playSound(null, worldPosition, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.4f, 0.6f);
            }
            blocked = !open && someoneBelow();
            if (blocked) return;
            double step = share / (TICKS_PER_BLOCK * Math.max(1, height()));
            progress = open ? Math.min(1, progress + step) : Math.max(0, progress - step);
            if (progress == 0) close();
            changed();
            sync();
        }

        private void close() {
            panels.forEach(p -> set(p, false));
            panels = List.of();
        }

        private void set(BlockPos panel, boolean open) {
            BlockPos at = worldPosition.offset(panel);
            BlockState state = level.getBlockState(at);
            if (state.is(Content.DOOR_PANEL)) level.setBlockAndUpdate(at, state.setValue(Panel.OPEN, open));
        }

        private boolean someoneBelow() {
            for (BlockPos panel : panels) if (!level.getEntitiesOfClass(Entity.class, new AABB(worldPosition.offset(panel)), e -> !e.isSpectator() && e.isPickable()).isEmpty()) return true;
            return false;
        }

        /** All panels that hang together below this drive, in the plane of the first. */
        private List<BlockPos> find() {
            BlockState first = level.getBlockState(worldPosition.below());
            if (!first.is(Content.DOOR_PANEL)) return List.of();
            Direction across = first.getValue(Panel.AXIS) == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
            List<BlockPos> found = new ArrayList<>(List.of(BlockPos.ZERO.below()));
            for (int i = 0; i < found.size(); i++)
                for (Direction way : new Direction[] {across, across.getOpposite(), Direction.DOWN, Direction.UP}) {
                    BlockPos next = found.get(i).relative(way);
                    if (next.getY() >= 0 || next.getY() < -MAX_HEIGHT || Math.abs(next.getX() + next.getZ()) > MAX_WIDTH / 2 || found.contains(next)) continue;
                    BlockState state = level.getBlockState(worldPosition.offset(next));
                    if (state.is(Content.DOOR_PANEL) && state.getValue(Panel.AXIS) == first.getValue(Panel.AXIS)) found.add(next);
                }
            return found;
        }

        public int height() { return -panels.stream().mapToInt(BlockPos::getY).min().orElse(0); }

        public List<BlockPos> panels() { return panels; }

        /** How far open it is, from 0 to 1. */
        public double progress(float partialTick) { return level.getGameTime() > heard + 1 ? progress : before + (progress - before) * partialTick; }

        @Override protected void broken() { close(); }
        @Override public String reading() { return (progress == 1 ? "open" : progress == 0 ? "closed" : blocked ? "blocked" : share < 0.5 ? "stuck, no power" : "moving") + ", " + Math.round(progress * 100) + "%"; }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putBoolean("open", open);
            writeClient(tag);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            open = tag.getBoolean("open");
            readClient(tag);
        }

        @Override
        protected void writeClient(CompoundTag tag) {
            tag.putDouble("progress", progress);
            tag.putLongArray("panels", panels.stream().mapToLong(BlockPos::asLong).toArray());
        }

        @Override
        protected void readClient(CompoundTag tag) {
            before = progress;
            progress = tag.getDouble("progress");
            heard = level == null ? 0 : level.getGameTime();
            panels = Arrays.stream(tag.getLongArray("panels")).mapToObj(BlockPos::of).toList();
        }

    }
}
