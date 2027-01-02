package subvoid.mod.mixin;

import net.minecraft.world.item.BundleItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import subvoid.mod.Stacks;

/** A bundle holds one stack, so it says how many of 128 are in it. */
@Mixin(BundleItem.class)
abstract class BundleItemMixin {
    @ModifyConstant(method = "appendHoverText", constant = @Constant(intValue = 64))
    private int subvoid$stacks(int limit) { return Stacks.MOST; }
}
