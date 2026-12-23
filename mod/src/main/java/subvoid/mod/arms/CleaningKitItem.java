package subvoid.mod.arms;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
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

/** Cleans the dirtiest gun that someone carries. Good for a few guns. */
public final class CleaningKitItem extends Item {
    private static final int TICKS = 100, GUNS = 5, SOUND_EVERY = 20;

    public CleaningKitItem(Properties properties) { super(properties.durability(GUNS)); }

    private static Optional<ItemStack> dirtiest(Player player) {
        return Stream.concat(player.getInventory().items.stream(), player.getInventory().offhand.stream()).filter(stack -> Guns.gun(stack) != null && Guns.loaded(stack).dirt() > 0)
                .max(Comparator.comparingDouble(stack -> (double) Guns.loaded(stack).dirt() / Guns.gun(stack).cleanFor()));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (dirtiest(player).isEmpty()) return InteractionResultHolder.fail(stack);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int left) {
        if (left % SOUND_EVERY == 0) user.playSound(Guns.sound("gun.clean"));
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (!level.isClientSide && user instanceof Player player) dirtiest(player).ifPresent(gun -> {
            Guns.load(gun, Guns.loaded(gun).cleaned());
            stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(player.getUsedItemHand()));
        });
        return stack;
    }

    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return TICKS; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BRUSH; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) { lines.add(Component.translatable("subvoid.cleaning_kit").withStyle(ChatFormatting.GRAY)); }
}
