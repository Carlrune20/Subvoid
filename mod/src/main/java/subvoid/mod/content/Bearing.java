package subvoid.mod.content;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Welds;

/** Turns whatever is welded together in front of it, exactly as its shaft turns. */
public final class Bearing extends Machines.Turning {
    private static final double LOAD_RESTING = 0.5, LOAD_EMPTY = 2, LOAD_PER_BLOCK = 0.1;
    private static final int LOOK_TICKS = 10, REPORT_TICKS = 5, LOST_TICKS = 40;
    /** It takes a few ticks to pick its load up. This much faster than the shaft it makes up for them. */
    private static final double HURRY = 2;
    /** Something that stops this close to a quarter turn goes there, in degrees. So does something within its last tick. */
    private static final double SNAP = 2;

    private static final String LEANS = "something is in the way";

    /** Where its load rests, in degrees from where it was built. */
    private double angle;
    /** Where its load should be while it is loose, which is how far the shaft has turned. */
    private double due;
    /** Degrees a tick, below 0 for the other way around. Then how fast it was when it last turned, and which way: 1 or -1. */
    private double rate, pace, way = 1;
    /** The way it cannot go on, because its load leans on something. 1, -1 or 0. */
    private int leaning;
    private @Nullable Swinging load;
    /** Whether the load is out of the world, even if it has not been found again after a restart. */
    private boolean out;
    private int lost, size;
    /** Whether nothing is in front of it, on a client. */
    private boolean empty = true;
    private long told;
    private String trouble = "";

    Bearing(BlockPos pos, BlockState state) { super(pos, state); }

    /** The way its front points. */
    public Direction front() { return front(getBlockState()); }

    static Direction front(BlockState state) {
        return switch (state.getValue(MachineBlock.Mounted.FACE)) {
            case FLOOR -> Direction.UP;
            case CEILING -> Direction.DOWN;
            case WALL -> state.getValue(MachineBlock.Facing.FACING);
        };
    }

    @Override public Set<String> settingNames() { return Set.of(NAME); }

    /** How far its plate turns each tick, in degrees clockwise for someone who looks at it. */
    private double rate() { return -Machines.clockwise(turning(), front()) * DEGREES; }

    double goal() { return due; }

    /** Degrees a tick. */
    double speed() { return pace * HURRY; }

    /** Whether its shaft stands still. One that is too heavy to turn is still at it. */
    boolean resting() { return rate == 0 && turning().state() != RotationResult.State.STALLED; }

    void adopt(Swinging found) {
        load = found;
        size = found.size();
        out = true;
        lost = 0;
    }

    void trouble(String what) { trouble = what; }

    /** Something is in the way, so the shaft slips. */
    void stopped(double at, double way) {
        due = at;
        leaning = (int) Math.signum(way);
    }

    void unwind(double turns) { due -= turns; }

    /** The load is ordinary blocks again. */
    void arrived() {
        if (load != null) angle = Math.rint(load.angle() * 1000) / 1000 % 360;
        due = angle;
        load = null;
        out = false;
        changed();
        sync();
    }

    @Override
    protected void run(Outbox outbox) {
        double before = rate;
        rate = rate();
        if (rate != 0) {
            pace = Math.abs(rate);
            way = Math.signum(rate);
        }
        if (leaning != 0 && Math.signum(rate) != leaning) leaning = 0;
        if (load == null || level.getGameTime() % REPORT_TICKS == 0) told = Math.round((load == null ? angle : load.angle()) % 360);
        if (load != null && load.isRemoved()) {
            out = !load.getRemovalReason().shouldDestroy();
            load = null;
        }
        if (out && load == null) {
            // It comes back a little later than this block after a restart.
            if (((ServerLevel) level).areEntitiesLoaded(new ChunkPos(worldPosition).toLong()) && ++lost > LOST_TICKS) out = false;
            return;
        }
        if (load != null) {
            due += rate;
            // A gearshift stops after a whole tick, which can be a little too late.
            double quarter = Math.rint(due / 90) * 90, past = (due - quarter) * way;
            if (resting() && past > -SNAP && past < Math.max(pace, SNAP)) due = quarter;
            return;
        }
        if (Math.signum(rate) == Math.signum(before) && level.getGameTime() % LOOK_TICKS != 0) return;
        Welded welded = look();
        // The next load starts from where it is built.
        if (size == 0) angle = 0;
        if (rate == 0 || size == 0 || !trouble.isEmpty()) return;
        if (leaning != 0) {
            if (Swinging.pressed(this, welded, rate)) {
                trouble = LEANS;
                return;
            }
            leaning = 0;
        }
        load = Swinging.start(this, welded, angle);
        due = angle + rate;
        out = true;
        changed();
    }

    /** Finds the load in front, and what keeps it from moving. */
    private Welded look() {
        Welded welded = Welds.welded(level, worldPosition.relative(front()));
        size = welded.blocks().size();
        trouble = size == 0 ? "" : Moving.fault((ServerLevel) level, welded, worldPosition);
        if (empty != (size == 0)) {
            empty = !empty;
            sync();
        }
        return welded;
    }

    /** What it turns, if that is loose. */
    public @Nullable Swinging load() { return load; }

    /** Whether its load hangs at an angle or is turning, so that this block has to stay where it is. */
    boolean busy() { return out; }

    @Override
    public RotationSpec rotation(String port) { return new RotationSpec(0, 0, load != null && !resting() ? LOAD_EMPTY + LOAD_PER_BLOCK * size : LOAD_RESTING); }

    @Override public void rotated(String port, RotationResult result) { turning(result); }

    @Override protected String state() { return String.valueOf(told); }

    @Override
    public String reading() {
        return "at " + told + " degrees, " + (size == 0 ? "" : size + (size == 1 ? " block, " : " blocks, ")) + (trouble.isEmpty() ? "" : trouble + ", ") + super.reading();
    }

    /** The angle to draw its plate at. */
    public double shown(float partialTick) {
        // With nothing on it, the plate turns by itself.
        if (empty) return -Machines.clockwise(front()) * ((level.getGameTime() % 24_000 + partialTick) * rpm() * DEGREES % 360);
        return level.getEntitiesOfClass(Swinging.class, new AABB(worldPosition), s -> s.bearing().equals(worldPosition)).stream().mapToDouble(s -> s.angle(partialTick)).findFirst().orElse(angle);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putDouble("angle", load == null ? angle : load.angle() % 360);
        if (load != null) tag.putDouble("due", due);
        tag.putDouble("pace", pace);
        tag.putInt("leaning", leaning);
        tag.putBoolean("out", out);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        angle = tag.getDouble("angle");
        due = tag.contains("due") ? tag.getDouble("due") : angle;
        pace = tag.getDouble("pace");
        leaning = tag.getInt("leaning");
        out = tag.getBoolean("out");
    }

    @Override
    protected void writeClient(CompoundTag tag) {
        super.writeClient(tag);
        tag.putDouble("angle", angle);
        tag.putBoolean("empty", empty);
    }

    @Override
    protected void readClient(CompoundTag tag) {
        super.readClient(tag);
        angle = tag.getDouble("angle");
        empty = tag.getBoolean("empty");
    }
}
