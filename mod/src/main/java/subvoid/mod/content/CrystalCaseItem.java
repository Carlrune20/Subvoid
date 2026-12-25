package subvoid.mod.content;

import java.util.Collections;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Holds four crystals of one kind. Its charge is that of the crystals in it. */
public final class CrystalCaseItem extends Item {
    static final int PLACES = 4;

    final Crystal kind;

    public CrystalCaseItem(Properties properties, Crystal kind) {
        super(properties.stacksTo(1));
        this.kind = kind;
    }

    /** What stands at each of its places. */
    public static NonNullList<ItemStack> crystals(ItemStack stack) {
        NonNullList<ItemStack> crystals = NonNullList.withSize(PLACES, ItemStack.EMPTY);
        stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(crystals);
        return crystals;
    }

    public static void crystals(ItemStack stack, List<ItemStack> crystals) {
        if (crystals.stream().allMatch(ItemStack::isEmpty)) stack.remove(DataComponents.CONTAINER);
        else stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(crystals));
    }

    /** One with four of these crystals. */
    static ItemStack filled(Item crystalCase, ItemStack crystal) {
        ItemStack stack = new ItemStack(crystalCase);
        crystals(stack, Collections.nCopies(PLACES, crystal));
        return stack;
    }

    public static Crystal.Shown shown(ItemStack stack) { return Crystal.shown(crystals(stack)); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) CrystalMenu.open(player, stack);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Someone who sneaks plugs it into a machine. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        return context.getPlayer() != null && context.getPlayer().isSecondaryUseActive() ? Plugged.use(stack, context) : InteractionResult.PASS;
    }

    @Override public boolean shouldCauseReequipAnimation(ItemStack before, ItemStack after, boolean slotChanged) { return slotChanged || !after.is(this); }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        List<ItemStack> crystals = crystals(stack);
        return Crystal.stored(crystals) > 0 && Crystal.stored(crystals) < Crystal.capacity(crystals);
    }

    @Override public int getBarWidth(ItemStack stack) { return CrystalItem.bar(Crystal.stored(crystals(stack)), Crystal.capacity(crystals(stack))); }
    @Override public int getBarColor(ItemStack stack) { return CrystalItem.color(Crystal.stored(crystals(stack)), Crystal.capacity(crystals(stack))); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        List<ItemStack> crystals = crystals(stack);
        lines.add(CrystalItem.charge(Crystal.stored(crystals), Crystal.capacity(crystals)).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.crystal.places", crystals.stream().filter(Crystal::is).count(), PLACES).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.crystal.plug_case").withStyle(ChatFormatting.DARK_GRAY));
    }
}
