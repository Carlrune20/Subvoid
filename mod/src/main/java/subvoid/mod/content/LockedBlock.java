package subvoid.mod.content;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import subvoid.api.Port;

/** The block of a {@link Locker}, which shows how its lock is doing. */
public class LockedBlock extends MachineBlock.Facing {
    /** How a lock looks. An electronic one without power is dark, whether it is shut or not. */
    public enum Lock implements StringRepresentable {
        NONE, DARK, LOCKED, OPEN;

        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    public static final EnumProperty<Lock> LOCK = EnumProperty.create("lock", Lock.class);
    /** How full a fridge looks. */
    public static final IntegerProperty VIALS = IntegerProperty.create("vials", 0, 3);

    private static final AABB FULL = new AABB(0, 0, 0, 16, 16, 16);

    @SuppressWarnings("this-escape")
    public LockedBlock(Properties properties, Locker.Kind kind, Port... ports) {
        super(properties, (pos, state) -> new Locker(pos, state, kind), FULL, ports);
        registerDefaultState(defaultBlockState().setValue(LOCK, Lock.NONE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LOCK);
    }

    /** The same block with its lock like this. */
    BlockState with(BlockState state, Lock lock, int vials) { return state.setValue(LOCK, lock); }

    /** What is locked cannot be dug up either. */
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) { return level.getBlockEntity(pos) instanceof Locker locker && locker.shut() ? 0 : super.getDestroyProgress(state, player, level, pos); }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) { return AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(pos)); }

    /** It has vials in it. */
    static final class Fridge extends LockedBlock {
        Fridge(Properties properties, Port... ports) {
            super(properties, Locker.Kind.FRIDGE, ports);
            registerDefaultState(defaultBlockState().setValue(VIALS, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(VIALS);
        }

        @Override BlockState with(BlockState state, Lock lock, int vials) { return super.with(state, lock, vials).setValue(VIALS, vials); }
    }
}
