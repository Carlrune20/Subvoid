package subvoid.mod.content;

import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import subvoid.api.Gear;

/** An item with teeth: a gear for gearboxes or a cogwheel for shafts. */
public interface Toothed {
    Gear gear();

    /** What people read about it. */
    default void describe(ItemStack stack, List<Component> lines) {
        lines.add(Component.translatable("subvoid.gear.teeth", gear().size().teeth).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.gear.strength", String.format(Locale.ROOT, "%.0f", 1 / gear().strain(1))).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.part.tier", gear().grade().ordinal() + 1).withStyle(ChatFormatting.GRAY));
        if (stack.getDamageValue() >= LooseGear.STRIPPED) lines.add(Component.translatable("subvoid.gear.stripped").withStyle(ChatFormatting.RED));
    }

    /** Whether this is a cogwheel. */
    static boolean cogwheel(ItemStack stack) { return stack.getItem() instanceof Toothed item && item.gear().size().cogwheel; }

    /** Whether this is a gear for a gearbox. */
    static boolean small(ItemStack stack) { return stack.getItem() instanceof Toothed item && !item.gear().size().cogwheel; }
}
