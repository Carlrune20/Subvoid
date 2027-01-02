package subvoid.mod.mixin;

import net.minecraft.server.commands.ItemCommands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import subvoid.mod.Stacks;

/** The command /item makes larger stacks. */
@Mixin(ItemCommands.class)
abstract class ItemCommandsMixin {
    @ModifyConstant(method = "register", constant = @Constant(intValue = 99))
    private static int subvoid$stacks(int limit) { return Stacks.raise(limit); }
}
