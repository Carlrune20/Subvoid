package subvoid.mod.content;

import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import subvoid.api.Gear;

/** A loose gear, for a bare shaft or a pin in a gear case. */
public final class GearItem extends Item {
    public final Gear gear;

    public GearItem(Properties properties, Gear gear) {
        super(properties.durability(LooseGear.STRIPPED));
        this.gear = gear;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() != null && context.getLevel().isClientSide) context.getPlayer().displayClientMessage(Component.translatable("subvoid.gear.where"), true);
        return InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("subvoid.gear.teeth", gear.size().teeth).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.gear.strength", String.format(Locale.ROOT, "%.0f", 1 / gear.strain(1))).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.part.tier", gear.grade().ordinal() + 1).withStyle(ChatFormatting.GRAY));
        if (stack.getDamageValue() >= LooseGear.STRIPPED) lines.add(Component.translatable("subvoid.gear.stripped").withStyle(ChatFormatting.RED));
    }
}
