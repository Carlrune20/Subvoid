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

/** Holds four cells of one kind. Its charge is that of the cells in it. */
public final class CellCaseItem extends Item {
    static final int PLACES = 4;

    final PowerCell kind;

    public CellCaseItem(Properties properties, PowerCell kind) {
        super(properties.stacksTo(1));
        this.kind = kind;
    }

    /** What stands at each of its places. */
    public static NonNullList<ItemStack> cells(ItemStack stack) {
        NonNullList<ItemStack> cells = NonNullList.withSize(PLACES, ItemStack.EMPTY);
        stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(cells);
        return cells;
    }

    public static void cells(ItemStack stack, List<ItemStack> cells) {
        if (cells.stream().allMatch(ItemStack::isEmpty)) stack.remove(DataComponents.CONTAINER);
        else stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(cells));
    }

    /** One with four of these cells. */
    static ItemStack filled(Item cellCase, ItemStack cell) {
        ItemStack stack = new ItemStack(cellCase);
        cells(stack, Collections.nCopies(PLACES, cell));
        return stack;
    }

    public static PowerCell.Shown shown(ItemStack stack) { return PowerCell.shown(cells(stack)); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) CellMenu.open(player, stack);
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
        List<ItemStack> cells = cells(stack);
        return PowerCell.stored(cells) > 0 && PowerCell.stored(cells) < PowerCell.capacity(cells);
    }

    @Override public int getBarWidth(ItemStack stack) { return PowerCellItem.bar(PowerCell.stored(cells(stack)), PowerCell.capacity(cells(stack))); }
    @Override public int getBarColor(ItemStack stack) { return PowerCellItem.color(PowerCell.stored(cells(stack)), PowerCell.capacity(cells(stack))); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        List<ItemStack> cells = cells(stack);
        lines.add(PowerCellItem.charge(PowerCell.stored(cells), PowerCell.capacity(cells)).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.cell.places", cells.stream().filter(PowerCell::is).count(), PLACES).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.cell.plug_case").withStyle(ChatFormatting.DARK_GRAY));
    }
}
