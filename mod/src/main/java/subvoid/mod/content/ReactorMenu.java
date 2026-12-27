package subvoid.mod.content;

import java.util.function.IntConsumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import subvoid.sim.steam.Core;

/** The grid of a reactor, and its numbers. */
public final class ReactorMenu extends AbstractContainerMenu {
    /** What each number is. Heat is in tens of watts, and the others in degrees or percent. */
    public static final int TEMPERATURE = 0, HEAT = 1, BOILING = 2, WATER = 3, STEAM = 4, RODS = 5, WANTED = 6, COLUMNS = 7, NUMBERS = 8;
    /** Buttons for the control rods: all the way in, and a tenth in or out. */
    public static final int DROP = 0, IN = 1, OUT = 2;
    private static final int STEP = 10;
    public static final int LEFT = 8, TOP = 20, PITCH = 18, INVENTORY = TOP + Core.ROWS * PITCH + 18;
    private static final int PLACES = Reactor.MOST * Core.ROWS;

    private final Container parts;
    private final ContainerData numbers;
    private final IntConsumer rods;

    static void open(Player player, Reactor reactor) {
        player.openMenu(new SimpleMenuProvider((id, inventory, someone) -> new ReactorMenu(id, inventory, reactor.parts(), reactor.numbers(), reactor::rods), reactor.getBlockState().getBlock().getName()));
    }

    /** On a client. */
    ReactorMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) { this(id, inventory, new SimpleContainer(PLACES), new SimpleContainerData(NUMBERS), rods -> {}); }

    @SuppressWarnings("this-escape")
    private ReactorMenu(int id, Inventory inventory, Container parts, ContainerData numbers, IntConsumer rods) {
        super(Content.REACTOR_MENU.get(), id);
        this.parts = parts;
        this.numbers = numbers;
        this.rods = rods;
        for (int i = 0; i < PLACES; i++) addSlot(new Place(i));
        for (int row = 0; row < 3; row++) for (int x = 0; x < 9; x++) addSlot(new Slot(inventory, 9 + row * 9 + x, LEFT + x * PITCH, INVENTORY + row * PITCH));
        for (int x = 0; x < 9; x++) addSlot(new Slot(inventory, x, LEFT + x * PITCH, INVENTORY + 58));
        addDataSlots(numbers);
    }

    private final class Place extends Slot {
        Place(int place) { super(parts, place, LEFT + place % Reactor.MOST * PITCH, TOP + place / Reactor.MOST * PITCH); }

        @Override public boolean mayPlace(ItemStack stack) { return isActive() && Reactor.part(stack) != null; }
        @Override public int getMaxStackSize() { return 1; }
        @Override public boolean isActive() { return getContainerSlot() % Reactor.MOST < number(COLUMNS); }
    }

    public int number(int which) { return numbers.get(which); }

    /** What is in the grid now. */
    public Core.Part[] grid() { return Reactor.grid(parts, Math.clamp(number(COLUMNS), Reactor.LEAST, Reactor.MOST)); }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        switch (button) {
            case DROP -> rods.accept(0);
            case IN -> rods.accept(number(WANTED) - STEP);
            case OUT -> rods.accept(number(WANTED) + STEP);
            default -> { return false; }
        }
        return true;
    }

    @Override public boolean stillValid(Player player) { return parts.stillValid(player); }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), before = stack.copy();
        if (!(index < PLACES ? moveItemStackTo(stack, PLACES, slots.size(), true) : moveItemStackTo(stack, 0, PLACES, false))) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return before;
    }
}
