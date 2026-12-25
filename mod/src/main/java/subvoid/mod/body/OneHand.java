package subvoid.mod.body;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingSwapItemsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Players have no off hand. Its slot is gone from every screen, and whatever still gets into it moves to the inventory. */
public final class OneHand {
    private OneHand() {}

    /** The menu keeps as many slots as the game expects, but this one can neither be seen nor used. */
    private static final class NoSlot extends Slot {
        private NoSlot(Slot old) {
            super(old.container, old.getContainerSlot(), old.x, old.y);
            index = old.index;
        }

        @Override public boolean isActive() { return false; }
        @Override public boolean mayPlace(ItemStack stack) { return false; }
    }

    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof Player player) player.inventoryMenu.slots.set(InventoryMenu.SHIELD_SLOT, new NoSlot(player.inventoryMenu.getSlot(InventoryMenu.SHIELD_SLOT)));
    }

    @SubscribeEvent
    static void onSwap(LivingSwapItemsEvent.Hands event) { if (event.getEntity() instanceof Player) event.setCanceled(true); }

    /** Commands, other mods and worlds from before can still put something there. */
    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        ItemStack stack = player.getInventory().getItem(Inventory.SLOT_OFFHAND);
        if (player.level().isClientSide || stack.isEmpty() || !player.isAlive()) return;
        player.getInventory().setItem(Inventory.SLOT_OFFHAND, ItemStack.EMPTY);
        player.getInventory().placeItemBackInInventory(stack);
    }
}
