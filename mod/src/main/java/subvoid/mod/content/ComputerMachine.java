package subvoid.mod.content;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.api.Frame;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.sim.shell.Computer;
import subvoid.sim.shell.Disk;

/** A machine with a computer and a disk slot. It stops dead when the power fails, and starts again when the power is back. */
abstract class ComputerMachine extends MachineBlockEntity {
    /** Settings that start with this hold the text of a file, such as {@code /boot} or {@code /disk/notes}. */
    private static final String FILE = "/", ON_DISK = "/disk/";

    private final long demand;
    private ItemStack diskItem = ItemStack.EMPTY;
    private Outbox outbox;
    private int savedChanges;
    /** Files that came with the site, until the machine is first loaded. */
    private Map<String, String> supplied = Map.of();
    protected final Computer computer;

    ComputerMachine(BlockPos pos, BlockState state, long demand, int stepsPerTick) {
        super(pos, state);
        this.demand = demand;
        computer = new Computer(stepsPerTick, frame -> outbox.send("data", frame));
    }

    @Override public Set<String> settingNames() { return Set.of(NAME, "disk", FILE); }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel) loadDisk();
    }

    private void loadDisk() {
        ServerLevel server = (ServerLevel) level;
        Map<String, String> onDisk = new HashMap<>(supplied);
        supplied = Map.of();
        if (diskItem.isEmpty() && !setting("disk").isEmpty()) {
            diskItem = Content.disk(setting("disk").toUpperCase(Locale.ROOT));
            configure("disk", "");
            Disk disk = Disks.of(server, diskItem);
            disk.fill(onDisk);
        }
        computer.disk(diskItem.isEmpty() ? null : Disks.of(server, diskItem));
    }

    @Override public PowerSpec power(String port) { return port.equals("power") ? PowerSpec.load(demand, 1) : PowerSpec.NONE; }

    @Override
    public void powered(String port, PowerResult result) {
        if (!port.equals("power")) return;
        boolean enough = result.received() * 2 >= demand;
        if (enough == computer.on()) return;
        if (enough) computer.start();
        else {
            if (computer.disk() != null) computer.disk().powerLost(ThreadLocalRandom.current());
            computer.stop();
        }
        active(enough);
    }

    @Override
    public void receive(String port, Frame frame) { computer.heard(frame); }

    @Override
    protected void run(Outbox outbox) {
        this.outbox = outbox;
        computer.address(address());
        computer.tick();
        if (savedChanges != computer.fileChanges()) changed();
        savedChanges = computer.fileChanges();
    }

    @Override public boolean accepts(ItemStack stack) { return stack.getItem() instanceof DiskItem; }

    @Override
    public void insert(Player player, ItemStack stack) {
        ItemStack old = diskItem;
        diskItem = stack.split(1);
        computer.disk(Disks.of((ServerLevel) level, diskItem));
        if (!old.isEmpty()) player.getInventory().placeItemBackInInventory(old);
        changed();
    }

    /** Hands the disk over. Taking it out of a running computer is as bad as a power cut. */
    final boolean eject(Player player) {
        if (diskItem.isEmpty()) return false;
        if (computer.on()) computer.disk().powerLost(ThreadLocalRandom.current());
        computer.disk(null);
        player.getInventory().placeItemBackInInventory(diskItem);
        diskItem = ItemStack.EMPTY;
        changed();
        return true;
    }

    @Override protected void broken() { if (!diskItem.isEmpty()) Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), diskItem); }

    @Override public void shock(double strength) { if (computer.disk() != null) computer.disk().shock(strength, ThreadLocalRandom.current()); }

    @Override
    public void pulse(double strength) {
        if (computer.disk() != null) computer.disk().pulse(strength, ThreadLocalRandom.current());
        if (computer.on()) computer.start();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("files", Disks.writeFiles(computer.files()));
        if (!diskItem.isEmpty()) tag.put("disk", diskItem.save(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        diskItem = ItemStack.parseOptional(registries, tag.getCompound("disk"));
        if (tag.contains("files")) computer.files(Disks.readFiles(tag.getCompound("files")));
        else {
            Map<String, String> own = new HashMap<>();
            supplied = new HashMap<>();
            CompoundTag settings = tag.getCompound("settings");
            for (String name : settings.getAllKeys()) {
                if (name.startsWith(ON_DISK)) supplied.put(name.substring(ON_DISK.length()), settings.getString(name));
                else if (name.startsWith(FILE)) own.put(name.substring(1), settings.getString(name));
                else continue;
                configure(name, "");
            }
            computer.files(own);
        }
        if (level instanceof ServerLevel) loadDisk();
    }

    @Override public String reading() { return !computer.on() ? "no power" : computer.busy() ? "running" : "waiting"; }
}
