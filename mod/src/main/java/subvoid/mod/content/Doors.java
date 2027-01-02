package subvoid.mod.content;

import java.util.IntSummaryStatistics;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;
import subvoid.mod.arms.MeleeItem;
import subvoid.mod.wiring.Welds;

/** Sliding doors. A drive above the doorway slides whatever is welded together below it sideways, out of the way. */
public final class Doors {
    private Doors() {}

    /** A thin wall, for doors that look like doors. Any other block will do as well. */
    public static final class Panel extends Block {
        /** The way across the door, from side to side. */
        public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
        private static final VoxelShape ALONG_X = box(0, 0, 6, 16, 16, 10), ALONG_Z = box(6, 0, 0, 10, 16, 16);

        public Panel(Properties properties) {
            super(properties);
            registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.X));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(AXIS); }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return state.getValue(AXIS) == Direction.Axis.X ? ALONG_X : ALONG_Z; }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) { return defaultBlockState().setValue(AXIS, context.getHorizontalDirection().getClockWise().getAxis()); }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) {
            boolean swap = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
            return swap ? state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X) : state;
        }
    }

    /**
     * Slides the door below it sideways, the way the bottom of its wheel goes when its shaft turns, and back when the shaft turns the other way.
     * It goes as far as the door is wide.
     */
    public static final class Drive extends Machines.Turning implements Moving.Mover {
        private static final int LOOK_TICKS = 10;
        private static final double BLOCKS_PER_TURN = 1, LOAD_EMPTY = 2, LOAD_PER_BLOCK = 0.1, LOAD_RESTING = 0.5;
        private static final String SLIDE = "slide", RIGHT = "right", LEFT = "left", SIDE = "side";

        /** The way that it first opened, if nobody chose one. */
        private @Nullable Direction side;
        /** How far the door stands from where it closes, in blocks. */
        private int out;
        private int width;
        /** The way it slides now, or null. */
        private @Nullable Direction way;
        private @Nullable Moving moving;
        private boolean settled;
        private String trouble = "";

        Drive(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public Set<String> settingNames() { return Set.of(NAME, SLIDE); }
        @Override protected String kind() { return "door"; }
        @Override protected String state() { return out != 0 || moving != null ? "1" : "0"; }
        @Override public boolean accepts(ItemStack stack) { return MeleeItem.wrench(stack); }

        boolean moves() { return moving != null; }

        /** A wrench chooses which way it opens. */
        @Override
        public void insert(Player player, ItemStack stack) {
            if (out != 0 || moving != null) {
                player.displayClientMessage(Component.translatable("subvoid.door.close_first"), true);
                return;
            }
            Direction opens = opens();
            configure(SLIDE, opens == left() ? RIGHT : LEFT);
            player.displayClientMessage(Component.translatable("subvoid.door." + setting(SLIDE)), true);
        }

        /** Left and right are those of someone who looks at the drive's front. */
        private Direction left() { return getBlockState().getValue(MachineBlock.Facing.FACING).getClockWise(); }

        /** The way it opens, or null if it can still go either way. */
        private @Nullable Direction opens() {
            return switch (setting(SLIDE)) {
                case LEFT -> left();
                case RIGHT -> left().getOpposite();
                default -> side;
            };
        }

        /** The way its shaft pushes the door, or null while it stands still. */
        private @Nullable Direction pushes() {
            if (turning().rpm() == 0) return null;
            Direction front = getBlockState().getValue(MachineBlock.Facing.FACING);
            return Machines.clockwise(turning(), front) > 0 ? front.getCounterClockWise() : front.getClockWise();
        }

        private int home() { return worldPosition.get(left().getAxis()); }

        @Override public RotationSpec rotation(String port) { return new RotationSpec(0, 0, moving == null ? LOAD_RESTING : LOAD_EMPTY + LOAD_PER_BLOCK * moving.size()); }

        @Override
        public void rotated(String port, RotationResult result) {
            turning(result);
            active(result.rpm() != 0);
        }

        @Override
        protected void run(Outbox outbox) {
            if (!settled && !(settled = Moving.settled(this))) return;
            Direction before = way;
            // One that is too heavy hangs where it is.
            if (turning().state() != RotationResult.State.STALLED) way = pushes();
            if (moving != null && moving.isRemoved()) moving = null;
            if (moving != null || way == before && level.getGameTime() % LOOK_TICKS != 0) return;
            Direction opens = opens(), from = opens == null ? left() : opens;
            Welded load = Welds.welded(level, worldPosition.below().relative(from, out));
            trouble = Moving.fault((ServerLevel) level, load, worldPosition);
            if (!trouble.isEmpty() || way == null) return;
            IntSummaryStatistics reach = load.blocks().stream().mapToInt(b -> Convert.pos(b).get(way.getAxis())).summaryStatistics();
            if (out == 0) width = reach.getMax() - reach.getMin() + 1;
            int at = home() + out * from.getAxisDirection().getStep(), step = way.getAxisDirection().getStep();
            if (opens == null) {
                if (Moving.reach(this, null, way.getAxis(), load, at, step, at + step) == at) {
                    trouble = "something is in the way";
                    return;
                }
                side = way;
                changed();
            }
            if (out == (way == opens() ? width : 0)) return;
            moving = Moving.start(this, way.getAxis(), load, at, 0);
            level.playSound(null, worldPosition, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.4f, 0.6f);
        }

        @Override
        public @Nullable Integer goal() {
            if (way == null) return null;
            return home() + (way == opens() ? width * way.getAxisDirection().getStep() : 0);
        }

        @Override public double speed() { return way == null ? Pulleys.Pulley.SETTLE : Math.abs(turning().rpm()) * BLOCKS_PER_TURN / 1200; }
        @Override public void adopt(Moving found) { if (moving == null) moving = found; }
        @Override public void trouble(String what) { trouble = what; }

        @Override
        public void arrived(int at) {
            out = Math.abs(at - home());
            moving = null;
            changed();
        }

        @Override
        public String reading() {
            return (moving != null ? "moving" : out == 0 ? "closed" : out == width ? "open" : "partly open") + (trouble.isEmpty() ? "" : ", " + trouble) + ", " + super.reading();
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (side != null) tag.putString(SIDE, side.getName());
            tag.putInt("out", out);
            tag.putInt("width", width);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            side = Direction.byName(tag.getString(SIDE));
            out = tag.getInt("out");
            width = tag.getInt("width");
        }
    }
}
