package subvoid.mod.content;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;

/** A cell that holds charge. */
public final class PowerCellItem extends Item {
    private static final int BAR = 13, BAR_COLOR = 0x6FCF7C, LOW_COLOR = 0xE0705A;

    final PowerCell kind;

    public PowerCellItem(Properties properties, PowerCell kind) {
        super(properties.stacksTo(1));
        this.kind = kind;
    }

    /** One that is full. */
    public static ItemStack full(Item cell) {
        ItemStack stack = new ItemStack(cell);
        PowerCell.store(stack, ((PowerCellItem) cell).kind.capacity);
        return stack;
    }

    public static boolean charged(ItemStack stack) { return PowerCell.stored(stack) > 0; }

    /** A machine that holds cells takes it. It plugs into any other, and into those too for someone who sneaks. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        boolean sneaks = context.getPlayer() != null && context.getPlayer().isSecondaryUseActive();
        return !sneaks && context.getLevel().getBlockEntity(context.getClickedPos()) instanceof CellBank ? InteractionResult.PASS : Plugged.use(stack, context);
    }

    @Override public boolean shouldCauseReequipAnimation(ItemStack before, ItemStack after, boolean slotChanged) { return slotChanged || !after.is(this); }

    @Override public boolean isBarVisible(ItemStack stack) { return charged(stack) && PowerCell.stored(stack) < kind.capacity; }
    @Override public int getBarWidth(ItemStack stack) { return bar(PowerCell.stored(stack), kind.capacity); }
    @Override public int getBarColor(ItemStack stack) { return color(PowerCell.stored(stack), kind.capacity); }

    static int bar(long stored, long capacity) { return capacity == 0 ? 0 : (int) Math.ceil((double) BAR * stored / capacity); }

    static int color(long stored, long capacity) { return stored * 5 > capacity ? BAR_COLOR : LOW_COLOR; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(charge(PowerCell.stored(stack), kind.capacity).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.cell.plug").withStyle(ChatFormatting.DARK_GRAY));
    }

    static MutableComponent charge(long stored, long capacity) { return Component.translatable("subvoid.cell.charge", PowerCell.mah(stored), PowerCell.mah(capacity)); }
}
