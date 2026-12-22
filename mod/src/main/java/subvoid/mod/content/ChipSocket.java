package subvoid.mod.content;

import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import subvoid.sim.hardware.Chip;
import subvoid.sim.shell.Computer;
import subvoid.sim.shell.Firmware;
import subvoid.sim.shell.Programmer;

/** The programmer: a socket for one microcontroller. Every computer that touches it, or is on the same USB cables, can flash what is in it. */
final class ChipSocket extends MachineBlockEntity implements Programmer {
    private ItemStack inside = ItemStack.EMPTY;

    ChipSocket(BlockPos pos, BlockState state) { super(pos, state); }

    @Override public @Nullable Chip chip() { return inside.getItem() instanceof MicrocontrollerItem item ? item.chip : null; }

    @Override public Firmware firmware() { return MicrocontrollerItem.firmware(inside); }

    @Override
    public void flash(Firmware firmware) {
        MicrocontrollerItem.flash(inside, firmware);
        changed();
    }

    private ItemStack swap(ItemStack stack) {
        ItemStack out = inside;
        inside = stack;
        changed();
        active(!stack.isEmpty());
        return out;
    }

    @Override public boolean usable() { return true; }
    @Override public void use(Player player) { if (!inside.isEmpty()) player.getInventory().placeItemBackInInventory(swap(ItemStack.EMPTY)); }
    @Override public boolean accepts(ItemStack stack) { return stack.getItem() instanceof MicrocontrollerItem; }

    @Override
    public void insert(Player player, ItemStack stack) {
        ItemStack old = swap(stack.split(1));
        if (!old.isEmpty()) player.getInventory().placeItemBackInInventory(old);
    }

    @Override protected void broken() { if (!inside.isEmpty()) Block.popResource(level, worldPosition, inside); }

    @Override
    public String reading() {
        if (chip() == null) return "empty";
        Firmware firmware = firmware();
        return chip().title() + ", " + (firmware.blank() ? "blank" : firmware.letters() + " letters" + (firmware.locked() ? ", locked" : ""));
    }

    // Settings and saving

    @Override public Set<String> settingNames() { return Set.of("chip", "locked", ComputerMachine.FILE); }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel) setUp();
    }

    /** Puts in the microcontroller that the site asks for, once. */
    private void setUp() {
        if (setting("chip").isEmpty()) return;
        Chip wanted = Chip.valueOf(setting("chip").toUpperCase(Locale.ROOT));
        ItemStack stack = Content.microcontroller(wanted);
        String script = ComputerMachine.files(this).getOrDefault(Computer.BOOT, "");
        if (!script.isEmpty()) MicrocontrollerItem.flash(stack, Firmware.of(script, wanted.locks() && setting("locked").equals("true")));
        configure("chip", "");
        configure("locked", "");
        swap(stack);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!inside.isEmpty()) tag.put("inside", inside.save(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        inside = tag.contains("inside") ? ItemStack.parseOptional(registries, tag.getCompound("inside")) : ItemStack.EMPTY;
        if (level instanceof ServerLevel) setUp();
    }
}
