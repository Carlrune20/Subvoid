package subvoid.mod.content;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** A piece of paper that someone wrote on. A click shows all of it. */
public final class NoteItem extends Item {
    /** Shows a text to whoever holds it. Set by client code only. */
    public static Consumer<String> OPENER = text -> {};
    private static final int PREVIEW = 32;

    public NoteItem(Properties properties) { super(properties); }

    public static ItemStack of(String text) {
        ItemStack note = Content.NOTE.toStack();
        note.set(Content.WRITTEN, text.strip());
        return note;
    }

    public static String text(ItemStack stack) { return stack.getOrDefault(Content.WRITTEN, ""); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (text(stack).isEmpty()) return InteractionResultHolder.pass(stack);
        if (level.isClientSide) OPENER.accept(text(stack));
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        String first = text(stack).lines().findFirst().orElse("");
        lines.add(first.isEmpty() ? Component.translatable("subvoid.note.empty").withStyle(ChatFormatting.DARK_GRAY)
                : Component.literal(first.length() > PREVIEW ? first.substring(0, PREVIEW).strip() + "..." : first).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }
}
