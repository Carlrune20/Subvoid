package subvoid.mod.content;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.api.Frame;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.Radio;
import subvoid.sim.hardware.Build;
import subvoid.sim.hardware.Fitted;
import subvoid.sim.hardware.Housing;
import subvoid.sim.hardware.Origin;
import subvoid.sim.hardware.Part;
import subvoid.sim.hardware.Rig;
import subvoid.sim.hardware.Socket;
import subvoid.sim.shell.Computer;
import subvoid.sim.shell.Disk;

/** A machine with a computer, built from the parts inside it. */
public abstract class ComputerMachine extends MachineBlockEntity {
    /** Settings that start with this hold the text of a file, such as {@code /boot} or {@code /disk/notes}. */
    private static final String FILE = "/";
    private static final int RADIO_TICKS = 10;

    /** What a player does at the keyboard. */
    public enum Action { TYPE, INTERRUPT, SAVE, CLOSE_EDITOR }

    /** What stands at each place of the housing. */
    private final class Parts extends SimpleContainer {
        Parts() { super(housing.places.size()); }

        @Override public int getMaxStackSize() { return 1; }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return fits(housing.places.get(slot), stack); }
        @Override public boolean stillValid(Player player) { return Container.stillValidBlockEntity(ComputerMachine.this, player); }

        @Override
        public void setChanged() {
            super.setChanged();
            refit();
        }
    }

    public final Housing housing;
    private final Parts parts;
    protected final Rig rig;
    protected final Computer computer;
    private List<Part> fitted = List.of();
    private Outbox outbox;
    private int savedChanges;
    /** Files for its disks that came with the site, until the machine is first loaded. */
    private Map<String, String> supplied = Map.of();
    private boolean clear = true;
    private Radio radio;

    /** @param usual the parts it has when it is new */
    ComputerMachine(BlockPos pos, BlockState state, Housing housing, Part... usual) {
        super(pos, state);
        this.housing = housing;
        parts = new Parts();
        fill(Arrays.stream(usual).map(Content::part).toList());
        rig = new Rig(build());
        computer = new Computer(rig.steps(), rig.build().memory(), this::send, this::describe);
    }

    // Parts

    /** Whether something goes into this kind of socket. */
    static boolean fits(Socket socket, ItemStack stack) {
        return socket == Socket.DISK ? stack.getItem() instanceof DiskItem : stack.getItem() instanceof PartItem item && item.part.role.socket == socket;
    }

    public final Container parts() { return parts; }

    /** Puts each into the first place it fits in, without telling the computer. */
    private void fill(List<ItemStack> stacks) {
        for (ItemStack stack : stacks) {
            int place = place(stack);
            if (place >= 0) parts.getItems().set(place, stack);
        }
    }

    /** The first empty and connected place that this fits in, or -1. */
    private int place(ItemStack stack) {
        for (int i = 0; i < housing.places.size(); i++) if (parts.getItem(i).isEmpty() && fits(housing.places.get(i), stack) && housing.connected(i, board(parts, housing))) return i;
        return -1;
    }

    /** The mainboard in a housing, or null. */
    static Part board(Container parts, Housing housing) {
        int place = housing.places.indexOf(Socket.BOARD);
        Fitted board = place < 0 ? null : PartItem.fitted(parts.getItem(place));
        return board == null || board.broken() ? null : board.part();
    }

    static Build build(Container parts, Housing housing) {
        List<Fitted> all = new ArrayList<>();
        for (int i = 0; i < housing.places.size(); i++) all.add(PartItem.fitted(parts.getItem(i)));
        return Build.of(housing, all);
    }

    private Build build() { return build(parts, housing); }

    /** Takes note of parts that were put in, taken out or damaged. A running computer does not like that. */
    private void refit() {
        if (!(level instanceof ServerLevel server)) return;
        Part board = board(parts, housing);
        List<Disk> disks = new ArrayList<>();
        List<Part> now = new ArrayList<>();
        for (int i = 0; i < housing.places.size(); i++) {
            ItemStack stack = parts.getItem(i);
            if (housing.places.get(i) == Socket.DISK) disks.add(stack.getItem() instanceof DiskItem && housing.connected(i, board) ? Disks.of(server, stack) : null);
            else now.add(stack.getItem() instanceof PartItem item ? item.part : null);
        }
        if (computer.on()) for (Disk disk : computer.disks()) if (disk != null && !disks.contains(disk)) disk.powerLost(ThreadLocalRandom.current());
        computer.disks(disks);
        rig.build(build());
        if (!now.equals(fitted) && computer.on()) crash();
        fitted = now;
        changed();
    }

    /** Stops at once. Disks may lose what they were writing. */
    private void crash() {
        for (Disk disk : computer.disks()) if (disk != null) disk.powerLost(ThreadLocalRandom.current());
        computer.stop();
    }

    /** Damages each part by what its origin takes. */
    private void damage(ToIntFunction<Origin> amount, boolean processorsOnly) {
        boolean hurt = false;
        for (int i = 0; i < parts.getContainerSize(); i++) {
            ItemStack stack = parts.getItem(i);
            if (!(stack.getItem() instanceof PartItem item) || processorsOnly && item.part.role != Part.Role.PROCESSOR) continue;
            int damage = amount.applyAsInt(item.part.origin);
            hurt |= damage > 0;
            stack.setDamageValue(stack.getDamageValue() + damage);
        }
        if (hurt) refit();
    }

    /** For the command that lists the parts. */
    private String describe() {
        Build build = rig.build();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < housing.places.size(); i++) {
            Fitted part = PartItem.fitted(parts.getItem(i));
            if (part == null) continue;
            String state = part.broken() ? "broken" : !housing.connected(i, board(parts, housing)) ? "not connected" : part.damage() > 0 ? 100 - part.damage() + "%" : "";
            out.append(String.format(Locale.ROOT, "%-22s %3d W  %s\n", part.part().id(), part.part().watts, state));
        }
        String limit = housing.open() ? " of " + build.supply() / 1000 : "";
        return out + String.format(Locale.ROOT, "%d steps a tick, %d letters of memory\nusing %d%s W, %.0f degrees\n", rig.steps(), build.memory(), rig.draw() / 1000, limit, rig.temperature());
    }

    public final Rig rig() { return rig; }

    public final void toggle() {
        rig.switchedOn = !rig.switchedOn;
        changed();
    }

    // Settings and sites

    @Override public Set<String> settingNames() { return Set.of(NAME, "channel", "disk", "parts", FILE); }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel) setUp();
    }

    /** Builds what the site asks for, once. */
    private void setUp() {
        ServerLevel server = (ServerLevel) level;
        if (!setting("parts").isEmpty()) {
            parts.getItems().replaceAll(stack -> ItemStack.EMPTY);
            fill(words("parts").stream().map(Content::part).toList());
            configure("parts", "");
        }
        if (!setting("disk").isEmpty()) {
            fill(words("disk").stream().map(Content::disk).toList());
            configure("disk", "");
        }
        Map<String, String> files = supplied;
        supplied = Map.of();
        int first = housing.places.indexOf(Socket.DISK);
        for (int i = first; i < housing.places.size() && !files.isEmpty(); i++) {
            if (parts.getItem(i).isEmpty()) continue;
            String folder = Computer.mount(i - first) + "/";
            Disks.of(server, parts.getItem(i)).fill(files.entrySet().stream().filter(e -> e.getKey().startsWith(folder)).collect(Collectors.toMap(e -> e.getKey().substring(folder.length()), Map.Entry::getValue)));
        }
        refit();
    }

    private List<String> words(String setting) { return Arrays.stream(setting(setting).split("[\\s,]+")).filter(word -> !word.isEmpty()).toList(); }

    // Work

    @Override public PowerSpec power(String port) { return port.equals("power") ? PowerSpec.load(rig.demand(), 1) : PowerSpec.NONE; }

    @Override public void powered(String port, PowerResult result) { if (port.equals("power")) rig.powered(result.received()); }

    @Override public void receive(String port, Frame frame) { if (rig.build().network() || radio != null) computer.heard(frame); }

    /** Sends what the computer has to say, straight to a machine that touches it if there is a control card. */
    private void send(Frame frame) {
        if (rig.build().control() > 0) for (Direction side : Direction.values())
            if (level.getBlockEntity(worldPosition.relative(side)) instanceof MachineBlockEntity machine && machine.address().equals(frame.to())) {
                machine.receive("data", frame);
                return;
            }
        if (rig.build().network() || radio != null) outbox.send("data", frame);
    }

    @Override
    protected void run(Outbox outbox) {
        this.outbox = outbox;
        if (rig.tick(computer.used())) damage(Rig::burn, true);
        boolean on = rig.state() == Rig.State.RUNNING;
        if (on && !computer.on()) computer.start();
        else if (!on && computer.on()) {
            if (rig.state() == Rig.State.SWITCHED_OFF) for (Disk disk : computer.disks()) if (disk != null) disk.settle();
            crash();
        }
        active(on);
        listen(on);
        computer.limits(rig.steps(), rig.build().memory());
        computer.address(address());
        computer.tick();
        if (savedChanges != computer.fileChanges()) changed();
        savedChanges = computer.fileChanges();
    }

    /** Hears the machines that touch it, and keeps its radio up. */
    private void listen(boolean on) {
        int every = rig.build().control();
        if (on && every > 0 && level.getGameTime() % every == 0) for (Direction side : Direction.values())
            if (level.getBlockEntity(worldPosition.relative(side)) instanceof MachineBlockEntity machine && machine.state() != null)
                computer.heard(new Frame(machine.address(), Frame.EVERYONE, Frame.STATE, machine.kind() + " " + machine.state()));
        if (level.getGameTime() % RADIO_TICKS == 0) clear = !Devices.jammed((ServerLevel) level, worldPosition);
        Radio wanted = on && clear && rig.build().radio() > 0 ? new Radio(Devices.channel(this), rig.build().radio()) : null;
        if (Objects.equals(wanted, radio)) return;
        radio = wanted;
        rejoin();
    }

    @Override public Radio radio() { return radio; }

    public final void act(Action action, String text) {
        switch (action) {
            case TYPE -> computer.type(text);
            case INTERRUPT -> computer.interrupt();
            case SAVE -> computer.save(text);
            case CLOSE_EDITOR -> computer.closeEditor();
        }
    }

    // People and events

    @Override public boolean usable() { return true; }

    /** Opens it up. */
    @Override public void use(Player player) { player.openMenu(new PartsMenu.Opener(this), buffer -> buffer.writeEnum(housing)); }

    @Override public boolean accepts(ItemStack stack) { return stack.getItem() instanceof DiskItem || stack.getItem() instanceof PartItem; }

    @Override
    public void insert(Player player, ItemStack stack) {
        int place = place(stack);
        if (place < 0 && stack.getItem() instanceof DiskItem) place = housing.places.indexOf(Socket.DISK);
        if (place < 0) {
            use(player);
            return;
        }
        ItemStack old = parts.getItem(place);
        parts.setItem(place, stack.split(1));
        if (!old.isEmpty()) player.getInventory().placeItemBackInInventory(old);
    }

    @Override protected void broken() { Containers.dropContents(level, worldPosition, parts); }

    @Override
    public void shock(double strength) {
        for (Disk disk : computer.disks()) if (disk != null) disk.shock(strength, ThreadLocalRandom.current());
        damage(origin -> Rig.shock(housing, origin, strength), false);
    }

    @Override
    public void pulse(double strength) {
        for (Disk disk : computer.disks()) if (disk != null) disk.pulse(strength, ThreadLocalRandom.current());
        damage(origin -> Rig.pulse(origin, strength), false);
        if (computer.on() && !rig.build().shielded()) computer.start();
    }

    // Saving

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("files", Disks.writeFiles(computer.files()));
        ContainerHelper.saveAllItems(tag, parts.getItems(), registries);
        tag.putBoolean("off", !rig.switchedOn);
        tag.putDouble("temperature", rig.temperature());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains(ContainerHelper.TAG_ITEMS)) {
            parts.getItems().replaceAll(stack -> ItemStack.EMPTY);
            ContainerHelper.loadAllItems(tag, parts.getItems(), registries);
        }
        rig.switchedOn = !tag.getBoolean("off");
        if (tag.contains("temperature")) rig.temperature(tag.getDouble("temperature"));
        if (tag.contains("files")) computer.files(Disks.readFiles(tag.getCompound("files")));
        else {
            Map<String, String> own = new HashMap<>();
            supplied = new HashMap<>();
            CompoundTag settings = tag.getCompound("settings");
            for (String name : settings.getAllKeys()) {
                if (!name.startsWith(FILE)) continue;
                (name.matches("/disk\\d?/.*") ? supplied : own).put(name.substring(1), settings.getString(name));
                configure(name, "");
            }
            computer.files(own);
        }
        if (level instanceof ServerLevel) setUp();
    }

    @Override
    public String reading() {
        return switch (rig.state()) {
            case RUNNING -> computer.busy() ? "running" : "waiting";
            case SWITCHED_OFF -> "switched off";
            case INCOMPLETE -> rig.build().problem();
            case NO_POWER -> "no power";
            case OVERLOADED -> "needs more than its power supply gives";
            case OVERHEATED -> "too hot, " + Math.round(rig.temperature()) + " degrees";
        };
    }
}
