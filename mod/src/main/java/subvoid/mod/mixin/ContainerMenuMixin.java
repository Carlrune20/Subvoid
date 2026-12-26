package subvoid.mod.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.NonNullList;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import subvoid.mod.body.Backpacks;

/** What someone takes out of a container with shift goes in their backpack once the inventory is full. */
@Mixin(AbstractContainerMenu.class)
abstract class ContainerMenuMixin {
    @Shadow @Final public NonNullList<Slot> slots;

    @ModifyReturnValue(method = "moveItemStackTo", at = @At("RETURN"))
    private boolean subvoid$backpack(boolean moved, ItemStack stack, int from, int to, boolean backwards) {
        // In the inventory this would move things from the backpack to itself.
        return !((Object) this instanceof InventoryMenu) && Backpacks.overflow(slots.get(from), to - from, stack) || moved;
    }
}
