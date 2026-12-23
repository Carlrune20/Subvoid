package subvoid.mod.arms;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

/** Mends half of the most damaged piece of armor that someone wears. */
public final class RepairKitItem extends Item {
    private static final int TICKS = 120, USES = 4, SOUND_EVERY = 20;
    private static final double MENDS = 0.5;

    public RepairKitItem(Properties properties) { super(properties.durability(USES)); }

    private static Optional<ItemStack> worst(Player player) { return Protection.pieces(player).stream().filter(piece -> Protection.worn(piece) > 0).min(Comparator.comparingDouble(Protection::condition)); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (worst(player).isEmpty()) return InteractionResultHolder.fail(stack);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int left) {
        if (left % SOUND_EVERY == 0) user.playSound(Guns.sound("armor.repair"));
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (!level.isClientSide && user instanceof Player player) worst(player).ifPresent(piece -> {
            Protection.wear(piece, Protection.worn(piece) - MENDS * Protection.armor(piece).durability());
            stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(player.getUsedItemHand()));
        });
        return stack;
    }

    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return TICKS; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BRUSH; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) { lines.add(Component.translatable("subvoid.repair_kit").withStyle(ChatFormatting.GRAY)); }
}
