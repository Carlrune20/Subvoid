package subvoid.mod.content;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.api.Machine;
import subvoid.api.Port;
import subvoid.mod.Convert;
import subvoid.mod.wiring.LevelNetwork;

/** Connects one machine to its world's bus network while its chunk is loaded. */
public abstract class MachineBlockEntity extends BlockEntity implements Machine {
    private final List<Port> ports;

    protected MachineBlockEntity(BlockPos pos, BlockState state) {
        super(Content.MACHINE.get(), pos, state);
        ports = ((MachineBlock) state.getBlock()).ports(state);
    }

    @Override
    public final List<Port> ports() { return ports; }

    @Override
    public String address() { return worldPosition.getX() + "," + worldPosition.getY() + "," + worldPosition.getZ(); }

    /** One line for the meter. */
    public abstract String reading();

    /** Whether a player can switch it by hand. */
    public boolean usable() { return false; }

    public void use() {}

    protected final boolean active() { return getBlockState().getValue(MachineBlock.Facing.ACTIVE); }

    protected final void active(boolean active) {
        if (active != active()) level.setBlock(worldPosition, getBlockState().setValue(MachineBlock.Facing.ACTIVE, active), Block.UPDATE_CLIENTS);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) LevelNetwork.of(server).bus.add(Convert.key(worldPosition), this);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        leave();
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        leave();
    }

    private void leave() {
        if (level instanceof ServerLevel server) LevelNetwork.of(server).bus.remove(Convert.key(worldPosition), this);
    }
}
