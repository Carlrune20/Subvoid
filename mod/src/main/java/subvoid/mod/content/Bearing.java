package subvoid.mod.content;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Frame;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Welds;

/** Turns whatever is welded together in front of it, to an angle or on and on. */
public final class Bearing extends Machines.Turning {
    private static final String OPEN = "open";
    /** What a click with an empty hand chooses from while sneaking. The first is the one a new bearing has. */
    private static final List<Integer> OPENINGS = List.of(90, 180, -90);
    /** How far it turns for each turn of its shaft, in degrees. */
    private static final double GEARING = 10;
    /** What a person can push without a shaft, and how fast, in degrees a tick. */
    private static final int HAND_BLOCKS = 64;
    private static final double HAND_SPEED = 1.5;
    private static final double LOAD_RESTING = 0.5, LOAD_EMPTY = 2, LOAD_PER_BLOCK = 0.1;
    private static final int LOOK_TICKS = 10, REPORT_TICKS = 5, LOST_TICKS = 40;

    /** Where its load is, in degrees from where it was when it was first turned. */
    private double angle;
    private @Nullable Double target;
    private boolean endless, byHand;
    private @Nullable Swinging load;
    /** Whether the load is out of the world, even if it has not been found again after a restart. */
    private boolean out;
    private int lost, size;
    private long told;
    private String trouble = "";
    /** The last order to the whole network. */
    private String heard = "";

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

    private int opening() { return setting(OPEN, OPENINGS.getFirst()); }

    @Override public Set<String> settingNames() { return Set.of(NAME, OPEN); }
    @Override public boolean usable() { return true; }

    /** Opens or closes, or stops what turns on and on. Someone who sneaks chooses how far it opens. */
    @Override
    public void use(Player player) {
        if (player.isSecondaryUseActive()) {
            int next = OPENINGS.get((OPENINGS.indexOf(opening()) + 1) % OPENINGS.size());
            configure(OPEN, next == OPENINGS.getFirst() ? "" : String.valueOf(next));
            player.displayClientMessage(Component.translatable("subvoid.bearing.open", next), true);
            return;
        }
        if (endless) stop();
        else go(Math.abs(target == null ? angle : target) < 0.5 ? opening() : 0);
        byHand = true;
        if (turning().rpm() == 0 && size > HAND_BLOCKS) player.displayClientMessage(Component.translatable("subvoid.bearing.heavy"), true);
    }

    @Override
    public void receive(String port, Frame frame) {
        if (!frame.topic().equals(Frame.SET)) return;
        String order = frame.body().strip().toLowerCase(Locale.ROOT);
        if (frame.to().equals(Frame.EVERYONE)) {
            // A switch repeats itself every second. That must not undo what came from someone else in the meantime.
            if (order.equals(heard)) return;
            heard = order;
        }
        switch (order) {
            // A switch says 1 and 0 to every machine on its network.
            case "1", "on" -> go(opening());
            case "0", "off" -> go(0);
            case "stop" -> stop();
            case "spin" -> {
                target = null;
                endless = true;
                changed();
            }
            default -> {
                try {
                    double to = Double.parseDouble(order);
                    if (Math.abs(to) <= 360) go(to);
                } catch (NumberFormatException e) {
                    // Not for a bearing.
                }
            }
        }
    }

    /** Follows people who turn its shaft. Clockwise from behind opens it. It stays where it is when they let go. */
    private void crank() {
        int way = Crank.way(turning(), front());
        double to = way > 0 ? opening() : 0;
        if (way != 0 && (endless || (target == null ? Math.abs((load == null ? angle : load.angle()) - to) > 0.5 : target != to))) go(to);
    }

    private void go(double to) {
        endless = false;
        target = to;
        changed();
    }

    private void stop() {
        if (load != null) go(load.angle());
        endless = false;
        if (load == null) target = null;
    }

    /** Where the load should be. */
    double goal() {
        if (endless) return turning().rpm() < 0 ? -Swinging.FOREVER : Swinging.FOREVER;
        return target != null ? target : load != null ? load.angle() : angle;
    }

    /** Degrees a tick. */
    double speed() {
        if (turning().rpm() != 0) return Math.abs(turning().rpm()) * GEARING / 1200;
        return byHand && !endless && size <= HAND_BLOCKS ? HAND_SPEED : 0;
    }

    void adopt(Swinging found) {
        load = found;
        size = found.size();
        out = true;
        lost = 0;
    }

    void trouble(String what) { trouble = what; }

    /** @param stands whether the load is ordinary blocks again */
    void arrived(boolean stands) {
        if (target == null && !stands) return;
        if (load != null) angle = load.angle() % 360;
        target = null;
        byHand = false;
        if (stands) {
            load = null;
            out = false;
        }
        changed();
        sync();
    }

    @Override
    protected void run(Outbox outbox) {
        crank();
        if (load == null || level.getGameTime() % REPORT_TICKS == 0) told = Math.round(load == null ? angle : load.angle());
        if (load != null && load.isRemoved()) {
            out = !load.getRemovalReason().shouldDestroy();
            load = null;
        }
        if (out && load == null) {
            // It comes back a little later than this block after a restart.
            if (((ServerLevel) level).areEntitiesLoaded(new ChunkPos(worldPosition).toLong()) && ++lost > LOST_TICKS) out = false;
            return;
        }
        if (load != null || !endless && target == null && level.getGameTime() % LOOK_TICKS != 0) return;
        Welded welded = look();
        if (size == 0) {
            // The next load starts from where it is built.
            angle = 0;
            target = null;
            return;
        }
        if (target != null && target == angle) target = null;
        if (target == null && !endless || !trouble.isEmpty() || speed() == 0) return;
        load = Swinging.start(this, welded, angle);
        out = true;
        changed();
    }

    /** Finds the load in front, and what keeps it from moving. */
    private Welded look() {
        Welded welded = Welds.welded(level, worldPosition.relative(front()));
        size = welded.blocks().size();
        trouble = Moving.fault((ServerLevel) level, welded, worldPosition);
        return welded;
    }

    /** Whether its load hangs at an angle or is turning, so that this block has to stay where it is. */
    boolean busy() { return out; }

    @Override
    public RotationSpec rotation(String port) { return new RotationSpec(0, 0, load != null && load.turning() ? LOAD_EMPTY + LOAD_PER_BLOCK * size : LOAD_RESTING); }

    @Override public void rotated(String port, RotationResult result) { turning(result); }

    @Override protected String state() { return String.valueOf(told); }

    @Override
    public String reading() {
        return "at " + told + " degrees, " + (size == 0 ? "" : size + (size == 1 ? " block, " : " blocks, ")) + (trouble.isEmpty() ? "" : trouble + ", ") + super.reading();
    }

    /** The angle to draw its plate at. */
    public double shown(float partialTick) {
        return level.getEntitiesOfClass(Swinging.class, new AABB(worldPosition), s -> s.bearing().equals(worldPosition)).stream().mapToDouble(s -> s.angle(partialTick)).findFirst().orElse(angle);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putDouble("angle", load == null ? angle : load.angle() % 360);
        if (target != null) tag.putDouble("target", target);
        tag.putBoolean("endless", endless);
        tag.putBoolean("by_hand", byHand);
        tag.putBoolean("out", out);
        tag.putString("heard", heard);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        angle = tag.getDouble("angle");
        target = tag.contains("target") ? tag.getDouble("target") : null;
        endless = tag.getBoolean("endless");
        byHand = tag.getBoolean("by_hand");
        out = tag.getBoolean("out");
        heard = tag.getString("heard");
    }

    @Override
    protected void writeClient(CompoundTag tag) {
        super.writeClient(tag);
        tag.putDouble("angle", angle);
    }

    @Override
    protected void readClient(CompoundTag tag) {
        super.readClient(tag);
        angle = tag.getDouble("angle");
    }
}
