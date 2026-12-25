package subvoid.mod.content;

import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import subvoid.sim.hardware.Build;
import subvoid.sim.hardware.Fitted;
import subvoid.sim.hardware.Part;

/** A computer part. Two worn ones of the same kind make a better one, the way Minecraft repairs tools. */
public final class PartItem extends Item {
    public final Part part;

    public PartItem(Properties properties, Part part) {
        super(properties.durability(Fitted.BROKEN));
        this.part = part;
    }

    /** The part in this stack, or null if it is something else. */
    static Fitted fitted(ItemStack stack) { return stack.getItem() instanceof PartItem item ? new Fitted(item.part, stack.getDamageValue()) : null; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        Object[] numbers = switch (part.role) {
            case BOARD -> new Object[] {part.number(0), part.number(1), part.number(2), part.number(3), part.number(4)};
            case GRAPHICS -> new Object[] {part.number(1), part.number(2), Build.CARD_TTYS};
            case SUPPLY -> new Object[] {part.number(0), part.number(1) / 20f};
            case NETWORK, DRIVE -> new Object[0];
            case CONTROL -> new Object[] {part.number(0) / 20f};
            default -> new Object[] {part.number(0)};
        };
        lines.add(Component.translatable("subvoid.part." + (part.role == Part.Role.DRIVE ? part : part.role).name().toLowerCase(Locale.ROOT), numbers).withStyle(ChatFormatting.GRAY));
        if (part.role != Part.Role.DRIVE) lines.add(Component.translatable("subvoid.part.tier", part.tier.number()).withStyle(ChatFormatting.GRAY));
        if (part.watts > 0) lines.add(Component.translatable("subvoid.part.watts", part.watts).withStyle(ChatFormatting.DARK_GRAY));
        int damage = stack.getDamageValue();
        if (damage >= Fitted.WORN) lines.add(Component.translatable(damage >= Fitted.BROKEN ? "subvoid.part.broken" : "subvoid.part.worn").withStyle(ChatFormatting.RED));
    }
}
