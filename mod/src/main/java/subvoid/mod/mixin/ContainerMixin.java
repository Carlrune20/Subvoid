package subvoid.mod.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.Container;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import subvoid.mod.Stacks;

/** Containers hold larger stacks. */
@Mixin(Container.class)
interface ContainerMixin {
    @ModifyReturnValue(method = "getMaxStackSize()I", at = @At("RETURN"))
    private int subvoid$stacks(int limit) { return Stacks.raise(limit); }
}
