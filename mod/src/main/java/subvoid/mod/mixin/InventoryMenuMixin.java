package subvoid.mod.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import subvoid.mod.body.Backpacks;

/** Shift and click puts things in the backpack that someone wears. */
@Mixin(InventoryMenu.class)
abstract class InventoryMenuMixin {
    @Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
    private void subvoid$backpack(Player player, int index, CallbackInfoReturnable<ItemStack> result) { if (Backpacks.quickMove(player, (InventoryMenu) (Object) this, index)) result.setReturnValue(ItemStack.EMPTY); }
}
