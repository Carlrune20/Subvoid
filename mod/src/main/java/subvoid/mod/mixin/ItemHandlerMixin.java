package subvoid.mod.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.neoforged.neoforge.items.ComponentItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.EntityEquipmentInvWrapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import subvoid.mod.Stacks;

/** The containers of NeoForge hold larger stacks too. */
@Mixin({ItemStackHandler.class, ComponentItemHandler.class, EntityEquipmentInvWrapper.class})
abstract class ItemHandlerMixin {
    @ModifyReturnValue(method = "getSlotLimit", at = @At("RETURN"))
    private int subvoid$stacks(int limit) { return Stacks.raise(limit); }
}
