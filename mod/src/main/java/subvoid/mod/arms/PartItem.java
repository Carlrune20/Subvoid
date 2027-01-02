package subvoid.mod.arms;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import subvoid.sim.arms.Mod;

/** Something that can be fitted to a gun. Lasers keep their color when they are taken off. */
public final class PartItem extends Item {
    public final Mod mod;

    public PartItem(Properties properties, Mod mod) {
        super(properties.stacksTo(16));
        this.mod = mod;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("subvoid.gun.mod." + Mods.name(mod) + ".about").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.gun.part", Component.keybind("key.subvoid.parts")).withStyle(ChatFormatting.DARK_GRAY));
    }
}
