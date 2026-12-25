package subvoid.mod.content;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import subvoid.sim.hardware.Part;
import subvoid.sim.shell.Disk;

/** A drive in its own box. Every computer that touches it, or is on the same USB cables, can use what is in it. */
final class ExternalDrive extends MachineBlockEntity {
    final Part drive;
    private ItemStack inside = ItemStack.EMPTY;

    ExternalDrive(BlockPos pos, BlockState state, Part drive) {
        super(pos, state);
        this.drive = drive;
    }

    /** The disk in it, or null. */
    @Nullable Disk disk() { return inside.isEmpty() ? null : Disks.of((ServerLevel) level, inside); }

    private void hold(ItemStack stack) {
        inside = stack;
        changed();
        active(!stack.isEmpty());
    }

    /** Pushes out what is in it. */
    void eject() {
        ItemStack out = take();
        if (!out.isEmpty()) Block.popResourceFromFace(level, worldPosition, getBlockState().getValue(MachineBlock.Facing.FACING), out);
    }

    private ItemStack take() {
        ItemStack out = inside;
        if (!out.isEmpty()) Disks.mark(out, disk());
        hold(ItemStack.EMPTY);
        return out;
    }

    @Override public boolean usable() { return true; }
    @Override public void use(Player player) { if (!inside.isEmpty()) player.getInventory().placeItemBackInInventory(take()); }
    @Override public boolean accepts(ItemStack stack) { return stack.getItem() instanceof DiskItem item && item.kind.fits(drive); }

    @Override
    public void insert(Player player, ItemStack stack) {
        ItemStack old = take();
        hold(stack.split(1));
        if (!old.isEmpty()) player.getInventory().placeItemBackInInventory(old);
    }

    @Override protected void broken() { if (!inside.isEmpty()) Block.popResource(level, worldPosition, take()); }

    @Override public void shock(double strength) { if (!inside.isEmpty()) disk().shock(strength, ThreadLocalRandom.current()); }
    @Override public void pulse(double strength) { if (!inside.isEmpty()) disk().pulse(strength, ThreadLocalRandom.current()); }

    @Override
    public String reading() {
        Disk disk = disk();
        return disk == null ? "empty" : disk.kind.title + (disk.label().isEmpty() ? "" : " " + disk.label());
    }

    // Settings and saving

    @Override public Set<String> settingNames() { return Set.of("disk", "label", "scratches", ComputerMachine.FILE); }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel) setUp();
    }

    /** Puts in the disk that the site asks for, once. */
    private void setUp() {
        List<ItemStack> wanted = ComputerMachine.disks(setting("disk")).stream().filter(this::accepts).toList();
        if (wanted.isEmpty()) return;
        ItemStack stack = wanted.getFirst();
        Disk disk = Disks.of((ServerLevel) level, stack);
        disk.fill(ComputerMachine.files(this));
        disk.scratch(setting("scratches", 0));
        disk.label(setting("label"));
        for (String done : List.of("disk", "label", "scratches")) configure(done, "");
        hold(stack);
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
