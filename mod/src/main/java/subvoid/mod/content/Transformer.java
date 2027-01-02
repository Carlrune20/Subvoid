package subvoid.mod.content;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.mod.grid.Grid;

/**
 * Joins ordinary wires to the high-voltage cables on the clamps above it. It takes what is left over on its wires, and gives when they are short. Inside a site it
 * is on the underground cable of that site too, without any clamp.
 */
public final class Transformer extends MachineBlockEntity {
    /** The most that goes through it, in milliwatts, and what it holds for the next moment, in milliwatts times ticks. */
    public static final long MOST = 40_000_000, HOLDS = 100 * MOST;
    /** Where its clamps can be: blocks to each side, and up. */
    private static final int SIDE = 2, UP = 5;
    /** How much of the newest tick is in what it remembers as usual. */
    private static final double FRESH = 1 / 200.0;

    private long stored = -1;
    private long flow;
    private double usual;
    private int age;

    Transformer(BlockPos pos, BlockState state) { super(pos, state); }

    public long stored() { return Math.max(0, stored); }

    /** The grid shares between everything on the same cables. */
    public void stored(long amount) {
        if (amount == stored) return;
        stored = Math.clamp(amount, 0, HOLDS);
        setChanged();
    }

    /** Ticks since its land was loaded. */
    public int age() { return age; }

    /** What it usually took from its wires lately, in milliwatts. */
    public double usual() { return usual; }

    /** The clamps that belong to it. */
    public List<BlockPos> clamps() {
        return BlockPos.betweenClosedStream(worldPosition.offset(-SIDE, 0, -SIDE), worldPosition.offset(SIDE, UP, SIDE)).filter(at -> level.hasChunk(at.getX() >> 4, at.getZ() >> 4) && level.getBlockState(at).is(HighVoltage.CLAMP.get())).map(BlockPos::immutable).toList();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) {
            Grid grid = Grid.of(server);
            // The ones that the world made are full from the start
            if (stored < 0) stored = grid.planned(worldPosition) ? HOLDS : 0;
            grid.join(this);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level instanceof ServerLevel server) Grid.of(server).leave(this);
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level instanceof ServerLevel server) Grid.of(server).leave(this);
    }

    @Override protected void broken() { Grid.of((ServerLevel) level).broken(this); }

    @Override
    protected void run(Outbox outbox) {
        age++;
        usual += (flow - usual) * FRESH;
        active(stored() > 0);
    }

    @Override public PowerSpec power(String port) { return PowerSpec.battery(Math.min(stored(), MOST), Math.min(HOLDS - stored(), MOST)); }

    @Override
    public void powered(String port, PowerResult result) {
        flow = result.charged();
        if (flow != 0) stored(stored() + flow);
    }

    @Override
    public String reading() {
        boolean live = level instanceof ServerLevel server && Grid.of(server).live(this);
        return (live ? "Grid is live" : "Grid is dead") + ", " + (flow > 0 ? "sends out " : "takes in ") + Machines.watts(Math.abs(flow));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLong("stored", stored);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("stored")) stored = tag.getLong("stored");
    }
}
