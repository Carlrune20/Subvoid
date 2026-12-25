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
import subvoid.api.Frame;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;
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

    /** Slides the door below it to one side, by the door's own width. Without power the door stays where it is, unless a shaft at the back turns it. */
    public static final class Drive extends MachineBlockEntity implements Moving.Mover {
        private static final int LOOK_TICKS = 10, TICKS_PER_BLOCK = 8;
        private static final long MOVING = 300_000, RESTING = 5_000;
        private static final double BLOCKS_PER_TURN = 1, LOAD_EMPTY = 2, LOAD_PER_BLOCK = 0.1, LOAD_RESTING = 0.5;
        private static final String SLIDE = "slide", RIGHT = "right";

        private boolean open;
        /** How far the door stands from where it closes, in blocks. */
        private int out;
        private int width;
        private double share;
        private RotationResult turning = RotationResult.IDLE;
        private @Nullable Moving moving;
        private String trouble = "";

        Drive(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public Set<String> settingNames() { return Set.of(NAME, SLIDE); }
        @Override protected String kind() { return "door"; }
        @Override protected String state() { return open ? "1" : "0"; }
        @Override public boolean usable() { return true; }

        @Override
        public void use(Player player) {
            if (out != 0 || moving != null) {
                player.displayClientMessage(Component.translatable("subvoid.door.close_first"), true);
                return;
            }
            configure(SLIDE, setting(SLIDE).equals(RIGHT) ? "" : RIGHT);
            player.displayClientMessage(Component.translatable("subvoid.door." + (setting(SLIDE).equals(RIGHT) ? RIGHT : "left")), true);
        }

        /** The way it opens. Left and right are those of someone who looks at the drive's front. */
        private Direction way() {
            Direction facing = getBlockState().getValue(MachineBlock.Facing.FACING);
            return setting(SLIDE).equals(RIGHT) ? facing.getCounterClockWise() : facing.getClockWise();
        }

        private int home() { return worldPosition.get(way().getAxis()); }

        private long wants() { return moving == null ? RESTING : MOVING; }

        @Override public PowerSpec power(String port) { return port.equals("power") ? PowerSpec.load(wants(), 0) : PowerSpec.NONE; }
        @Override public void powered(String port, PowerResult result) { if (port.equals("power")) share = (double) result.received() / wants(); }

        @Override public RotationSpec rotation(String port) { return new RotationSpec(0, 0, moving == null ? LOAD_RESTING : LOAD_EMPTY + LOAD_PER_BLOCK * moving.size()); }
        @Override public void rotated(String port, RotationResult result) { turning = result; }

        @Override
        public void receive(String port, Frame frame) {
            if (!frame.topic().equals(Frame.SET) || Machines.isOn(frame) == open) return;
            open = !open;
            changed();
        }

        @Override
        protected void run(Outbox outbox) {
            active(share >= 0.5);
            // Someone turns it by hand. Clockwise from behind opens it.
            int way = Crank.way(turning, getBlockState().getValue(MachineBlock.Facing.FACING));
            if (way != 0 && open != way > 0) {
                open = !open;
                changed();
            }
            if (moving != null && moving.isRemoved()) moving = null;
            if (moving != null) return;
            boolean there = open == (out != 0);
            if (there && level.getGameTime() % LOOK_TICKS != 0) return;
            Direction side = way();
            Welded load = Welds.welded(level, worldPosition.below().relative(side, out));
            trouble = Moving.fault((ServerLevel) level, load, worldPosition);
            if (!trouble.isEmpty()) return;
            IntSummaryStatistics reach = load.blocks().stream().mapToInt(b -> Convert.pos(b).get(side.getAxis())).summaryStatistics();
            if (out == 0) width = reach.getMax() - reach.getMin() + 1;
            if (there || speed() == 0) return;
            moving = Moving.start(this, side.getAxis(), load, home() + out * side.getAxisDirection().getStep(), 0);
            level.playSound(null, worldPosition, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.4f, 0.6f);
        }

        @Override public Integer goal() { return home() + (open ? width * way().getAxisDirection().getStep() : 0); }
        @Override public double speed() { return Math.max(share >= 0.5 ? Math.min(share, 1) / TICKS_PER_BLOCK : 0, Math.abs(turning.rpm()) * BLOCKS_PER_TURN / 1200); }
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
            return (moving != null ? "moving" : out == 0 ? "closed" : "open") + (trouble.isEmpty() ? "" : ", " + trouble) + (share < 0.5 ? ", no power" : "") + (turning.hand() ? ", turned by hand" : "");
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putBoolean("open", open);
            tag.putInt("out", out);
            tag.putInt("width", width);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            open = tag.getBoolean("open");
            out = tag.getInt("out");
            width = tag.getInt("width");
        }
    }
}
