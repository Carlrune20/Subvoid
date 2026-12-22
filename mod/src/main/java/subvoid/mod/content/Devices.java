package subvoid.mod.content;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import subvoid.api.Frame;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.Radio;
import subvoid.mod.wiring.LevelNetwork;
import subvoid.sim.hardware.Housing;
import subvoid.sim.shell.Computer;

/** Small machines on the data network. */
final class Devices {
    private Devices() {}

    /** Runs its {@code /boot} script without a screen. Writing to it over the network replaces that script. */
    static final class Microcontroller extends ComputerMachine {
        Microcontroller(BlockPos pos, BlockState state) { super(pos, state, Housing.MICROCONTROLLER); }

        @Override protected String kind() { return "micro"; }
        @Override protected String state() { return computer.busy() ? "1" : "0"; }

        @Override
        public void receive(String port, Frame frame) {
            super.receive(port, frame);
            // Switches talk to every machine at once, and a script is always for one machine.
            if (!frame.topic().equals(Frame.SET) || !frame.to().equals(address())) return;
            var files = computer.files();
            files.put(Computer.BOOT, frame.body());
            computer.files(files);
            changed();
            if (computer.on()) computer.start();
        }

        @Override
        public String reading() {
            var screen = computer.screen();
            return super.reading() + (screen.isEmpty() ? "" : ": " + screen.getLast());
        }
    }

    private static final int CHANNELS = 16;

    /** The radio channel that a machine is set to. */
    static int channel(MachineBlockEntity machine) { return Math.clamp(machine.setting("channel", 1), 1, CHANNELS); }

    /** Whether a jammer drowns out radios here. */
    static boolean jammed(ServerLevel level, BlockPos at) {
        return LevelNetwork.of(level).bus.machines().stream().anyMatch(m -> m instanceof Jammer j && j.active() && j.getBlockPos().closerThan(at, Jammer.RANGE));
    }

    /** Sees people and creatures in front of it. */
    static final class Sensor extends MachineBlockEntity {
        private static final int REACH = 6, WIDTH = 2, LOOK_TICKS = 4;
        private static final long DEMAND = 5_000;
        private boolean powered;

        Sensor(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public PowerSpec power(String port) { return port.equals("power") ? PowerSpec.load(DEMAND, 1) : PowerSpec.NONE; }
        @Override public void powered(String port, PowerResult result) { if (port.equals("power")) powered = result.received() * 2 >= DEMAND; }

        @Override
        protected void run(Outbox outbox) {
            if (level.getGameTime() % LOOK_TICKS != 0) return;
            active(powered && !level.getEntitiesOfClass(LivingEntity.class, view(), e -> e.isAlive() && !e.isSpectator()).isEmpty());
        }

        private AABB view() {
            BlockState state = getBlockState();
            Vec3i ahead = switch (state.getValue(MachineBlock.Mounted.FACE)) {
                case WALL -> state.getValue(MachineBlock.Facing.FACING).getNormal();
                case FLOOR -> new Vec3i(0, 1, 0);
                case CEILING -> new Vec3i(0, -1, 0);
            };
            AABB block = new AABB(worldPosition);
            return block.expandTowards(Vec3.atLowerCornerOf(ahead).scale(REACH)).inflate(ahead.getX() == 0 ? WIDTH : 0, ahead.getY() == 0 ? WIDTH : 0, ahead.getZ() == 0 ? WIDTH : 0);
        }

        @Override public String reading() { return !powered ? "no power" : active() ? "sees someone" : "clear"; }
    }

    /** Joins data networks by radio. Antennas on the same channel hear each other. */
    static final class Antenna extends MachineBlockEntity {
        private static final int RANGE = 64, CHECK_TICKS = 10, REPAIR_TICKS = 200;
        private static final long DEMAND = 10_000;
        private boolean powered, clear = true;
        private int damaged;

        Antenna(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public Set<String> settingNames() { return Set.of(NAME, "channel"); }
        @Override public Radio radio() { return active() ? new Radio(channel(), RANGE) : null; }
        @Override protected String state() { return String.valueOf(active() ? channel() : 0); }
        @Override public PowerSpec power(String port) { return port.equals("power") ? PowerSpec.load(DEMAND, 1) : PowerSpec.NONE; }
        @Override public boolean usable() { return true; }

        private int channel() { return Devices.channel(this); }

        /** Moves to the next channel. */
        @Override
        public void use(Player player) {
            configure("channel", String.valueOf(channel() % CHANNELS + 1));
            player.displayClientMessage(Component.translatable("subvoid.antenna.channel", channel()), true);
        }

        @Override
        public void powered(String port, PowerResult result) {
            if (!port.equals("power")) return;
            powered = result.received() * 2 >= DEMAND;
            boolean on = powered && clear && damaged == 0;
            if (on == active()) return;
            active(on);
            rejoin();
        }

        @Override
        protected void run(Outbox outbox) {
            if (damaged > 0) damaged--;
            if (level.getGameTime() % CHECK_TICKS != 0) return;
            clear = !jammed((ServerLevel) level, worldPosition);
        }

        @Override public void pulse(double strength) { damaged = REPAIR_TICKS; }
        @Override public String reading() { return "channel " + channel() + ", " + (!powered ? "no power" : damaged > 0 ? "knocked out" : clear ? "working" : "jammed"); }
    }

    /** Drowns out every antenna around it. */
    static final class Jammer extends Machines.Load {
        static final int RANGE = 32;

        Jammer(BlockPos pos, BlockState state) { super(pos, state, 200_000); }
    }

    /** Sends out one electromagnetic pulse, and is used up. */
    static final class EmpCharge extends MachineBlockEntity {
        private static final int RANGE = 10;

        EmpCharge(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public boolean usable() { return true; }
        @Override public void receive(String port, Frame frame) { if (frame.topic().equals(Frame.SET) && frame.to().equals(address()) && Machines.isOn(frame)) use(); }
        @Override protected String state() { return "1"; }

        @Override
        public void use() {
            ServerLevel server = (ServerLevel) level;
            Vec3 center = worldPosition.getCenter();
            server.removeBlock(worldPosition, false);
            server.sendParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y, center.z, 120, 1.5, 1.5, 1.5, 0.4);
            server.playSound(null, worldPosition, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.5f, 1.8f);
            Disks.near(server, center, RANGE, (disk, strength) -> disk.pulse(strength, ThreadLocalRandom.current()));
            LevelNetwork.of(server).near(center, RANGE, MachineBlockEntity::pulse);
        }

        @Override public String reading() { return "armed"; }
    }

    /** Stands at a floor and calls the elevator to it. */
    static final class CallPanel extends MachineBlockEntity {
        private static final int REACH = 4, REPEAT_TICKS = 20;
        private int floor = Integer.MIN_VALUE, wait;
        private boolean called;

        CallPanel(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public boolean usable() { return true; }
        @Override public void use() { called = true; }
        @Override protected String state() { return null; }

        @Override
        protected void run(Outbox outbox) {
            if (wait-- <= 0) {
                wait = REPEAT_TICKS - 1;
                floor = findFloor();
                if (floor != Integer.MIN_VALUE) outbox.send("data", new Frame(address(), Frame.EVERYONE, Frame.STOP, String.valueOf(floor)));
            }
            if (called && floor != Integer.MIN_VALUE) outbox.send("data", new Frame(address(), Frame.EVERYONE, Frame.CALL, String.valueOf(floor)));
            called = false;
        }

        /** Height of the first block below that someone can stand on. */
        private int findFloor() {
            BlockPos.MutableBlockPos at = worldPosition.mutable();
            for (int i = 0; i < REACH; i++) if (level.getBlockState(at.move(0, -1, 0)).isCollisionShapeFullBlock(level, at)) return at.getY();
            return Integer.MIN_VALUE;
        }

        @Override public String reading() { return floor == Integer.MIN_VALUE ? "no floor below" : "floor at height " + floor; }
    }
}
