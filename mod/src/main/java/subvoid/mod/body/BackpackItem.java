package subvoid.mod.body;

import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;

/** Worn on the back, in a slot of its own. */
public final class BackpackItem extends Item {
    /** What one full slot weighs. */
    private static final double LOAD = 0.25;

    private final int slots;
    private final double weight;

    /** @param weight of the empty backpack, on the same scale as armor */
    public BackpackItem(Properties properties, int slots, double weight) {
        super(properties.stacksTo(1));
        if (slots < 1 || slots > Pack.MOST) throw new IllegalArgumentException("Expected 1 to " + Pack.MOST + " slots, got " + slots);
        this.slots = slots;
        this.weight = weight;
    }

    static int slots(ItemStack stack) { return stack.getItem() instanceof BackpackItem pack ? pack.slots : 0; }

    /** What a backpack weighs with everything in it. Other items weigh nothing. */
    static double weight(ItemStack stack) { return stack.getItem() instanceof BackpackItem pack ? pack.weight + LOAD * used(stack) : 0; }

    private static ItemContainerContents contents(ItemStack stack) { return stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY); }

    private static long used(ItemStack stack) { return contents(stack).nonEmptyStream().count(); }

    /** Puts it on. Whoever wears one already gets that one in their hand. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        Pack pack = Backpacks.pack(player);
        ItemStack old = pack.removeItemNoUpdate(0);
        pack.setItem(0, player.getItemInHand(hand).copyAndClear());
        player.playSound(SoundEvents.ARMOR_EQUIP_LEATHER.value());
        return InteractionResultHolder.sidedSuccess(old, level.isClientSide);
    }

    /** One backpack does not go into another. */
    @Override public boolean canFitInsideContainerItems(ItemStack stack) { return false; }

    @Override public void onDestroyed(ItemEntity entity, DamageSource source) { ItemUtils.onContainerDestroyed(entity, contents(entity.getItem()).nonEmptyItemsCopy()); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("subvoid.backpack.slots", used(stack), slots).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.backpack.weight", String.format(Locale.ROOT, "%.1f", weight(stack))).withStyle(ChatFormatting.GRAY));
    }
}
