package subvoid.mod.mixin;

import net.minecraft.util.ExtraCodecs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import subvoid.mod.Stacks;

/** Larger stacks can be saved and loaded. The game checks a stack's size and its limit with a range from 1 to 99, and nothing else with that one. */
@Mixin(ExtraCodecs.class)
abstract class ExtraCodecsMixin {
    @ModifyVariable(method = "intRange", at = @At("HEAD"), ordinal = 1, argsOnly = true)
    private static int subvoid$stacks(int to, int from) { return from == 1 ? Stacks.raise(to) : to; }
}
