package subvoid.mod.mixin;

import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import subvoid.mod.Stacks;

/** Things on the ground join into larger stacks. */
@Mixin(ItemEntity.class)
abstract class ItemEntityMixin {
    @ModifyConstant(method = "merge(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)V", constant = @Constant(intValue = 64))
    private static int subvoid$stacks(int limit) { return Stacks.MOST; }
}
