package subvoid.mod.content;

import java.util.List;
import java.util.Locale;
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

/** The Phase 1 test machines. Power is in milliwatts and stored energy in millijoules. */
final class Machines {
    private static final int TICKS = 20;
    private static final String SET = "set";

    private Machines() {}

    private static String watts(long milliwatts) { return String.format(Locale.ROOT, "%.0f W", milliwatts / 1000.0); }

    /** An endless generator, switched by hand. */
    static final class Generator extends MachineBlockEntity {
        private static final long SUPPLY = 500_000;
        private long supplied;

        Generator(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public boolean usable() { return true; }
        @Override public void use() { active(!active()); }
        @Override public PowerSpec power(String port) { return active() ? PowerSpec.source(SUPPLY) : PowerSpec.NONE; }
        @Override public void powered(String port, PowerResult result) { supplied = result.supplied(); }
        @Override public String reading() { return active() ? watts(supplied) + " of " + watts(SUPPLY) : "off"; }
    }

    static final class Battery extends MachineBlockEntity {
        private static final long CAPACITY = 200_000_000, RATE = 1_000_000;
        private long stored, flow;

        Battery(BlockPos pos, BlockState state) { super(pos, state); }

        @Override
        public PowerSpec power(String port) { return PowerSpec.battery(Math.min(RATE, stored * TICKS), Math.min(RATE, (CAPACITY - stored) * TICKS)); }

        @Override
        public void powered(String port, PowerResult result) {
            flow = result.charged();
            if (flow == 0) return;
            // Rounds down both ways, so rounding never creates energy.
            stored += Math.floorDiv(flow, TICKS);
            level.blockEntityChanged(worldPosition);
            active(stored > 0);
        }

        @Override public String reading() { return stored / 1_000_000 + " of " + CAPACITY / 1_000_000 + " kJ, " + watts(flow); }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putLong("stored", stored);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            stored = Math.clamp(tag.getLong("stored"), 0, CAPACITY);
        }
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
    private abstract static class Load extends MachineBlockEntity {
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
            if (!frame.topic().equals(SET) || frame.body().equals("1") == enabled) return;
            enabled = !enabled;
            level.blockEntityChanged(worldPosition);
        }

        @Override public PowerSpec power(String port) { return enabled && port.equals("power") ? PowerSpec.load(demand, 0) : PowerSpec.NONE; }

        @Override
        public void powered(String port, PowerResult result) {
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

    /** Turns power into rotation. Short of power, it loses torque before it stops. */
    static final class Motor extends Load {
        private static final double RPM = 180, TORQUE = 20;
        private RotationResult turning = RotationResult.IDLE;

        Motor(BlockPos pos, BlockState state) { super(pos, state, 400_000); }

        @Override public RotationSpec rotation(String port) { return share() > 0 ? new RotationSpec(RPM, TORQUE * share(), 0) : RotationSpec.NONE; }
        @Override public void rotated(String port, RotationResult result) { turning = result; }
        @Override public String reading() { return super.reading() + ", " + turn(turning); }
    }

    static final class Switch extends MachineBlockEntity {
        private int wait;

        Switch(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public boolean usable() { return true; }

        @Override
        public void use() {
            active(!active());
            wait = 0;
        }

        /** Repeats its setting every second, so machines connected later still hear it. */
        @Override
        public void control(Outbox outbox) {
            if (wait-- > 0) return;
            wait = TICKS - 1;
            outbox.send("data", new Frame(address(), Frame.EVERYONE, SET, active() ? "1" : "0"));
        }

        @Override public String reading() { return active() ? "on" : "off"; }
    }

    /** Passes rotation between its two ends, changing speed by a fixed ratio. */
    static final class Gears extends MachineBlockEntity {
        private final String from, to;
        private final double ratio;
        private RotationResult turning = RotationResult.IDLE;

        private Gears(BlockPos pos, BlockState state, String from, String to, double ratio) {
            super(pos, state);
            this.from = from;
            this.to = to;
            this.ratio = ratio;
        }

        static Gears shaft(BlockPos pos, BlockState state) { return new Gears(pos, state, "a", "b", 1); }

        static Gears gearbox(BlockPos pos, BlockState state) { return new Gears(pos, state, "back", "front", 2); }

        @Override public List<Join> joins() { return List.of(Join.gear(from, to, ratio)); }
        @Override public void rotated(String port, RotationResult result) { if (port.equals(to)) turning = result; }
        @Override public String reading() { return turn(turning); }
    }

    static final class Fan extends MachineBlockEntity {
        private RotationResult turning = RotationResult.IDLE;

        Fan(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public RotationSpec rotation(String port) { return new RotationSpec(0, 0, 8); }

        @Override
        public void rotated(String port, RotationResult result) {
            turning = result;
            active(result.rpm() != 0);
        }

        @Override public String reading() { return turn(turning); }
    }

    private static String turn(RotationResult r) {
        return String.format(Locale.ROOT, "%.0f rpm, %.0f%% load, %s", r.rpm(), r.effort() * 100, r.state().name().toLowerCase(Locale.ROOT));
    }
}
