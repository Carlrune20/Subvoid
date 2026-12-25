package subvoid.mod.content;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.api.Frame;
import subvoid.api.Join;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;

/** Machines for power, rotation and light. Power is in milliwatts and stored energy in millijoules, which people see in mAh. */
final class Machines {
    private static final int TICKS = 20;

    private Machines() {}

    /** Whether a frame asks for on rather than off. */
    static boolean isOn(Frame frame) { return !frame.body().equals("0") && !frame.body().isEmpty(); }

    /** 1 if a positive speed is clockwise for someone behind something that faces this way, and -1 if it is not. */
    static int clockwise(Direction front) { return front.getAxisDirection().getStep(); }

    /** The speed of a shaft, above 0 if it turns clockwise for someone behind a machine with this front. */
    static double clockwise(RotationResult turning, Direction front) { return turning.rpm() * clockwise(front); }

    static String watts(long milliwatts) { return String.format(Locale.ROOT, "%.0f W", milliwatts / 1000.0); }

    /** Something that kept working, or would have, while its chunk was unloaded. It makes up for the time when it returns. */
    abstract static class Lasting extends MachineBlockEntity {
        /** Longest absence that counts: one Minecraft day. */
        private static final int MAX_ABSENCE = 24_000;
        private int owed;
        private Long lastSeen;

        Lasting(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public final int owed() { return owed; }

        @Override
        public final void repaid(int ticks) {
            owed = Math.max(0, owed - ticks);
            changed();
        }

        @Override
        public void onLoad() {
            super.onLoad();
            if (lastSeen != null && level != null) owed = Math.clamp(owed + level.getGameTime() - lastSeen, 0, MAX_ABSENCE);
            lastSeen = null;
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt("owed", owed);
            if (level != null) tag.putLong("seen", level.getGameTime());
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            owed = Math.clamp(tag.getInt("owed"), 0, MAX_ABSENCE);
            lastSeen = tag.contains("seen") ? tag.getLong("seen") : null;
        }
    }

    /** Burns fuel. It runs at the same rate whatever the load, and is switched by hand or by data. */
    static final class Generator extends Lasting {
        private static final long SUPPLY = 500_000;
        /** Ten minutes. */
        private static final int TANK = 12_000;
        private long supplied;
        private int fuel = TANK;

        Generator(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public Set<String> settingNames() { return Set.of(NAME, "fuel"); }
        @Override public boolean usable() { return true; }
        @Override public void use() { active(!active() && fuel > 0); }
        @Override public boolean accepts(ItemStack stack) { return stack.is(Content.FUEL_CAN); }

        @Override
        public void insert(Player player, ItemStack stack) {
            if (fuel == TANK) return;
            fuel = Math.min(TANK, fuel + TANK / 2);
            stack.consume(1, player);
            changed();
        }

        @Override public void receive(String port, Frame frame) { if (frame.topic().equals(Frame.SET)) active(isOn(frame) && fuel > 0); }
        @Override public PowerSpec power(String port) { return active() && port.equals("power") && fuel > 0 ? PowerSpec.source(SUPPLY) : PowerSpec.NONE; }

        @Override
        public void powered(String port, PowerResult result) {
            if (!port.equals("power")) return;
            supplied = result.supplied();
            if (!active()) return;
            if (fuel > 0) fuel--;
            changed();
            if (fuel == 0) active(false);
        }

        @Override
        public String reading() {
            String tank = fuel == 0 ? "no fuel" : "fuel " + Math.ceilDiv(fuel * 100, TANK) + "%";
            return (active() ? watts(supplied) + " of " + watts(SUPPLY) : "off") + ", " + tank;
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt("fuel", fuel);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            fuel = tag.contains("fuel") ? Math.clamp(tag.getInt("fuel"), 0, TANK) : Math.clamp(setting("fuel", 100), 0, 100) * TANK / 100;
        }
    }

    static final class Battery extends Lasting {
        private static final long CAPACITY = 5_000 * Crystal.MAH, RATE = 1_000_000;
        private long stored, flow;

        Battery(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public Set<String> settingNames() { return Set.of("charge"); }

        @Override
        public PowerSpec power(String port) { return PowerSpec.battery(Math.min(RATE, stored * TICKS), Math.min(RATE, (CAPACITY - stored) * TICKS)); }

        @Override
        public void powered(String port, PowerResult result) {
            flow = result.charged();
            if (flow == 0) return;
            // Rounds down both ways, so rounding never creates energy.
            stored = Math.clamp(stored + Math.floorDiv(flow, TICKS), 0, CAPACITY);
            changed();
            active(stored > 0);
        }

        @Override public String reading() { return Crystal.mah(stored, CAPACITY) + ", " + watts(flow); }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putLong("stored", stored);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            stored = tag.contains("stored") ? Math.clamp(tag.getLong("stored"), 0, CAPACITY) : Math.clamp(setting("charge", 0), 0, 100) * (CAPACITY / 100);
        }
    }

    /** Passes power until too much is asked of it for a second. Then it opens, which saves the wires, until someone resets it. */
    static final class Breaker extends MachineBlockEntity {
        private static final long LIMIT = 1_000_000;
        private static final int PATIENCE = 20;
        private int strain;
        private boolean tripped;

        Breaker(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public Set<String> settingNames() { return Set.of(NAME, "limit"); }
        @Override public List<Join> joins() { return active() ? List.of(Join.limited("in", "out", Math.max(1, setting("limit", 1000)) * 1000L)) : List.of(); }
        @Override public boolean usable() { return true; }
        @Override public void use() { turn(!active()); }
        @Override public void receive(String port, Frame frame) { if (frame.topic().equals(Frame.SET)) turn(isOn(frame)); }

        private void turn(boolean on) {
            tripped = false;
            strain = 0;
            if (on == active()) return;
            active(on);
            rejoin();
        }

        @Override
        public void overloaded(Join join) {
            // Counts up by two, and down by one each tick.
            strain += 2;
            if (strain < 2 * PATIENCE) return;
            turn(false);
            tripped = true;
            level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.6f, 0.6f);
        }

        @Override protected void run(Outbox outbox) { if (strain > 0) strain--; }
        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putBoolean("tripped", tripped);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            tripped = tag.getBoolean("tripped");
        }

        @Override public String reading() { return (active() ? "closed" : tripped ? "tripped" : "open") + ", limit " + setting("limit", 1000) + " W"; }
    }

    /** Connects power wires on any of its faces. */
    static final class Junction extends MachineBlockEntity {
        Junction(BlockPos pos, BlockState state) { super(pos, state); }

        @Override
        public List<Join> joins() {
            return ports().stream().skip(1).map(port -> Join.direct(ports().getFirst().name(), port.name())).toList();
        }

        @Override public String reading() { return "junction"; }
    }

    /** Something that uses power and can be switched over a data wire. It stays on if nothing tells it otherwise. */
    abstract static class Load extends MachineBlockEntity {
        private final long demand;
        private boolean enabled = true;
        private long received;

        Load(BlockPos pos, BlockState state, long demand) {
            super(pos, state);
            this.demand = demand;
        }

        /** Share of the power it wants that it is getting, 0 to 1. */
        final double share() { return enabled ? (double) received / demand : 0; }

        @Override
        public void receive(String port, Frame frame) {
            if (!frame.topic().equals(Frame.SET) || isOn(frame) == enabled) return;
            enabled = !enabled;
            changed();
        }

        @Override public PowerSpec power(String port) { return enabled && port.equals("power") ? PowerSpec.load(demand, 0) : PowerSpec.NONE; }

        @Override
        public void powered(String port, PowerResult result) {
            if (!port.equals("power")) return;
            received = result.received();
            active(share() >= 0.5);
        }

        @Override public String reading() { return enabled ? watts(received) + " of " + watts(demand) : "switched off"; }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putBoolean("disabled", !enabled);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            enabled = !tag.getBoolean("disabled");
        }
    }

    static final class Lamp extends Load {
        Lamp(BlockPos pos, BlockState state) { super(pos, state, 60_000); }
    }

    static final class CeilingLight extends Load {
        CeilingLight(BlockPos pos, BlockState state) { super(pos, state, 40_000); }
    }

    /** Charges while the power is on, and shines from its own small battery when the power fails. */
    static final class EmergencyLight extends MachineBlockEntity {
        private static final long CHARGING = 10_000;
        /** Three minutes. */
        private static final int CAPACITY = 3600;
        private int stored = CAPACITY;
        private boolean powered;

        EmergencyLight(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public PowerSpec power(String port) { return PowerSpec.load(CHARGING, 0); }

        @Override
        public void powered(String port, PowerResult result) {
            powered = result.received() * 2 >= CHARGING;
            int before = stored;
            stored = Math.clamp(stored + (powered ? 2 : -1), 0, CAPACITY);
            if (stored != before) changed();
            active(!powered && stored > 0);
        }

        @Override public String reading() { return (powered ? "standing by" : stored > 0 ? "on" : "empty") + ", " + stored * 100 / CAPACITY + "%"; }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt("stored", stored);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            if (tag.contains("stored")) stored = Math.clamp(tag.getInt("stored"), 0, CAPACITY);
        }
    }

    /** A machine that turns, which clients draw turning. */
    abstract static class Turning extends MachineBlockEntity implements Spinning {
        /** How far one turn a minute goes in a tick, in degrees. */
        static final double DEGREES = 360 / 1200.0;
        private RotationResult turning = RotationResult.IDLE;
        private double shown;

        Turning(BlockPos pos, BlockState state) { super(pos, state); }

        /** Call each tick with the result for the port whose speed is drawn. */
        final void turning(RotationResult result) {
            turning = result;
            if (result.rpm() == shown) return;
            shown = result.rpm();
            sync();
        }

        final RotationResult turning() { return turning; }

        @Override public final double rpm() { return shown; }
        @Override protected void writeClient(CompoundTag tag) { tag.putDouble("rpm", shown); }
        @Override protected void readClient(CompoundTag tag) { shown = tag.getDouble("rpm"); }
        @Override public String reading() { return turn(turning); }
    }

    /** Turns power into rotation, clockwise from behind. Short of power, it loses torque before it stops. */
    static final class Motor extends Load {
        private static final double RPM = 180, TORQUE = 20;
        private RotationResult turning = RotationResult.IDLE;

        Motor(BlockPos pos, BlockState state) { super(pos, state, 400_000); }

        @Override public RotationSpec rotation(String port) { return share() > 0 ? new RotationSpec(RPM * clockwise(getBlockState().getValue(MachineBlock.Facing.FACING)), TORQUE * share(), 0) : RotationSpec.NONE; }
        @Override public void rotated(String port, RotationResult result) { turning = result; }
        @Override public String reading() { return super.reading() + ", " + turn(turning); }
    }

    /** Tells machines on its network to be on or off. */
    static final class Switch extends MachineBlockEntity {
        private int wait;

        Switch(BlockPos pos, BlockState state) { super(pos, state); }

        /** Target is the name of the one machine it works. Without a target it works every machine on its network. */
        @Override public Set<String> settingNames() { return Set.of(NAME, "target"); }
        @Override public boolean usable() { return true; }

        @Override
        public void use() {
            active(!active());
            wait = 0;
        }

        /** Repeats its setting every second, so machines connected later still hear it. */
        @Override
        protected void run(Outbox outbox) {
            if (wait-- > 0) return;
            wait = TICKS - 1;
            outbox.send("data", new Frame(address(), setting("target").isEmpty() ? Frame.EVERYONE : setting("target"), Frame.SET, active() ? "1" : "0"));
        }

        @Override public String reading() { return active() ? "on" : "off"; }
    }

    /** Passes rotation between its two ends, changing speed by a fixed ratio. */
    static final class Gears extends Turning {
        private final String from, to;
        private final double ratio;

        private Gears(BlockPos pos, BlockState state, String from, String to, double ratio) {
            super(pos, state);
            this.from = from;
            this.to = to;
            this.ratio = ratio;
        }

        static Gears shaft(BlockPos pos, BlockState state) { return new Gears(pos, state, "a", "b", 1); }

        static Gears gearbox(BlockPos pos, BlockState state) { return new Gears(pos, state, "back", "front", 2); }

        @Override public List<Join> joins() { return List.of(Join.gear(from, to, ratio)); }
        @Override public void rotated(String port, RotationResult result) { if (port.equals(to)) turning(result); }
    }

    static final class Fan extends Turning {
        Fan(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public RotationSpec rotation(String port) { return new RotationSpec(0, 0, 8); }

        @Override
        public void rotated(String port, RotationResult result) {
            turning(result);
            active(result.rpm() != 0);
        }
    }

    static String turn(RotationResult r) {
        return String.format(Locale.ROOT, "%.0f rpm, %.0f%% load, %s", r.rpm(), r.effort() * 100, r.state().name().toLowerCase(Locale.ROOT));
    }
}
