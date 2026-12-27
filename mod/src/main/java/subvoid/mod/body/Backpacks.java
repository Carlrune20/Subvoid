package subvoid.mod.body;

import java.util.function.Supplier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import subvoid.mod.Subvoid;

/** Backpacks that players wear. Their slots come after those of the game in the menu of the inventory, which also tells the client what is in them. */
public final class Backpacks {
    /** The slot for the backpack itself in the menu of the inventory. Those for its contents follow. */
    public static final int SLOT = InventoryMenu.SHIELD_SLOT + 1;
    /** Where slots are that nobody sees. */
    public static final int AWAY = -10_000;

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Subvoid.ID);
    /** Those who keep their inventory when they die keep this too. {@link LootBag} takes it from the others first. */
    private static final Supplier<AttachmentType<Pack>> PACK = ATTACHMENTS.register("backpack", () -> AttachmentType.builder(Pack::new).serialize(Pack.SERIALIZER).copyOnDeath().build());
    /** What everyone around can see: the backpack without its contents. */
    private static final Supplier<AttachmentType<ItemStack>> SEEN = ATTACHMENTS.register("backpack_seen", () -> AttachmentType.builder(() -> ItemStack.EMPTY).sync(ItemStack.OPTIONAL_STREAM_CODEC).build());

    private Backpacks() {}

    static void register(IEventBus bus) { ATTACHMENTS.register(bus); }

    /** A slot of the backpack. Screens that do not know about it neither show it nor let anyone click on it. */
    private static final class PackSlot extends Slot {
        private final Pack pack;

        private PackSlot(Pack pack, int slot) {
            super(pack, slot, AWAY, 0);
            this.pack = pack;
        }

        @Override public boolean isActive() { return x != AWAY; }
        @Override public boolean mayPlace(ItemStack stack) { return getContainerSlot() == 0 ? stack.getItem() instanceof BackpackItem : getContainerSlot() <= pack.slots() && stack.canFitInsideContainerItems(); }
        @Override public int getMaxStackSize() { return getContainerSlot() == 0 ? 1 : super.getMaxStackSize(); }
    }

    /** Only the server and the player's own client know this. */
    public static Pack pack(Player player) { return player.getData(PACK); }

    /** The backpack that a player can be seen with. */
    public static ItemStack seen(Player player) { return player.getExistingData(SEEN).orElse(ItemStack.EMPTY); }

    /** Changes only what a player looks like. */
    public static void show(Player player, Item pack) { player.setData(SEEN, new ItemStack(pack)); }

    /** What all backpacks weigh that someone wears or carries, with everything in them. */
    public static double weight(Player player) { return BackpackItem.weight(pack(player).worn()) + player.getInventory().items.stream().mapToDouble(BackpackItem::weight).sum(); }

    /** Puts a backpack on someone who has none. */
    static boolean wear(Player player, ItemStack stack) {
        if (!(stack.getItem() instanceof BackpackItem) || !pack(player).isEmpty()) return false;
        pack(player).setItem(0, stack.split(1));
        return true;
    }

    /** What does not fit in the inventory goes in the backpack. Takes that much from the stack, and tells whether it was any. */
    public static boolean store(Player player, ItemStack stack) { return pack(player).store(stack); }

    /** Shift and click in the inventory: puts a backpack on, or an item in it. Tells whether anything moved. */
    public static boolean quickMove(Player player, InventoryMenu menu, int index) {
        if (index < InventoryMenu.INV_SLOT_START || index >= InventoryMenu.USE_ROW_SLOT_END) return false;
        Slot slot = menu.getSlot(index);
        ItemStack stack = slot.getItem();
        EquipmentSlot worn = player.getEquipmentSlotForItem(stack);
        boolean armor = worn.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && player.getItemBySlot(worn).isEmpty();
        // From the hotbar things go to the other slots, as ever.
        if (!wear(player, stack) && (armor || index >= InventoryMenu.INV_SLOT_END || !store(player, stack))) return false;
        slot.setByPlayer(stack.isEmpty() ? ItemStack.EMPTY : stack);
        return true;
    }

    /** Shift and click in a container whose items go to all of the inventory. */
    public static boolean overflow(Slot first, int slots, ItemStack stack) { return slots >= Inventory.INVENTORY_SIZE && first.container instanceof Inventory inventory && store(inventory.player, stack); }

    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        // Players join again when they go to another world.
        if (!(event.getEntity() instanceof Player player) || player.inventoryMenu.slots.size() > SLOT) return;
        for (int i = 0; i <= Pack.MOST; i++) player.inventoryMenu.addSlot(new PackSlot(pack(player), i));
    }

    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || pack(player).worn().is(seen(player).getItem())) return;
        show(player, pack(player).worn().getItem());
        player.syncData(SEEN);
    }
}
