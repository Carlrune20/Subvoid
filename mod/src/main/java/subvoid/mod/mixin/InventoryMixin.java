package subvoid.mod.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import subvoid.mod.body.Backpacks;

/** What someone picks up with a full inventory goes in their backpack. The event for picking things up comes before the game looks for room. */
@Mixin(Inventory.class)
abstract class InventoryMixin {
    @Shadow @Final public Player player;

    @ModifyReturnValue(method = "add(ILnet/minecraft/world/item/ItemStack;)Z", at = @At("RETURN"))
    private boolean subvoid$backpack(boolean added, int slot, ItemStack stack) { return slot == -1 && Backpacks.store(player, stack) || added; }
}
