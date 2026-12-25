package subvoid.mod.content;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import subvoid.sim.hardware.Build;
import subvoid.sim.hardware.Housing;
import subvoid.sim.hardware.Rig;
import subvoid.sim.hardware.Socket;

/** The inside of a computer, where players change its parts. */
public final class PartsMenu extends AbstractContainerMenu {
    public static final int WIDTH = 264, INVENTORY_X = 52, INVENTORY_Y = 152, ROW = 19;
    /** Sockets in the left and right column, from the top. */
    public static final List<Socket> LEFT = List.of(Socket.BOARD, Socket.PROCESSOR, Socket.MEMORY, Socket.CARD, Socket.COOLER),
            RIGHT = List.of(Socket.SUPPLY, Socket.SATA, Socket.M2, Socket.BAY, Socket.USB);
    public static final int LEFT_X = 66, RIGHT_X = 184, TOP = 20;
    /** The button that switches it on and off. */
    public static final int POWER_BUTTON = 0;

    record Opener(ComputerMachine machine) implements MenuProvider {
        @Override public Component getDisplayName() { return machine.getBlockState().getBlock().getName(); }

        @Override
        public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
            return new PartsMenu(id, inventory, machine.housing, machine.parts(), machine, new ContainerData() {
                @Override
                public int get(int index) {
                    Rig rig = machine.rig();
                    return switch (index) {
                        case 0 -> rig.state().ordinal();
                        case 1 -> (int) Math.round(rig.temperature());
                        case 2 -> (int) (rig.draw() / 1000);
                        default -> rig.switchedOn ? 1 : 0;
                    };
                }

                @Override public void set(int index, int value) {}
                @Override public int getCount() { return 4; }
            });
        }
    }

    public final Housing housing;
    private final Container parts;
    private final ComputerMachine machine;
    private final ContainerData data;

    /** On a client. */
    PartsMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) { this(id, inventory, buffer.readEnum(Housing.class)); }

    private PartsMenu(int id, Inventory inventory, Housing housing) { this(id, inventory, housing, new SimpleContainer(housing.places.size()), null, new SimpleContainerData(4)); }

    @SuppressWarnings("this-escape")
    private PartsMenu(int id, Inventory inventory, Housing housing, Container parts, ComputerMachine machine, ContainerData data) {
        super(Content.PARTS_MENU.get(), id);
        this.housing = housing;
        this.parts = parts;
        this.machine = machine;
        this.data = data;
        for (int i = 0; i < housing.places.size(); i++) addSlot(new Place(i));
        for (int row = 0; row < 3; row++) for (int x = 0; x < 9; x++) addSlot(new Slot(inventory, 9 + row * 9 + x, INVENTORY_X + x * 18, INVENTORY_Y + row * 18));
        for (int x = 0; x < 9; x++) addSlot(new Slot(inventory, x, INVENTORY_X + x * 18, INVENTORY_Y + 58));
        addDataSlots(data);
    }

    /** A place for one part. It is out of use while the mainboard has no socket for it, but what is in it can be taken out. */
    private final class Place extends Slot {
        private final int place;

        Place(int place) {
            super(parts, place, x(place), y(place));
            this.place = place;
        }

        @Override public boolean mayPlace(ItemStack stack) { return ComputerMachine.fits(parts, housing, place, stack) && connected(place); }
        @Override public int getMaxStackSize() { return 1; }
    }

    private int x(int place) {
        Socket socket = housing.places.get(place);
        int number = place - housing.places.indexOf(socket);
        // Each bay has the disk in its drive next to it.
        return switch (socket) {
            case BAY -> RIGHT_X + number * 36;
            case MEDIA -> RIGHT_X + number * 36 + 18;
            default -> (LEFT.contains(socket) ? LEFT_X : RIGHT_X) + number * 18;
        };
    }

    private int y(int place) {
        Socket socket = housing.places.get(place) == Socket.MEDIA ? Socket.BAY : housing.places.get(place);
        return TOP + Math.max(LEFT.indexOf(socket), RIGHT.indexOf(socket)) * ROW;
    }

    public boolean connected(int place) { return ComputerMachine.connected(parts, housing, place); }

    public Build build() { return ComputerMachine.build(parts, housing); }

    public Rig.State state() { return Rig.State.values()[data.get(0)]; }

    public int temperature() { return data.get(1); }

    public int watts() { return data.get(2); }

    public boolean switchedOn() { return data.get(3) == 1; }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (button != POWER_BUTTON || machine == null) return false;
        machine.toggle();
        return true;
    }

    @Override public boolean stillValid(Player player) { return parts.stillValid(player); }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), before = stack.copy();
        int own = housing.places.size();
        if (!(index < own ? moveItemStackTo(stack, own, slots.size(), true) : moveItemStackTo(stack, 0, own, false))) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return before;
    }
}
