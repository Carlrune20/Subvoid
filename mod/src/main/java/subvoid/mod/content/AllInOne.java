package subvoid.mod.content;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.sim.hardware.Housing;
import subvoid.sim.hardware.Part;

/** A computer with a screen and a keyboard of its own. */
public abstract class AllInOne extends ComputerMachine implements ScreenView.Source {
    /** Clients hear about changes at most this often, in ticks. */
    static final int SYNC_TICKS = 2;
    private long sent = -1;
    /** On a client, what the screen shows. */
    private ScreenView view = ScreenView.OFF;

    AllInOne(BlockPos pos, BlockState state, Housing housing, Part... usual) { super(pos, state, housing, usual); }

    /** The color of its letters. */
    abstract int color();

    /** Whether someone could see something on it if it is on. */
    abstract boolean visible();

    /** Clients see something else from now on. */
    final void redraw() { sent = -1; }

    @Override
    protected void run(Outbox outbox) {
        super.run(outbox);
        if (sent == computer.version() || level.getGameTime() % SYNC_TICKS != 0) return;
        sent = computer.version();
        sync();
    }

    @Override public final ScreenView view() { return view; }

    /** What it shows, as the server has it. */
    public final ScreenView current() { return computer.on() && visible() ? ScreenView.of(computer, color()) : ScreenView.OFF; }

    @Override protected void writeClient(CompoundTag tag) { current().write(tag); }

    @Override protected void readClient(CompoundTag tag) { view = ScreenView.read(tag); }
}
