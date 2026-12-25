package subvoid.mod.body;

import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import subvoid.sim.body.Vitals;

/** Medicine, food and water. Each takes some time to use up. */
public final class SupplyItem extends Item {
    private static final int MEDKIT_HEALING = 50;

    public enum Supply {
        BANDAGE(true, 60, 0, UseAnim.BRUSH, SoundEvents.WOOL_PLACE), MEDKIT(true, 100, 0, UseAnim.BRUSH, SoundEvents.WOOL_PLACE), PAINKILLERS(true, 40, 0, UseAnim.EAT, SoundEvents.GENERIC_EAT),
        CANNED_FOOD(false, 50, 40, UseAnim.EAT, SoundEvents.GENERIC_EAT), RATION(false, 60, 60, UseAnim.EAT, SoundEvents.GENERIC_EAT), WATER(false, 32, 10, UseAnim.DRINK, SoundEvents.GENERIC_DRINK);

        /** Whether a hit interrupts it. */
        final boolean medicine;
        private final int ticks, food;
        private final UseAnim look;
        private final SoundEvent sound;

        Supply(boolean medicine, int ticks, int food, UseAnim look, SoundEvent sound) {
            this.medicine = medicine;
            this.ticks = ticks;
            this.food = food;
            this.look = look;
            this.sound = sound;
        }

        public String id() { return name().toLowerCase(Locale.ROOT); }

        private boolean helps(Player player) {
            Vitals vitals = Body.vitals(player);
            return switch (this) {
                case BANDAGE -> vitals.bleeding() > 0;
                case MEDKIT -> player.getHealth() < player.getMaxHealth();
                case PAINKILLERS -> vitals.painkillers() < Vitals.PAINKILLER_TICKS / 2;
                case CANNED_FOOD, RATION -> !Body.full(player);
                case WATER -> !Body.full(player) || vitals.stamina() < vitals.staminaLimit();
            };
        }

        private void work(ServerPlayer player) {
            Vitals vitals = Body.vitals(player);
            switch (this) {
                case BANDAGE -> vitals.bandage();
                case MEDKIT -> player.setHealth(player.getHealth() + MEDKIT_HEALING);
                case PAINKILLERS -> vitals.takePainkillers();
                case CANNED_FOOD, RATION -> vitals.eat(food);
                case WATER -> {
                    vitals.eat(food);
                    vitals.rest();
                }
            }
        }
    }

    public final Supply supply;

    public SupplyItem(Properties properties, Supply supply) {
        super(properties.stacksTo(supply.medicine ? 4 : 8));
        this.supply = supply;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!supply.helps(player)) return InteractionResultHolder.fail(stack);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (user instanceof ServerPlayer player) supply.work(player);
        stack.consume(1, user);
        return stack;
    }

    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return supply.ticks; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return supply.look; }
    @Override public SoundEvent getEatingSound() { return supply.sound; }
    @Override public SoundEvent getDrinkingSound() { return supply.sound; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("subvoid.supply." + supply.id()).withStyle(ChatFormatting.GRAY));
    }
}
