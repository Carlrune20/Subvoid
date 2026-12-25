package subvoid.mod.arms;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import subvoid.sim.arms.Ammo;

/** Loose rounds. */
public final class AmmoItem extends Item {
    public AmmoItem(Properties properties) { super(properties); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        Ammo ammo = Guns.ammo(this);
        if (ammo == null) return;
        lines.add(Component.translatable("subvoid.ammo.fits", GunItem.caliber(ammo.caliber())).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.ammo.damage", Math.round(100 * ammo.damage()), "%+d".formatted(ammo.power())).withStyle(ChatFormatting.GRAY));
        if (ammo.pellets() > 1) lines.add(Component.translatable("subvoid.ammo.pellets", ammo.pellets()).withStyle(ChatFormatting.GRAY));
    }
}
