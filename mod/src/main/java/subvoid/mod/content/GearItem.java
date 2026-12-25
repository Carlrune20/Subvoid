package subvoid.mod.content;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import subvoid.api.Gear;

/** A small gear, for a shaft inside a gearbox. */
public final class GearItem extends Item implements Toothed {
    private final Gear gear;

    GearItem(Properties properties, Gear gear) {
        super(properties.durability(LooseGear.STRIPPED));
        this.gear = gear;
    }

    @Override public Gear gear() { return gear; }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() != null && context.getLevel().isClientSide) context.getPlayer().displayClientMessage(Component.translatable("subvoid.gear.where"), true);
        return InteractionResult.PASS;
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) { describe(stack, lines); }
}
