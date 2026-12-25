package subvoid.mod.content;

import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** The places for crystals in a field case or a block. */
public final class CrystalMenu extends AbstractContainerMenu {
    public static final int WIDTH = 176, LEFT = 8, TOP = 20, PITCH = 18;
    private static final int NOWHERE = -1;

    private final Container crystals;
    private final Crystal kind;
    /** The place of the open case in its owner's inventory. It has to stay there. */
    private final int held;
    private final ContainerData flow;
    /** Places in a row. */
    public final int across;

    /** What is in a case that someone holds. Changes go straight to the case. */
    private static final class InCase extends SimpleContainer {
        private final ItemStack stack;

        InCase(ItemStack stack) {
            super(CrystalCaseItem.crystals(stack).toArray(ItemStack[]::new));
            this.stack = stack;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            CrystalCaseItem.crystals(stack, getItems());
        }

        @Override public boolean stillValid(Player player) { return player.getMainHandItem() == stack; }
    }

    static void open(Player player, ItemStack stack) {
        int held = player.getInventory().selected;
        Crystal kind = ((CrystalCaseItem) stack.getItem()).kind;
        open(player, stack.getHoverName(), new InCase(stack), kind, held, new SimpleContainerData(1));
    }

    static void open(Player player, CrystalBank bank) {
        open(player, bank.getBlockState().getBlock().getName(), bank.crystals(), bank.kind, NOWHERE, new ContainerData() {
            @Override public int get(int index) { return (int) (bank.flow() / 1000); }
            @Override public void set(int index, int value) {}
            @Override public int getCount() { return 1; }
        });
    }

    private static void open(Player player, Component title, Container crystals, Crystal kind, int held, ContainerData flow) {
        player.openMenu(new SimpleMenuProvider((id, inventory, someone) -> new CrystalMenu(id, inventory, crystals, kind, held, flow), title), buffer -> {
            buffer.writeEnum(kind);
            buffer.writeVarInt(crystals.getContainerSize());
            buffer.writeVarInt(held + 1);
        });
    }

    /** On a client. */
    CrystalMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) { this(id, inventory, buffer.readEnum(Crystal.class), buffer.readVarInt(), buffer.readVarInt() - 1); }

    private CrystalMenu(int id, Inventory inventory, Crystal kind, int places, int held) { this(id, inventory, new SimpleContainer(places), kind, held, new SimpleContainerData(1)); }

    @SuppressWarnings("this-escape")
    private CrystalMenu(int id, Inventory inventory, Container crystals, Crystal kind, int held, ContainerData flow) {
        super(Content.CRYSTAL_MENU.get(), id);
        this.crystals = crystals;
        this.kind = kind;
        this.held = held;
        this.flow = flow;
        int places = crystals.getContainerSize();
        across = (int) Math.ceil(Math.sqrt(places));
        for (int i = 0; i < places; i++) addSlot(new Place(i));
        for (int row = 0; row < 3; row++) for (int x = 0; x < 9; x++) addSlot(new Slot(inventory, 9 + row * 9 + x, LEFT + x * PITCH, inventoryY() + row * PITCH));
        for (int x = 0; x < 9; x++) addSlot(new Hotbar(inventory, x));
        addDataSlots(flow);
    }

    private final class Place extends Slot {
        Place(int place) { super(crystals, place, LEFT + place % across * PITCH, TOP + place / across * PITCH); }

        @Override public boolean mayPlace(ItemStack stack) { return stack.getItem() instanceof CrystalItem item && item.kind == kind; }
        @Override public int getMaxStackSize() { return 1; }
    }

    private final class Hotbar extends Slot {
        Hotbar(Inventory inventory, int place) { super(inventory, place, LEFT + place * PITCH, inventoryY() + 58); }

        @Override public boolean mayPickup(Player player) { return getContainerSlot() != held; }
        @Override public boolean mayPlace(ItemStack stack) { return getContainerSlot() != held; }
    }

    public int inventoryY() { return TOP + across * PITCH + 18; }

    public int places() { return crystals.getContainerSize(); }

    private List<ItemStack> stacks() { return IntStream.range(0, places()).mapToObj(crystals::getItem).toList(); }

    public long stored() { return Crystal.stored(stacks()); }

    public long capacity() { return Crystal.capacity(stacks()); }

    /** The charge in mAh, for people. */
    public String charge() { return Crystal.mah(stored()); }

    public String most() { return Crystal.mah(capacity()); }

    /** What a block takes in, or gives if negative. */
    public int watts() { return flow.get(0); }

    /** The number keys swap with a place in the hotbar without asking it. */
    @Override
    public void clicked(int slot, int button, ClickType type, Player player) { if (type != ClickType.SWAP || held == NOWHERE || button != held) super.clicked(slot, button, type, player); }

    @Override public boolean stillValid(Player player) { return crystals.stillValid(player); }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), before = stack.copy();
        if (!(index < places() ? moveItemStackTo(stack, places(), slots.size(), true) : moveItemStackTo(stack, 0, places(), false))) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return before;
    }
}
