package subvoid.mod.content;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.api.Frame;
import subvoid.api.Join;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;

/**
 * Turns rotation into power. It takes only as much from its shaft as someone uses and the shaft can spare, so it slows nothing else down.
 * The shaft goes right through, and several can stand in a line.
 */
final class Dynamo extends Machines.Turning {
    /** Most load from its best speed on, in proportion to the speed below that, and what it takes to turn it alone, in stress units for each turn a minute. */
    static final double TORQUE = 800, BEST = 240, DRAG = 1;
    /** What it makes of one stress unit, in milliwatts. A motor needs 111 for one. */
    static final double YIELD = 100;
    /** Ten times what a usual wire carries. */
    static final long MOST = 20_000_000;
    /** Share of what the shafts can give that it leaves alone, and of the rest that it takes more each tick. Several on one shaft must not take the same twice. */
    private static final double RESERVE = 0.05, STEP = 0.125;

    private final Report report = new Report(this);
    /** Most of its load that it may use, in percent. */
    private int field = 100;
    /** Torque that it offers to use, and that it does use. */
    private double offered, used;
    private long supplied;

    Dynamo(BlockPos pos, BlockState state) { super(pos, state); }

    @Override public Set<String> settingNames() { return Set.of(NAME, "field"); }
    @Override public List<Join> joins() { return List.of(Join.direct("back", "front")); }

    @Override
    public void receive(String port, Frame frame) {
        Integer percent = Report.percent(frame);
        if (percent == null || percent == field) return;
        field = percent;
        changed();
    }

    @Override public PowerSpec power(String port) { return port.equals("power") && offered > 0 ? PowerSpec.source(Math.min(MOST, Math.round(offered * Math.abs(rpm()) * YIELD))) : PowerSpec.NONE; }

    @Override
    public void powered(String port, PowerResult result) {
        if (!port.equals("power")) return;
        supplied = result.supplied();
        used = rpm() == 0 ? 0 : supplied / YIELD / Math.abs(rpm());
    }

    @Override public RotationSpec rotation(String port) { return port.equals("front") ? new RotationSpec(0, 0, DRAG + used) : RotationSpec.NONE; }

    @Override
    public void rotated(String port, RotationResult result) {
        if (!port.equals("front")) return;
        turning(result);
        if (result.rpm() == 0) {
            offered = 0;
            return;
        }
        double spare = (result.capacity() * (1 - RESERVE) - result.stress()) / Math.abs(result.rpm());
        offered = Math.clamp(used + (spare > 0 ? spare * STEP : spare), 0, TORQUE * Math.min(1, Math.abs(result.rpm()) / BEST) * field / 100);
    }

    @Override
    protected void run(Outbox outbox) { if (level.getGameTime() % Machines.TICKS == 0) active(supplied > 0); }

    /** Watts, speed and how much of its load it may use. */
    @Override protected String state() { return report.of(() -> String.format(Locale.ROOT, "%.0f %.0f %d", supplied / 1000.0, Math.abs(rpm()), field)); }

    @Override public String reading() { return Machines.watts(supplied) + (field < 100 ? " at " + field + "% load" : "") + ", " + super.reading(); }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("field", field);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        field = Math.clamp(tag.contains("field") ? tag.getInt("field") : setting("field", 100), 0, 100);
    }
}
