package subvoid.mod.body;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import org.jetbrains.annotations.Nullable;

/** The backpack on someone's back, in the first slot, and what is in it, in the others. The item keeps its contents, so they stay in it when it is taken off. */
public final class Pack implements Container {
    /** The slots of the largest one. */
    public static final int MOST = 27;

    private ItemStack worn = ItemStack.EMPTY;
    private final NonNullList<ItemStack> items = NonNullList.withSize(MOST, ItemStack.EMPTY);

    static final IAttachmentSerializer<CompoundTag, Pack> SERIALIZER = new IAttachmentSerializer<>() {
        @Override
        public Pack read(IAttachmentHolder holder, CompoundTag tag, HolderLookup.Provider registries) {
            Pack pack = new Pack();
            pack.setItem(0, ItemStack.parseOptional(registries, tag));
            return pack;
        }

        @Override public @Nullable CompoundTag write(Pack pack, HolderLookup.Provider registries) { return pack.worn.isEmpty() ? null : (CompoundTag) pack.worn.save(registries); }
    };

    public ItemStack worn() { return worn; }

    /** How many slots there are now. */
    public int slots() { return BackpackItem.slots(worn); }

    public int used() { return (int) items.stream().filter(stack -> !stack.isEmpty()).count(); }

    /** Puts as much of a stack in as fits, and takes that from the stack. */
    boolean store(ItemStack stack) {
        if (stack.isEmpty() || !stack.canFitInsideContainerItems()) return false;
        int before = stack.getCount();
        for (int i = 0; i < slots() && !stack.isEmpty(); i++) {
            ItemStack there = items.get(i);
            if (ItemStack.isSameItemSameComponents(there, stack)) {
                int moved = Math.min(stack.getCount(), there.getMaxStackSize() - there.getCount());
                there.grow(moved);
                stack.shrink(moved);
            }
        }
        for (int i = 0; i < slots() && !stack.isEmpty(); i++) if (items.get(i).isEmpty()) items.set(i, stack.split(stack.getMaxStackSize()));
        if (stack.getCount() == before) return false;
        setChanged();
        return true;
    }

    /** Writes the contents into the item. */
    @Override
    public void setChanged() {
        if (worn.isEmpty()) return;
        if (used() == 0) worn.remove(DataComponents.CONTAINER);
        else worn.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items.subList(0, slots())));
    }

    @Override public int getContainerSize() { return 1 + MOST; }
    @Override public boolean isEmpty() { return worn.isEmpty(); }
    @Override public ItemStack getItem(int slot) { return slot == 0 ? worn : items.get(slot - 1); }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot == 0) {
            worn = stack;
            items.clear();
            worn.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(items);
        } else {
            items.set(slot - 1, stack);
            setChanged();
        }
    }

    @Override
    public ItemStack removeItem(int slot, int count) {
        if (slot == 0) return count > 0 ? removeItemNoUpdate(0) : ItemStack.EMPTY;
        ItemStack taken = ContainerHelper.removeItem(items, slot - 1, count);
        if (!taken.isEmpty()) setChanged();
        return taken;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        ItemStack taken = getItem(slot);
        setItem(slot, ItemStack.EMPTY);
        return taken;
    }

    @Override public boolean stillValid(Player player) { return true; }
    @Override public void clearContent() { setItem(0, ItemStack.EMPTY); }
}
