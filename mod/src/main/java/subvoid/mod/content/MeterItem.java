package subvoid.mod.content;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;

/** Shows what a machine is doing. */
public final class MeterItem extends Item {
    public MeterItem(Properties properties) { super(properties); }

    /** Runs before the block reacts, so measuring a switch does not flip it. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (!(context.getLevel().getBlockEntity(context.getClickedPos()) instanceof MachineBlockEntity machine)) return InteractionResult.PASS;
        if (!context.getLevel().isClientSide && context.getPlayer() != null)
            context.getPlayer().displayClientMessage(Component.literal(machine.reading()), true);
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
}
