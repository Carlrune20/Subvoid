package subvoid.mod.content;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Frame;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.MeleeItem;
import subvoid.sim.KeyLock;
import subvoid.sim.hardware.Chip;
import subvoid.sim.shell.Firmware;

/**
 * A container that people can lock. The bolted locker needs no more than a wrench. The others take any microcontroller as their lock, and it opens to
 * the code in the script on it, from its keys or over the network. While it is shut, nobody and no pipe gets at what is inside.
 */
public final class Locker extends MachineBlockEntity implements RandomizableContainer, WorldlyContainer {
    /** What a container is like.
     * @param slots how many stacks it holds
     * @param cut ticks that the welding tool needs to cut it open
     * @param demand power in milliwatts, besides that of its lock
     * @param shows how many of the things inside people see, or 0
     */
    public record Kind(int slots, int cut, long demand, int shows) {
        static final Kind BOLTED = new Kind(27, 80, 0, 0), CAGE = new Kind(27, 200, 0, 6), RACK = new Kind(5, 200, 0, 5), FRIDGE = new Kind(18, 100, 60_000, 0), SAFE = new Kind(27, 600, 0, 0),
                /** Holds nothing, and keeps a door shut. */
                DOOR = new Kind(0, 300, 0, 0);

        boolean bolted() { return this == BOLTED; }
        boolean rack() { return this == RACK; }
        boolean door() { return this == DOOR; }
    }

    /** Ticks after someone used it in which it locks itself. On a rack people take one thing after another. */
    private static final int RELOCK = 40, RELOCK_RACK = 200, RELOCK_DOOR = 100;
    private static final int LOOK_TICKS = 5;
    private static final long LOCK_DEMAND = 5_000;
    /** What a cage or a rack is wide inside, in blocks. */
    private static final double RACK_WIDTH = 13.2 / 16;
    /** How much of the light of a room a fridge gives. */
    static final int BRIGHTNESS = 6;

    /** The text of a note that lies in it. */
    public static final String NOTE = "note";

    public final Kind kind;
    private NonNullList<ItemStack> items;
    private @Nullable ResourceKey<LootTable> loot;
    private long seed;
    private boolean unpacking;
    /** The microcontroller in its lock, or nothing. */
    private ItemStack chip = ItemStack.EMPTY;
    private final KeyLock keys = new KeyLock();
    private boolean shut, powered;
    /** Whether it stays open until someone locks it, because of an order from the network or because someone forced it. */
    private boolean held;
    /** Whether a new safe has got its lock, and whether someone took it from the one that it was before. */
    private boolean fitted, stripped;
    private int viewers, relock = -1;
    /** What people see in it. */
    private List<ItemStack> shown = List.of();

    Locker(BlockPos pos, BlockState state, Kind kind) {
        super(pos, state);
        this.kind = kind;
        items = NonNullList.withSize(kind.slots, ItemStack.EMPTY);
    }

    // The lock

    public boolean shut() { return shut; }

    public boolean powered() { return powered; }

    /** Whether there is a lock with keys on it. */
    public boolean fitted() { return !chip.isEmpty(); }

    public boolean busy() { return keys.busy(); }

    /** The numbers that open it, or nothing. */
    String code() { return KeyLock.code(MicrocontrollerItem.firmware(chip).script()); }

    private boolean works() { return powered && fitted(); }

    /** Tries a code from the keys. */
    KeyLock.Answer enter(String code) {
        KeyLock.Answer answer = keys.enter(code, code());
        if (answer == KeyLock.Answer.RIGHT) {
            held = false;
            shut(false);
            relock = RELOCK_RACK;
        } else if (answer == KeyLock.Answer.WRONG) sound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.8f, 0.6f);
        return answer;
    }

    /** Gives an open lock another code. Returns whether it took it. Soon after that it locks. */
    boolean code(String code) {
        Firmware firmware = MicrocontrollerItem.firmware(chip);
        String script = KeyLock.with(firmware.script(), code);
        if (shut || !works() || !KeyLock.valid(code) || script.length() > ((MicrocontrollerItem) chip.getItem()).chip.firmware) return false;
        MicrocontrollerItem.flash(chip, Firmware.of(script, firmware.locked()));
        sound(SoundEvents.NOTE_BLOCK_BIT.value(), 0.6f, 1.6f);
        relock = RELOCK_RACK;
        changed();
        return true;
    }

    /** Locks it, if it has a code. */
    void lock() {
        if (shut || !works() || code().isEmpty()) return;
        held = false;
        shut(true);
    }

    private void shut(boolean shut) {
        relock = -1;
        if (this.shut == shut) return;
        this.shut = shut;
        changed();
        look();
        sync();
        sound(shut ? SoundEvents.IRON_DOOR_CLOSE : SoundEvents.IRON_DOOR_OPEN, 0.5f, shut ? 1.5f : 1.3f);
    }

    private void sound(SoundEvent sound, float volume, float pitch) { level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, volume, pitch); }

    /** Shows how the lock is doing. */
    private void look() {
        LockedBlock.Lock lock = kind.bolted() || !fitted() ? kind.bolted() && shut ? LockedBlock.Lock.LOCKED : LockedBlock.Lock.NONE : !powered ? LockedBlock.Lock.DARK : shut ? LockedBlock.Lock.LOCKED : LockedBlock.Lock.OPEN;
        BlockState state = ((LockedBlock) getBlockState().getBlock()).with(getBlockState(), lock, vials());
        if (state != getBlockState()) level.setBlock(worldPosition, state, Block.UPDATE_ALL);
    }

    private int vials() {
        // Nobody knows yet what is in a fridge that waits for its loot
        if (loot != null) return 3;
        int used = (int) items.stream().filter(stack -> !stack.isEmpty()).count();
        return used == 0 ? 0 : Math.min(3, 1 + 2 * used / kind.slots);
    }

    // Tools

    /** Whether a crowbar has something to do here. One that someone holds while they open a container must not break its lock. */
    public boolean pries(boolean sneaking) { return kind.bolted() ? shut : fitted() && (shut || sneaking); }

    /** What a crowbar does in the end: it bends the bolts of a locker, and tears the lock off any other. That one stays shut. */
    public void pried(Player player) {
        if (kind.bolted()) {
            shut(false);
            return;
        }
        Block.popResourceFromFace(level, worldPosition, getBlockState().getValue(MachineBlock.Facing.FACING), chip);
        chip = ItemStack.EMPTY;
        stripped = true;
        relock = -1;
        changed();
        look();
        if (shut) player.displayClientMessage(Component.translatable("subvoid.lock.torn_off"), true);
    }

    /** The welding tool has cut it open. That needs no power and no lock. */
    void cut() {
        held = true;
        shut(false);
        level.gameEvent(null, GameEvent.BLOCK_OPEN, worldPosition);
    }

    static void sparks(ServerLevel level, Vec3 at) {
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 4, 0.05, 0.05, 0.05, 0.12);
        level.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 1, 0, 0, 0, 0);
    }

    /** Only military electronics hold on through a pulse. */
    @Override
    public void pulse(double strength) {
        if (!shut || !fitted() || ((MicrocontrollerItem) chip.getItem()).chip == Chip.MILITARY) return;
        held = true;
        shut(false);
    }

    // Power and data

    @Override public PowerSpec power(String port) { return port.equals("power") && (fitted() || kind.demand > 0) ? PowerSpec.load(kind.demand + (fitted() ? LOCK_DEMAND : 0), 1) : PowerSpec.NONE; }

    @Override
    public void powered(String port, PowerResult result) {
        boolean now = result.received() * 2 >= kind.demand + LOCK_DEMAND / 2 && result.received() > 0;
        if (!port.equals("power") || now == powered) return;
        powered = now;
        if (kind.demand > 0) {
            active(powered);
            shine(powered ? BRIGHTNESS : 0);
        }
        look();
    }

    /** A code opens it until someone sends 0. Orders to everyone and short numbers are not for a lock. */
    @Override
    public void receive(String port, Frame frame) {
        String order = frame.body().strip();
        if (!frame.topic().equals(Frame.SET) || !frame.to().equals(address()) || !works()) return;
        if (order.equals("0")) lock();
        else if (KeyLock.valid(order) && enter(order) == KeyLock.Answer.RIGHT) held = true;
    }

    /** Without a lock it has nothing to say. */
    @Override protected @Nullable String state() { return works() ? shut ? "0" : "1" : null; }

    @Override
    protected void run(Outbox outbox) {
        if (!setting("code").isEmpty() || !setting("chip").isEmpty() || !setting("locked").isEmpty() || !fitted) setUp();
        keys.tick();
        if (viewers == 0 && relock > 0 && --relock == 0 && !held) lock();
        if (level.getGameTime() % LOOK_TICKS != 0) return;
        if (kind.shows > 0) show();
        if (kind == Kind.FRIDGE) look();
    }

    @Override
    public String reading() {
        String things = loot == null ? items.stream().filter(stack -> !stack.isEmpty()).count() + " of " + kind.slots + " places used" : "sealed";
        if (kind.bolted()) return (shut ? "bolted shut" : "open") + (shut ? "" : ", " + things);
        String lock = !fitted() ? shut ? "locked, without keys" : "no lock" : (shut ? "locked" : "open") + (code().isEmpty() ? ", no code" : "") + (powered ? "" : ", no power");
        return lock + (shut || kind.door() ? "" : ", " + things);
    }

    // People

    @Override public boolean usable() { return true; }

    @Override
    public void use(Player player, Vec3 point) {
        if (shut) {
            if (kind.bolted()) say(player, "bolted");
            else if (!fitted()) say(player, "no_keys");
            else if (!powered) say(player, "no_power");
            else LockMenu.open(player, this);
        } else if (player.isSecondaryUseActive() && fitted()) {
            if (powered) LockMenu.open(player, this);
            else say(player, "no_power");
        } else if (kind.rack()) take(player, point);
        else open(player);
    }

    private static void say(Player player, String what) { player.displayClientMessage(Component.translatable("subvoid.lock." + what), true); }

    /** Shows someone what is inside. */
    void open(Player player) {
        if (kind.rack()) return;
        if (kind.door()) {
            relock = held ? -1 : RELOCK_DOOR;
            Structures.ContainerDoor.openBeside(level, worldPosition);
            return;
        }
        if (player.isSpectator() && loot != null) return;
        player.openMenu(new SimpleMenuProvider((id, inventory, someone) -> {
            unpackLootTable(someone);
            return new ChestMenu(kind.slots == 18 ? MenuType.GENERIC_9x2 : MenuType.GENERIC_9x3, id, inventory, this, kind.slots / 9);
        }, getBlockState().getBlock().getName()));
    }

    @Override
    public boolean accepts(ItemStack stack, Player player, Vec3 point) {
        if (kind.bolted()) return MeleeItem.wrench(stack) && !shut;
        if (!fitted() && stack.getItem() instanceof MicrocontrollerItem) return true;
        return kind.rack() && !shut && canPlaceItem(0, stack) && shown.stream().filter(gun -> !gun.isEmpty()).count() < kind.slots;
    }

    @Override
    public void insert(Player player, ItemStack stack, Vec3 point) {
        if (kind.bolted()) {
            shut(true);
            sound(Guns.sound("melee.wrench"), 1, 1);
        } else if (stack.getItem() instanceof MicrocontrollerItem) {
            // A new lock on a shut one has to know what opens it
            if (shut && KeyLock.code(MicrocontrollerItem.firmware(stack).script()).isEmpty()) {
                say(player, "chip_needs_code");
                return;
            }
            chip = player.hasInfiniteMaterials() ? stack.copyWithCount(1) : stack.split(1);
            powered = false;
            changed();
            look();
            sound(SoundEvents.IRON_TRAPDOOR_CLOSE, 0.5f, 1.6f);
            say(player, code().isEmpty() ? "fitted_blank" : "fitted");
        } else place(pointed(point)).filter(slot -> items.get(slot).isEmpty()).findFirst().ifPresent(slot -> {
            setItem(slot, stack.split(1));
            touched();
            sound(SoundEvents.ARMOR_EQUIP_IRON.value(), 0.7f, 1);
        });
    }

    private void take(Player player, Vec3 point) {
        unpackLootTable(player);
        place(pointed(point)).filter(slot -> !items.get(slot).isEmpty()).findFirst().ifPresent(slot -> {
            player.getInventory().placeItemBackInInventory(removeItemNoUpdate(slot));
            touched();
            sound(SoundEvents.ARMOR_EQUIP_IRON.value(), 0.7f, 1.3f);
        });
    }

    /** The places of a rack, those near this one first. */
    private IntStream place(int first) { return IntStream.range(0, kind.slots).boxed().sorted(Comparator.comparingInt(slot -> Math.abs(slot - first))).mapToInt(slot -> slot); }

    /** The place that someone points at, from the left as they see it. */
    private int pointed(Vec3 point) {
        Vec3 right = Vec3.atLowerCornerOf(getBlockState().getValue(MachineBlock.Facing.FACING).getCounterClockWise().getNormal());
        return Math.clamp((int) Math.floor((point.subtract(worldPosition.getCenter()).dot(right) / RACK_WIDTH + 0.5) * kind.slots), 0, kind.slots - 1);
    }

    /** Someone used it, and it locks soon after them. */
    private void touched() {
        show();
        if (!held) relock = kind.rack() ? RELOCK_RACK : RELOCK;
    }

    @Override public void startOpen(Player player) { if (!player.isSpectator() && viewers++ == 0) sound(SoundEvents.IRON_TRAPDOOR_OPEN, 0.4f, 0.8f); }

    @Override
    public void stopOpen(Player player) {
        if (player.isSpectator() || viewers == 0 || --viewers > 0) return;
        if (!shut) sound(SoundEvents.IRON_TRAPDOOR_CLOSE, 0.4f, 0.8f);
        touched();
    }

    // What people see from outside

    private void show() {
        if (level.isClientSide || kind.shows == 0) return;
        unpackLootTable(null);
        List<ItemStack> now = new ArrayList<>();
        if (kind.rack()) items.forEach(stack -> now.add(stack.copy()));
        else for (ItemStack stack : items) if (!stack.isEmpty() && now.size() < kind.shows && now.stream().noneMatch(other -> ItemStack.isSameItem(other, stack))) now.add(stack.copyWithCount(1));
        if (now.size() == shown.size() && IntStream.range(0, now.size()).allMatch(i -> ItemStack.matches(now.get(i), shown.get(i)))) return;
        shown = now;
        sync();
    }

    /** What can be seen in it from outside. On a rack, every place counts. */
    public List<ItemStack> shown() { return shown; }

    @Override
    protected void writeClient(CompoundTag tag) {
        tag.putBoolean("shut", shut);
        tag.putBoolean("fitted", fitted());
        ListTag list = new ListTag();
        for (ItemStack stack : shown) list.add(stack.saveOptional(level.registryAccess()));
        tag.put("shown", list);
    }

    @Override
    protected void readClient(CompoundTag tag) {
        shut = tag.getBoolean("shut");
        // Clients only need to know that there is one
        chip = tag.getBoolean("fitted") ? Content.microcontroller(Chip.BASIC) : ItemStack.EMPTY;
        if (level != null) shown = tag.getList("shown", Tag.TAG_COMPOUND).stream().map(stack -> ItemStack.parseOptional(level.registryAccess(), (CompoundTag) stack)).toList();
    }

    // Container

    @Override public int getContainerSize() { return kind.slots; }

    @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty) && loot == null; }

    @Override
    public ItemStack getItem(int slot) {
        unpackLootTable(null);
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int count) {
        unpackLootTable(null);
        ItemStack taken = ContainerHelper.removeItem(items, slot, count);
        if (!taken.isEmpty()) setChanged();
        return taken;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        unpackLootTable(null);
        ItemStack taken = ContainerHelper.takeItem(items, slot);
        setChanged();
        return taken;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        unpackLootTable(null);
        items.set(slot, stack);
        stack.limitSize(getMaxStackSize(stack));
        setChanged();
    }

    @Override public int getMaxStackSize() { return kind.rack() ? 1 : Item.ABSOLUTE_MAX_STACK_SIZE; }

    /** A rack is for weapons. */
    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return !kind.rack() || Guns.gun(stack) != null || MeleeItem.melee(stack) != null; }

    @Override public boolean stillValid(Player player) { return !shut && Container.stillValidBlockEntity(this, player); }

    @Override public void clearContent() { items.clear(); }

    @Override public int[] getSlotsForFace(Direction side) { return shut ? new int[0] : IntStream.range(0, kind.slots).toArray(); }

    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction side) { return !shut && canPlaceItem(slot, stack); }

    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) { return !shut; }

    /** A note from a site joins whatever else is in here. */
    @Override
    public void unpackLootTable(@Nullable Player player) {
        if (unpacking) return;
        unpacking = true;
        RandomizableContainer.super.unpackLootTable(player);
        unpacking = false;
        String note = setting(NOTE);
        if (note.isEmpty() || level == null || level.isClientSide) return;
        configure(NOTE, "");
        List<Integer> free = IntStream.range(0, items.size()).filter(slot -> items.get(slot).isEmpty()).boxed().toList();
        if (!free.isEmpty()) items.set(free.get(level.random.nextInt(free.size())), NoteItem.of(note));
        changed();
    }

    @Override public @Nullable ResourceKey<LootTable> getLootTable() { return loot; }
    @Override public void setLootTable(@Nullable ResourceKey<LootTable> loot) { this.loot = loot; }
    @Override public long getLootTableSeed() { return seed; }
    @Override public void setLootTableSeed(long seed) { this.seed = seed; }

    /** What was in it falls out, with the microcontroller. */
    @Override
    protected void broken() {
        unpackLootTable(null);
        Containers.dropContents(level, worldPosition, items);
        if (fitted()) Block.popResource(level, worldPosition, chip);
        items.clear();
    }

    /** A safe comes with a lock, but only once. */
    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (kind == Kind.SAFE) components.set(Content.NO_LOCK.get(), true);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput components) {
        super.applyImplicitComponents(components);
        if (components.getOrDefault(Content.NO_LOCK, false)) stripped = true;
    }

    // Settings and saving

    /** {@code chip} is the kind of microcontroller and {@code code} what opens it, and then it starts locked. {@code locked} keeps others from reading a military one, and on a bolted locker it means the bolts. */
    @Override
    public Set<String> settingNames() { return kind.bolted() ? Set.of("locked", NOTE) : Set.of(NAME, "chip", "code", "locked", NOTE); }

    /** Does what the site asks for, once. */
    private void setUp() {
        if (kind == Kind.SAFE && !fitted && !stripped && chip.isEmpty()) chip = Content.microcontroller(Chip.INDUSTRIAL);
        fitted = true;
        String code = setting("code"), wanted = setting("chip");
        boolean secret = setting("locked").equals("true");
        for (String name : List.of("code", "chip", "locked")) if (!setting(name).isEmpty()) configure(name, "");
        if (kind.bolted()) {
            if (secret) shut(true);
        } else if (!code.isEmpty() || !wanted.isEmpty()) {
            Chip type = wanted.isEmpty() ? Chip.INDUSTRIAL : Chip.valueOf(wanted.toUpperCase(Locale.ROOT));
            chip = Content.microcontroller(type);
            if (!code.isEmpty() && !KeyLock.valid(code)) throw new IllegalArgumentException("A code has " + KeyLock.SHORTEST + " to " + KeyLock.LONGEST + " numbers, not " + code);
            if (!code.isEmpty()) MicrocontrollerItem.flash(chip, Firmware.of(KeyLock.with("", code), secret && type.locks()));
            shut(!code.isEmpty());
        }
        changed();
        look();
        sync();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!trySaveLootTable(tag)) ContainerHelper.saveAllItems(tag, items, registries);
        if (fitted()) tag.put("chip", chip.save(registries));
        tag.putBoolean("shut", shut);
        tag.putBoolean("held", held);
        tag.putBoolean("fitted", fitted);
        tag.putBoolean("stripped", stripped);
        if (relock > 0 || viewers > 0) tag.putInt("relock", Math.max(relock, 1));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(kind.slots, ItemStack.EMPTY);
        loot = null;
        if (!tryLoadLootTable(tag)) ContainerHelper.loadAllItems(tag, items, registries);
        chip = tag.contains("chip") ? ItemStack.parseOptional(registries, tag.getCompound("chip")) : ItemStack.EMPTY;
        shut = tag.getBoolean("shut");
        held = tag.getBoolean("held");
        fitted = tag.getBoolean("fitted");
        stripped = tag.getBoolean("stripped");
        relock = tag.contains("relock") ? tag.getInt("relock") : -1;
    }
}
