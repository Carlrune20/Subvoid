package subvoid.mod.content;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Cell;
import subvoid.api.Flow;
import subvoid.api.Frame;
import subvoid.api.Machine;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.Radio;
import subvoid.api.Side;
import subvoid.api.Wire;
import subvoid.mod.Convert;
import subvoid.mod.far.Charts;
import subvoid.mod.wiring.LevelNetwork;
import subvoid.sim.hardware.Build;
import subvoid.sim.hardware.Housing;
import subvoid.sim.shell.Computer;
import subvoid.sim.shell.Disk;
import subvoid.sim.shell.Drive;
import subvoid.sim.shell.Lodestar;
import subvoid.sim.shell.Programmer;

/**
 * The computer in a tablet that someone carries. It is on the bus network where its owner is, so its radio and its cable work like those of any
 * machine. In a chest or on the ground it sleeps, and only its disk is kept.
 */
public final class Tablet implements Machine {
    /** What the battery holds, in milliwatts times ticks: 120 mAh. That is more than 20 minutes of work without a radio. */
    static final int FULL = (int) (120 * PowerCell.MAH * Machines.TICKS);
    private static final int CHARGE_POWER = 60_000, IDLE = 8;
    /** How often it looks at its parts and its surroundings, and how often its owner sees changes. */
    private static final int LOOK_TICKS = 10, SYNC_TICKS = 2;
    /** Ticks without an owner after which it goes to sleep. */
    private static final int FORGET_TICKS = 3;
    /** How far its owner can walk before it moves on the network, and before the cable comes out. */
    private static final double STEP = 4, CABLE = 6;
    /** How long it waits for its system before it gives up on what it should do at once. */
    private static final int PATIENCE = 60;
    private static final long CABLE_DATA = 256;
    private static final List<Port> PORTS = List.of(new Port("data", Bus.DATA, Flow.BOTH, Side.DOWN, 3, 3, 0), new Port("power", Bus.POWER, Flow.IN, Side.UP, 3, 3, 1));

    /** All that are awake, by the number of their disk. */
    private static final Map<Integer, Tablet> AWAKE = new HashMap<>();

    private final int id;
    private final Disk disk;
    private final Computer computer;
    private ServerPlayer owner;
    private ItemStack stack;
    /** Where it is on the network. */
    private ServerLevel level, charted;
    private BlockKey at;
    private int seen, charge;
    private boolean on, open, clear = true;
    private Build build;
    private List<ItemStack> parts = List.of();
    private @Nullable ItemContainerContents contents;
    private Radio radio;
    private Outbox outbox;
    private String called = "";
    /** The machine that its cable is in, or null. */
    private @Nullable MachineBlockEntity plugged;
    private final List<Wire> cable = new ArrayList<>();
    /** What it should run as soon as it can, or null. */
    private @Nullable String next;
    /** Whether something near told it where it is. It has no receiver of its own, so it only knows that now and then. */
    private boolean learn;
    private int waited;
    private long sent = -1;

    private Tablet(ServerPlayer owner, ItemStack stack) {
        this.owner = owner;
        this.stack = stack;
        boolean fresh = !stack.has(Content.DISK_ID);
        disk = Disks.of(owner.serverLevel(), stack);
        id = stack.get(Content.DISK_ID);
        if (fresh) {
            Lodestar.install(disk, "tablet" + id);
            disk.fill(Map.of("home/blink.sh", "# Blinks a lamp\nwhile true; do\n  echo 1 > /dev/lamp0\n  sleep 1\n  echo 0 > /dev/lamp0\n  sleep 1\ndone\n"));
        }
        charge = TabletItem.charge(stack);
        on = stack.has(Content.SWITCHED_ON);
        learn = fresh;
        build = Build.of(Housing.TABLET, Arrays.asList(null, null), 0);
        computer = new Computer(0, build.steps(), build.memory(), frame -> { if (outbox != null) outbox.send("data", frame); }, this::describe);
        seen = now();
    }

    /** The one that this item stands for. It wakes up if it has to. */
    static Tablet of(ServerPlayer owner, ItemStack stack) {
        Integer id = stack.get(Content.DISK_ID);
        Tablet tablet = id == null ? null : AWAKE.get(id);
        if (tablet == null) {
            tablet = new Tablet(owner, stack);
            AWAKE.put(tablet.id, tablet);
        }
        tablet.held(owner, stack);
        return tablet;
    }

    /** Each tick that someone has it with them. */
    static void carried(ServerPlayer owner, ItemStack stack) {
        if (stack.has(Content.SWITCHED_ON) || AWAKE.containsKey(stack.get(Content.DISK_ID))) of(owner, stack);
    }

    /** The one whose screen this player looks at, or null. */
    public static @Nullable Tablet openFor(ServerPlayer player) { return AWAKE.values().stream().filter(tablet -> tablet.open && tablet.owner == player).findFirst().orElse(null); }

    /** A pulse makes those that are near start again. */
    static void near(ServerLevel level, Vec3 center, double reach) {
        for (Tablet tablet : AWAKE.values()) if (tablet.level == level && tablet.computer.on() && tablet.owner.position().closerThan(center, reach)) tablet.computer.start();
    }

    public static void onServerStopped(ServerStoppedEvent event) { AWAKE.clear(); }

    /** Whether there is something on this machine for the cable to go in. */
    static boolean plugs(MachineBlockEntity machine) { return machine instanceof Programmer || port(machine, Bus.DATA) != null || port(machine, Bus.POWER) != null; }

    static @Nullable Port port(MachineBlockEntity machine, Bus bus) { return machine.ports().stream().filter(port -> port.bus() == bus && (bus == Bus.DATA || port.grade() == PORTS.getLast().grade())).findFirst().orElse(null); }

    private int now() { return owner.server.getTickCount(); }

    private void held(ServerPlayer owner, ItemStack stack) {
        if (owner != this.owner) open = false;
        this.owner = owner;
        this.stack = stack;
        seen = now();
        ServerLevel here = owner.serverLevel();
        boolean lost = level != null && LevelNetwork.of(level).bus.machine(at) != this;
        if (plugged != null && (here != level || plugged.isRemoved() || !owner.position().closerThan(plugged.getBlockPos().getCenter(), CABLE))) {
            unplug();
            owner.displayClientMessage(Component.translatable("subvoid.tablet.unplugged"), true);
        }
        if (here == level && !lost && owner.position().closerThan(new Vec3(at.x() + 0.5, at.y(), at.z() + 0.5), STEP)) return;
        MachineBlockEntity machine = plugged;
        leave();
        level = here;
        // Machines have their own places on the network, so it takes the first free one above its owner.
        var bus = LevelNetwork.of(level).bus;
        BlockPos pos = owner.blockPosition();
        while (bus.machine(Convert.key(pos)) != null) pos = pos.above();
        at = Convert.key(pos);
        bus.add(at, this);
        if (machine != null) connect(machine);
    }

    private void leave() {
        unplug();
        if (level != null) LevelNetwork.of(level).bus.remove(at, this);
    }

    /** Ends when nobody has it any more. */
    private void sleep() {
        computer.shutDown();
        disk.settle();
        leave();
        AWAKE.remove(id, this);
    }

    // The cable

    void plug(MachineBlockEntity machine) {
        unplug();
        connect(machine);
        next = machine instanceof Programmer ? "flash" : machine instanceof ComputerMachine other ? "ssh " + other.address() : null;
        waited = 0;
        owner.displayClientMessage(Component.translatable("subvoid.tablet.plugged", machine.getBlockState().getBlock().getName()), true);
        if (!on) toggle();
    }

    private void connect(MachineBlockEntity machine) {
        plugged = machine;
        learn = true;
        computer.programmers(machine instanceof Programmer programmer ? List.of(programmer) : List.of());
        for (Port mine : PORTS) {
            Port other = port(machine, mine.bus());
            if (other == null) continue;
            Wire wire = new Wire(UUID.randomUUID(), Content.DATA_WIRE.getId().toString(), mine.bus(), new PortKey(at, mine.name()), new PortKey(Convert.key(machine.getBlockPos()), other.name()),
                    mine.bus() == Bus.DATA ? CABLE_DATA : 2 * CHARGE_POWER, List.of(new Cell(0, 0, 0)));
            cable.add(wire);
            LevelNetwork.of(level).bus.add(wire);
        }
    }

    private void unplug() {
        for (Wire wire : cable) LevelNetwork.of(level).bus.remove(wire.id());
        cable.clear();
        plugged = null;
        computer.programmers(List.of());
    }

    // Its owner

    void open() {
        open = true;
        sent = -1;
        if (!on) toggle();
    }

    void toggle() {
        on = !on;
        if (on) stack.set(Content.SWITCHED_ON, true);
        else stack.remove(Content.SWITCHED_ON);
        owner.displayClientMessage(Component.translatable(!on ? "subvoid.tablet.off" : charge > 0 ? "subvoid.tablet.on" : "subvoid.tablet.empty"), true);
    }

    public void act(ComputerMachine.Action action, String text) {
        if (action == ComputerMachine.Action.CLOSE) open = false;
        else ComputerMachine.act(computer, action, text);
    }

    /** What its owner sees. */
    public ScreenView view() { return computer.on() ? ScreenView.of(computer, Terminal.Phosphor.WHITE.color) : ScreenView.OFF; }

    // On the network

    @Override public List<Port> ports() { return PORTS; }
    @Override public String address() { return called.isEmpty() ? "tablet" + id : called; }
    @Override public Radio radio() { return radio; }
    @Override public void receive(String port, Frame frame) { computer.heard(frame); }
    @Override public void overhear(String port, Frame frame) { computer.overheard(frame); }

    @Override public PowerSpec power(String port) { return port.equals("power") && charge < FULL ? PowerSpec.load(CHARGE_POWER, 1) : PowerSpec.NONE; }

    @Override public void powered(String port, PowerResult result) { if (port.equals("power")) charge = (int) Math.min(FULL, charge + result.received()); }

    @Override
    public void control(Outbox outbox) {
        if (now() - seen > FORGET_TICKS) {
            sleep();
            return;
        }
        this.outbox = outbox;
        boolean busy = open || computer.busy();
        if (on) charge = (int) Math.max(0, charge - build.constant() / (busy ? 1 : IDLE));
        if (on && charge > 0 && !computer.on()) {
            fit(true);
            computer.start();
        } else if (computer.on() && (!on || charge == 0)) computer.shutDown();
        if (now() % LOOK_TICKS == 0) look();
        computer.time(level.getDayTime());
        computer.address(address());
        // Another world has another map
        if (charted != level) computer.chart(Charts.of(level, null));
        charted = level;
        if (learn && computer.system() != null) {
            learn = false;
            computer.position(plugged instanceof ComputerMachine other ? other.address() : "here", owner.getBlockX(), owner.getBlockZ());
        }
        computer.tick();
        if (next != null && (computer.ready() || waited++ > PATIENCE)) {
            if (computer.ready()) computer.type(next);
            next = null;
        }
        if (!TabletItem.shown(charge).equals(TabletItem.shown(TabletItem.charge(stack)))) stack.set(Content.CHARGE, charge);
        show();
    }

    private void look() {
        fit(false);
        clear = !Devices.jammed(level, BlockPos.containing(owner.position()));
        Radio wanted = computer.on() && clear && build.radio() > 0 ? AccessPoint.wireless(level, at, computer, new Radio(Devices.channel(Math.max(computer.channel(), 1)), build.radio())) : null;
        String name = computer.on() ? computer.name() : called;
        if (Objects.equals(wanted, radio) && name.equals(called)) return;
        learn |= wanted != null && !wanted.network().isEmpty() && !wanted.equals(radio);
        radio = wanted;
        called = name;
        LevelNetwork.of(level).bus.add(at, this);
    }

    /** Takes note of its card and its flash drive. */
    private void fit(boolean always) {
        if (!always && Objects.equals(stack.get(DataComponents.CONTAINER), contents)) return;
        NonNullList<ItemStack> now = TabletItem.parts(stack);
        List<Drive> drives = new ArrayList<>(List.of(Drive.fixed(disk)));
        ItemStack flash = now.get(TabletItem.USB);
        if (!flash.isEmpty()) {
            // A new one gets its number here.
            drives.add(new Drive("flash", Disks.of(level, flash), this::eject));
            TabletItem.parts(stack, now);
        }
        parts = now;
        contents = stack.get(DataComponents.CONTAINER);
        build = Build.of(Housing.TABLET, Arrays.asList(PartItem.fitted(now.get(TabletItem.CARD)), null), 0);
        computer.limits(build.steps(), build.memory());
        computer.ttys(build.ttys());
        computer.drives(drives);
    }

    private void eject() {
        NonNullList<ItemStack> now = TabletItem.parts(stack);
        ItemStack out = now.set(TabletItem.USB, ItemStack.EMPTY);
        if (!out.isEmpty()) Disks.mark(out, Disks.of(level, out));
        TabletItem.parts(stack, now);
        owner.getInventory().placeItemBackInInventory(out);
    }

    /** Sends the screen to its owner while they look at it. */
    private void show() {
        if (!open) return;
        if (owner.getMainHandItem() != stack && owner.getOffhandItem() != stack) {
            open = false;
            return;
        }
        long version = computer.on() ? computer.version() : 0;
        if (version == sent || now() % SYNC_TICKS != 0) return;
        sent = version;
        TabletView.send(owner, view());
    }

    private String describe() {
        StringBuilder out = new StringBuilder("battery " + TabletItem.shown(charge) + "\n");
        for (ItemStack part : parts) if (!part.isEmpty()) out.append(part.getItem() instanceof PartItem item ? item.part.id() : ((DiskItem) part.getItem()).kind.title).append('\n');
        return out.append(build.steps()).append(" steps a tick, ").append(build.memory()).append(" bytes of memory\n").toString();
    }
}
