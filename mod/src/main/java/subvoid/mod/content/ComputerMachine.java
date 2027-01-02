package subvoid.mod.content;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Bus;
import subvoid.api.Frame;
import subvoid.api.PortKey;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.Radio;
import subvoid.mod.Convert;
import subvoid.mod.far.Charts;
import subvoid.mod.wiring.LevelNetwork;
import subvoid.sim.hardware.Build;
import subvoid.sim.hardware.Fitted;
import subvoid.sim.hardware.Housing;
import subvoid.sim.hardware.Tier;
import subvoid.sim.hardware.Part;
import subvoid.sim.hardware.Rig;
import subvoid.sim.hardware.Socket;
import subvoid.sim.shell.Computer;
import subvoid.sim.shell.Disk;
import subvoid.sim.shell.Drive;
import subvoid.sim.shell.Lodestar;
import subvoid.sim.shell.Programmer;
import subvoid.sim.shell.Seat;
import subvoid.sim.shell.Software;

/** A machine with a computer, built from the parts inside it. */
public abstract class ComputerMachine extends MachineBlockEntity {
    /** Settings that start with this hold the text of a file, such as {@code /etc/startup} or {@code /media/tape/notes}. */
    static final String FILE = "/";
    public static final String PASSWORD = "password";
    /** What people look for in the files of a computer. Buildings that the world makes turn it into those files. */
    public static final String ARCHIVE = "archive";
    /** Names of what is installed on it already, such as "map radar". */
    private static final String SOFTWARE = "software";
    /** Where a computer of a group gets its mail and its log from. Only what the world makes has it. */
    public static final String POST = "post";
    /** Gives such a computer what came since the last time. */
    public static BiConsumer<ServerLevel, ComputerMachine> postman = (level, computer) -> {};
    private static final int POST_TICKS = 200;
    /** How often it checks its radio and its USB cables. */
    private static final int LOOK_TICKS = 10;
    /** How often the world takes note of what others can ask it for, and gives it its mail. */
    private static final int RECORD_TICKS = 40;
    /** Goes up when the places in a housing change. Computers saved without it kept their own files. */
    private static final int LAYOUT = 2;
    /** After the kind of a disk in a site: one that installs the system. */
    private static final String INSTALL = "install";

    /** What a player does at the keyboard. The last one only happens on a tablet, when they put it away. */
    public enum Action { TYPE, INTERRUPT, SAVE, CLOSE_EDITOR, KEY, COMPLETE, RECALL, CLOSE }

    /** What stands at each place of the housing. */
    private final class Parts extends SimpleContainer {
        Parts() { super(housing.places.size()); }

        @Override public int getMaxStackSize() { return 1; }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return fits(this, housing, slot, stack); }
        @Override public boolean stillValid(Player player) { return Container.stillValidBlockEntity(ComputerMachine.this, player); }

        @Override
        public void setChanged() {
            super.setChanged();
            refit();
        }
    }

    private record Linked(ExternalDrive box, @Nullable Disk disk) {}

    public final Housing housing;
    private final Parts parts;
    protected final Rig rig;
    protected final Computer computer;
    private List<Part> fitted = List.of();
    private Outbox outbox;
    private int savedChanges;
    /** Whether it still has to be set up, because it comes from a site or an older version. */
    private boolean fresh;
    /** Its own files from an older version, or null. */
    private @Nullable Map<String, String> before;
    /** Drives outside it, and what is in them. */
    private List<Linked> linked = List.of();
    /** The name that its system gave it. */
    private String called = "";
    private boolean clear = true;
    private Radio radio;

    /** @param usual the parts it has when it is new */
    ComputerMachine(BlockPos pos, BlockState state, Housing housing, Part... usual) {
        super(pos, state);
        this.housing = housing;
        parts = new Parts();
        fill(Arrays.stream(usual).map(Content::part).toList());
        rig = new Rig(build());
        computer = new Computer(housing.chip == null ? 0 : housing.chip.firmware, rig.steps(), rig.build().memory(), this::send, this::describe);
    }

    // Parts

    /** Whether something goes into this place. A disk needs the right drive. */
    static boolean fits(Container parts, Housing housing, int place, ItemStack stack) {
        Socket socket = housing.places.get(place);
        if (stack.getItem() instanceof PartItem item) return item.part.role.socket == socket;
        if (!(stack.getItem() instanceof DiskItem item) || item.kind.socket != socket) return false;
        Part drive = drive(parts, housing, place);
        return socket != Socket.MEDIA || drive != null && item.kind.fits(drive);
    }

    /** Whether something in this place can work: the mainboard has a socket for it, or there is a drive for it. */
    static boolean connected(Container parts, Housing housing, int place) {
        return housing.connected(place, board(parts, housing)) && (housing.places.get(place) != Socket.MEDIA || drive(parts, housing, place) != null);
    }

    /** The working drive that belongs to a place for disks, or null. */
    private static @Nullable Part drive(Container parts, Housing housing, int place) {
        if (housing.places.get(place) != Socket.MEDIA) return null;
        Fitted drive = PartItem.fitted(parts.getItem(place - housing.places.indexOf(Socket.MEDIA) + housing.places.indexOf(Socket.BAY)));
        return drive == null || drive.broken() ? null : drive.part();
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
        for (int i = 0; i < housing.places.size(); i++) if (parts.getItem(i).isEmpty() && fits(parts, housing, i, stack) && connected(parts, housing, i)) return i;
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
        int disks = 0;
        for (int i = 0; i < housing.places.size(); i++) {
            all.add(PartItem.fitted(parts.getItem(i)));
            if (parts.getItem(i).getItem() instanceof DiskItem item && connected(parts, housing, i)) disks += item.kind.watts;
        }
        return Build.of(housing, all, disks);
    }

    private Build build() { return build(parts, housing); }

    /** Takes note of parts that were put in, taken out or damaged. A running computer does not like that. */
    private void refit() {
        if (!(level instanceof ServerLevel)) return;
        List<Part> now = new ArrayList<>();
        for (int i = 0; i < housing.places.size(); i++) now.add(parts.getItem(i).getItem() instanceof PartItem item ? item.part : null);
        rig.build(build());
        connectDrives();
        if (!now.equals(fitted) && computer.on()) crash();
        fitted = now;
        changed();
    }

    /** Tells the computer which drives it has, inside and outside. */
    private void connectDrives() {
        List<Drive> drives = new ArrayList<>();
        for (int i = 0; i < housing.places.size(); i++) {
            if (!connected(parts, housing, i)) continue;
            Disk disk = disk(i);
            int place = i;
            switch (housing.places.get(i)) {
                case SATA, M2 -> { if (disk != null) drives.add(Drive.fixed(disk)); }
                case MEDIA -> drives.add(new Drive(type(drive(parts, housing, i)), disk, () -> eject(place)));
                case USB -> { if (disk != null) drives.add(new Drive("flash", disk, () -> eject(place))); }
                default -> {}
            }
        }
        for (Linked link : linked) drives.add(new Drive(type(link.box.drive), link.disk, link.box::eject));
        List<Disk> after = drives.stream().map(Drive::disk).toList();
        if (computer.on()) for (Disk disk : computer.disks()) if (!after.contains(disk)) disk.powerLost(ThreadLocalRandom.current());
        computer.drives(drives);
    }

    /** What its name in /dev starts with. */
    private static String type(Part drive) { return drive.id().replace("_drive", ""); }

    /** The disk at this place, or null. */
    private @Nullable Disk disk(int place) { return parts.getItem(place).getItem() instanceof DiskItem ? Disks.of((ServerLevel) level, parts.getItem(place)) : null; }

    /** Disks inside the housing, whether they are connected or not. */
    public final List<Disk> disks() { return IntStream.range(0, housing.places.size()).mapToObj(this::disk).filter(Objects::nonNull).toList(); }

    private void eject(int place) {
        ItemStack out = parts.getItem(place);
        Disks.mark(out, disk(place));
        parts.setItem(place, ItemStack.EMPTY);
        Block.popResourceFromFace(level, worldPosition, getBlockState().hasProperty(MachineBlock.Facing.FACING) ? getBlockState().getValue(MachineBlock.Facing.FACING) : Direction.UP, out);
    }

    /** Looks for drives and programmers that touch it or are on its USB cables, and writes new labels on the disks inside. */
    private void look() {
        if (getBlockState().getBlock() instanceof MachineBlock block && block.ports(getBlockState()).stream().noneMatch(p -> p.bus() == Bus.USB)) return;
        var bus = LevelNetwork.of((ServerLevel) level).bus;
        Set<ExternalDrive> boxes = new LinkedHashSet<>();
        List<Programmer> programmers = new ArrayList<>();
        Set<Object> around = new LinkedHashSet<>();
        for (Direction side : Direction.values()) if (level.isLoaded(worldPosition.relative(side))) around.add(level.getBlockEntity(worldPosition.relative(side)));
        for (var at : bus.connected(new PortKey(Convert.key(worldPosition), "usb"))) around.add(bus.machine(at));
        for (Object machine : around) {
            if (machine instanceof ExternalDrive box) boxes.add(box);
            if (machine instanceof ChipSocket socket) programmers.add(socket);
        }
        computer.programmers(programmers);
        List<Linked> found = boxes.stream().map(box -> new Linked(box, box.disk())).toList();
        if (!found.equals(linked)) {
            linked = found;
            connectDrives();
        }
        for (int i = 0; i < housing.places.size(); i++) if (parts.getItem(i).getItem() instanceof DiskItem) Disks.mark(parts.getItem(i), disk(i));
    }

    /** Stops at once. Disks may lose what they were writing. */
    private void crash() {
        for (Disk disk : computer.disks()) disk.powerLost(ThreadLocalRandom.current());
        computer.stop();
    }

    /** Damages each part by what its tier takes. */
    private void damage(ToIntFunction<Tier> amount, boolean processorsOnly) {
        boolean hurt = false;
        for (int i = 0; i < parts.getContainerSize(); i++) {
            ItemStack stack = parts.getItem(i);
            if (!(stack.getItem() instanceof PartItem item) || processorsOnly && item.part.role != Part.Role.PROCESSOR) continue;
            int damage = amount.applyAsInt(item.part.tier);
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
        return out + String.format(Locale.ROOT, "%d steps a tick, %d bytes of memory\nusing %d%s W, %.0f degrees\n", rig.steps(), build.memory(), rig.draw() / 1000, limit, rig.temperature());
    }

    public final Rig rig() { return rig; }

    public final void toggle() {
        rig.switchedOn = !rig.switchedOn;
        changed();
    }

    // Settings and sites

    @Override public Set<String> settingNames() { return Set.of(NAME, "channel", "disk", "parts", "system", "scratches", SOFTWARE, PASSWORD, ARCHIVE, POST, FILE); }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel) setUp();
    }

    /** Disks by the names of their kinds, such as "hdd floppy:install cd:radar". What follows is software, or an installer. */
    static List<ItemStack> disks(String names) {
        return Arrays.stream(names.split("[\\s,]+")).filter(name -> !name.isEmpty())
                .map(name -> name.split(":", 2)).map(parts -> parts.length == 1 ? Content.disk(parts[0]) : parts[1].equals(INSTALL) ? Content.installDisk(Disk.Kind.valueOf(parts[0].toUpperCase(Locale.ROOT)))
                        : Content.softwareDisk(Disk.Kind.valueOf(parts[0].toUpperCase(Locale.ROOT)), Software.valueOf(parts[1].toUpperCase(Locale.ROOT)))).toList();
    }

    /** Files that a site puts on a machine, by path. */
    static Map<String, String> files(MachineBlockEntity machine) {
        return machine.take(FILE).entrySet().stream().collect(Collectors.toMap(e -> e.getKey().substring(FILE.length()), Map.Entry::getValue));
    }

    /** Puts a disk in, with a drive for it if there is none. Returns whether it fits. */
    private boolean put(ItemStack stack) {
        int place = place(stack);
        Part drive = ((DiskItem) stack.getItem()).kind.drive();
        if (place < 0 && drive != null) {
            fill(List.of(Content.part(drive)));
            place = place(stack);
        }
        if (place >= 0) parts.getItems().set(place, stack);
        return place >= 0;
    }

    /** Builds what the site asks for, or brings a computer from an older version up to date. Once. */
    private void setUp() {
        if (fresh) {
            fresh = false;
            ServerLevel server = (ServerLevel) level;
            if (!setting("parts").isEmpty()) {
                parts.getItems().replaceAll(stack -> ItemStack.EMPTY);
                fill(words("parts").stream().map(Content::part).toList());
            }
            List<ItemStack> stacks = new ArrayList<>(disks(setting("disk")));
            int first = housing.places.indexOf(housing.places.contains(Socket.SATA) ? Socket.SATA : Socket.USB);
            if (before != null) for (int i = first; i < housing.places.size(); i++) stacks.add(parts.getItems().set(i, ItemStack.EMPTY));
            List<Disk> disks = new ArrayList<>();
            for (int i = 0; i < stacks.size(); i++) {
                ItemStack stack = stacks.get(i);
                boolean fits = !stack.isEmpty() && put(stack);
                // What no longer fits anywhere stays where it was, until someone takes it out.
                if (!stack.isEmpty() && !fits && before != null && parts.getItem(first + i).isEmpty()) parts.getItems().set(first + i, stack);
                disks.add(fits ? Disks.of(server, stack) : null);
            }
            for (Disk disk : disks) if (disk != null) disk.scratch(setting("scratches", 0));
            Map<String, String> files = before != null ? before : files(this);
            if (computer.simple()) computer.files(before != null ? Lodestar.rename(files, disks, null) : files);
            else installSystem(disks, files);
            before = null;
            for (String done : List.of("parts", "disk", "system", "scratches", SOFTWARE, PASSWORD, ARCHIVE)) if (!setting(done).isEmpty()) configure(done, "");
            ready();
        }
        computer.chart(Charts.of((ServerLevel) level, worldPosition));
        refit();
    }

    /** What it starts from when it is new. */
    Disk.Kind boot() { return Disk.Kind.HDD; }

    /** Gives one that somebody just put down the disk and the system that new ones have. */
    final void outfit() {
        fresh = true;
        if (level instanceof ServerLevel) setUp();
    }

    /** All that is in it. */
    final ItemContainerContents contents() { return ItemContainerContents.fromItems(parts.getItems()); }

    final void refill(ItemContainerContents inside) {
        inside.copyInto(parts.getItems());
        parts.setChanged();
    }

    /** Files that every new one has, unless its site has others. */
    Map<String, String> usual() { return Map.of(); }

    /** Everything that the site asks for is in it now. */
    void ready() {}

    /** Gives it the disk with a system that it needs, and puts its files there. */
    private void installSystem(List<Disk> disks, Map<String, String> files) {
        Disk boot = disks.stream().filter(disk -> disk != null && disk.kind.fixed()).findFirst().orElse(null);
        boolean wanted = !setting("system").equals("none");
        if (boot == null && wanted) {
            ItemStack stack = Content.disk(boot());
            int free = IntStream.range(0, housing.places.size()).filter(i -> housing.places.get(i) == Socket.SATA && parts.getItem(i).isEmpty()).findFirst().orElse(-1);
            if (free < 0 || housing.open() && board(parts, housing) == null && files.isEmpty()) return;
            parts.getItems().set(free, stack);
            boot = Disks.of((ServerLevel) level, stack);
        }
        if (boot != null && wanted) {
            if (before != null) Lodestar.makeRoom(boot, Math.max(disks.indexOf(boot), 0));
            Lodestar.install(boot, setting(NAME).matches(Disk.NAME) ? setting(NAME) : "");
        }
        if (before != null) {
            if (boot != null) Lodestar.move(files, disks, boot);
            return;
        }
        // Files for other disks name their folder in /media.
        Disk system = boot;
        Map<String, Disk> folders = Lodestar.folders(disks.stream().filter(disk -> disk != null && disk != system).toList());
        Map<String, String> own = new HashMap<>();
        files.forEach((path, text) -> {
            String[] parts = path.split("/", 3);
            if (parts.length == 3 && parts[0].equals("media") && folders.containsKey(parts[1])) folders.get(parts[1]).fill(Map.of(parts[2], text));
            else own.put(path, text);
        });
        usual().forEach(own::putIfAbsent);
        if (boot != null) for (Software software : Software.values()) if (words(SOFTWARE).contains(software.name().toLowerCase(Locale.ROOT))) boot.fill(software.installed());
        if (boot != null) Lodestar.fill(boot, own);
        if (boot != null && !setting(PASSWORD).isEmpty()) Lodestar.lock(boot, setting(PASSWORD));
    }

    private List<String> words(String setting) { return Arrays.stream(setting(setting).split("[\\s,]+")).filter(word -> !word.isEmpty()).toList(); }

    // Work

    @Override public PowerSpec power(String port) { return port.equals("power") ? PowerSpec.load(rig.demand(), 1) : PowerSpec.NONE; }

    @Override public void powered(String port, PowerResult result) { if (port.equals("power")) rig.powered(result.received()); }

    @Override public void receive(String port, Frame frame) { if (rig.build().network() || radio != null) computer.heard(frame); }

    @Override public void overhear(String port, Frame frame) { if (rig.build().network() || radio != null) computer.overheard(frame); }

    final void emit(String port, Frame frame) { if (outbox != null) outbox.send(port, frame); }

    /** Sends what the computer has to say, straight to a machine that touches it if there is a control card. */
    private void send(Frame frame) {
        if (outbox == null) return;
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
        computer.time(level.getDayTime());
        if (on && !computer.on()) computer.start();
        else if (!on && computer.on()) {
            if (rig.state() == Rig.State.SWITCHED_OFF) computer.shutDown();
            else crash();
        }
        active(on);
        if (level.getGameTime() % LOOK_TICKS == 0) look();
        listen(on);
        computer.limits(rig.steps(), rig.build().memory());
        // Without a graphics card its screens are dark, but they keep their sessions for the next one.
        if (rig.build().ttys() > 0) computer.ttys(rig.build().ttys());
        computer.address(address());
        computer.tick();
        if ((level.getGameTime() + worldPosition.hashCode()) % RECORD_TICKS == 0) Directory.of((ServerLevel) level).record(worldPosition, computer);
        if (works() && !setting(POST).isEmpty() && (level.getGameTime() + worldPosition.hashCode()) % POST_TICKS == 0) postman.accept((ServerLevel) level, this);
        if (savedChanges != computer.fileChanges()) changed();
        savedChanges = computer.fileChanges();
        String name = computer.on() ? computer.name() : called;
        if (name.equals(called)) return;
        called = name;
        rejoin();
    }

    /** The name that its system has goes before the one that the site gave it. */
    @Override public String address() { return called == null || called.isEmpty() ? super.address() : called; }

    /** Hears the machines that touch it, and keeps its radio up. */
    private void listen(boolean on) {
        int every = rig.build().control();
        if (on && every > 0 && level.getGameTime() % every == 0) for (Direction side : Direction.values())
            if (level.getBlockEntity(worldPosition.relative(side)) instanceof MachineBlockEntity machine && machine.state() != null)
                computer.heard(new Frame(machine.address(), Frame.EVERYONE, Frame.STATE, machine.kind() + " " + machine.state()));
        if (level.getGameTime() % LOOK_TICKS == 0) clear = !Devices.jammed((ServerLevel) level, worldPosition);
        Radio wanted = on && clear && rig.build().radio() > 0 ? wireless(new Radio(computer.channel() > 0 ? Devices.channel(computer.channel()) : Devices.channel(this), rig.build().radio())) : null;
        if (Objects.equals(wanted, radio)) return;
        radio = wanted;
        rejoin();
    }

    /** What its radio does: it is on a wireless network, or else on a channel. */
    private Radio wireless(Radio channel) {
        if (level.getGameTime() % LOOK_TICKS != 0) return radio == null || radio.network().isEmpty() ? channel : radio;
        return AccessPoint.wireless((ServerLevel) level, Convert.key(worldPosition), computer, channel);
    }

    @Override public Radio radio() { return radio; }

    /** Whether someone could type a command now. */
    public final boolean waits() { return computer.ready(); }

    public final void act(Action action, String text) { act(computer, action, text); }

    /** Runs a line of a script for someone who knows the password. */
    public final void order(String script) { computer.order(script); }

    /** Whether it runs and has a system. */
    public final boolean works() { return computer.on() && computer.system() != null; }

    /** Takes note of what it got so far. See {@link #POST}. */
    public final void post(String box) { note(POST, box); }

    /** Puts a letter into the mailbox of its owner. */
    public final void mail(String from, String when, String text) { computer.deliver(Computer.OWNER, from, when, text); }

    /** Adds lines to a file. */
    public final void write(String path, String text) { computer.append(path, text); }

    /** Throws the oldest letters of its owner away if there are more than so many. */
    public final void tidy(int most) { computer.tidy(Computer.OWNER, most); }

    static void act(Seat seat, Action action, String text) {
        switch (action) {
            case TYPE -> seat.type(text);
            case INTERRUPT -> seat.interrupt();
            case SAVE -> seat.save(text);
            case CLOSE_EDITOR -> seat.closeEditor();
            case KEY -> seat.key(text);
            case COMPLETE -> seat.complete(text);
            case RECALL -> seat.recall(text.equals("older") ? 1 : -1);
            case CLOSE -> {}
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
        // A disk takes the place of the one in the drive.
        if (place < 0) place = IntStream.range(0, housing.places.size()).filter(i -> housing.places.get(i) == Socket.MEDIA && fits(parts, housing, i, stack)).findFirst().orElse(-1);
        if (place < 0) {
            use(player);
            return;
        }
        ItemStack old = parts.getItem(place);
        parts.setItem(place, stack.split(1));
        if (!old.isEmpty()) player.getInventory().placeItemBackInInventory(old);
    }

    @Override
    protected void broken() {
        Containers.dropContents(level, worldPosition, parts);
        if (level instanceof ServerLevel server) Directory.of(server).forget(worldPosition);
    }

    @Override
    public void shock(double strength) {
        for (Disk disk : disks()) disk.shock(strength, ThreadLocalRandom.current());
        damage(tier -> Rig.shock(housing, tier, strength), false);
    }

    @Override
    public void pulse(double strength) {
        for (Disk disk : disks()) disk.pulse(strength, ThreadLocalRandom.current());
        damage(tier -> Rig.pulse(tier, strength), false);
        if (computer.on() && !rig.build().shielded()) computer.start();
    }

    // Saving

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!fresh) tag.putInt("layout", LAYOUT);
        if (before != null || computer.simple()) tag.put("files", Disks.writeFiles(before != null ? before : computer.files()));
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
        fresh = !tag.contains("layout");
        before = null;
        if (tag.contains("files")) {
            Map<String, String> files = Disks.readFiles(tag.getCompound("files"));
            if (fresh) before = files;
            else if (computer.simple()) computer.files(files);
        }
        if (level instanceof ServerLevel) setUp();
    }

    @Override
    public String reading() {
        return switch (rig.state()) {
            case RUNNING -> !computer.simple() && computer.system() == null ? "no bootable device" : computer.busy() ? "running" : "waiting";
            case SWITCHED_OFF -> "switched off";
            case INCOMPLETE -> rig.build().problem();
            case NO_POWER -> "no power";
            case OVERLOADED -> "needs more than its power supply gives";
            case OVERHEATED -> "too hot, " + Math.round(rig.temperature()) + " degrees";
        };
    }
}
