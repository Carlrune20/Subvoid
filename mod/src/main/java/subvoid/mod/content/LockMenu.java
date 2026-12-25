package subvoid.mod.content;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import subvoid.sim.KeyLock;

/** The keys of a lock. Someone who opens it with them goes straight on to what is inside. */
public final class LockMenu extends AbstractContainerMenu {
    /** The numbers are their own buttons. */
    public static final int CLEAR = 10, ENTER = 11, LOCK = 12;
    /** What clients hear: how many numbers were entered, the first four and the rest of them, and how the lock is doing. */
    private static final int COUNT = 0, HEAD = 1, TAIL = 2, STATUS = 3, SIZE = 4;
    private static final int SHUT = 1, HAS_CODE = 2, BUSY = 4, WRONG = 8, SAVED = 16;
    private static final int HALF = 10_000;

    private final @Nullable Locker locker;
    private final ContainerData data;
    private String entered = "";
    private boolean wrong, saved;

    static void open(Player player, Locker locker) { player.openMenu(new SimpleMenuProvider((id, inventory, someone) -> new LockMenu(id, locker), locker.getBlockState().getBlock().getName())); }

    /** On a client. */
    LockMenu(int id, Inventory inventory, @Nullable RegistryFriendlyByteBuf buffer) { this(id, null); }

    @SuppressWarnings("this-escape")
    private LockMenu(int id, @Nullable Locker locker) {
        super(Content.LOCK_MENU.get(), id);
        this.locker = locker;
        data = locker == null ? new SimpleContainerData(SIZE) : new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case COUNT -> entered.length();
                    case HEAD -> number() / HALF;
                    case TAIL -> number() % HALF;
                    default -> (locker.shut() ? SHUT : 0) | (locker.code().isEmpty() ? 0 : HAS_CODE) | (locker.busy() ? BUSY : 0) | (wrong && locker.busy() ? WRONG : 0) | (saved ? SAVED : 0);
                };
            }

            @Override public void set(int index, int value) {}
            @Override public int getCount() { return SIZE; }
        };
        addDataSlots(data);
    }

    private int number() { return entered.isEmpty() ? 0 : Integer.parseInt(entered); }

    /** What someone has entered so far. */
    public String entered() { return data.get(COUNT) == 0 ? "" : ("%0" + data.get(COUNT) + "d").formatted(data.get(HEAD) * HALF + data.get(TAIL)); }

    private boolean is(int flag) { return (data.get(STATUS) & flag) != 0; }

    public boolean shut() { return is(SHUT); }
    public boolean hasCode() { return is(HAS_CODE); }
    public boolean busy() { return is(BUSY); }
    /** Whether the last code was wrong. */
    public boolean wrong() { return is(WRONG); }
    /** Whether it just took a new code. */
    public boolean saved() { return is(SAVED); }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (locker == null || button < 0 || button > LOCK || locker.busy()) return false;
        wrong = false;
        if (button < CLEAR) {
            if (entered.length() < KeyLock.LONGEST) entered += button;
            saved = false;
        } else if (button == CLEAR) entered = "";
        else if (button == LOCK) {
            locker.lock();
            if (locker.shut()) player.closeContainer();
        } else {
            enter(player);
            entered = "";
        }
        return true;
    }

    private void enter(Player player) {
        if (!locker.shut()) saved = locker.code(entered);
        else if (KeyLock.valid(entered)) switch (locker.enter(entered)) {
            case RIGHT -> {
                player.closeContainer();
                locker.open(player);
            }
            case WRONG -> wrong = true;
            case BUSY -> {}
        }
    }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

    /** It closes when the lock loses its power, or someone takes it off. */
    @Override public boolean stillValid(Player player) { return locker == null || !locker.isRemoved() && locker.powered() && locker.fitted() && player.canInteractWithBlock(locker.getBlockPos(), 4); }
}
