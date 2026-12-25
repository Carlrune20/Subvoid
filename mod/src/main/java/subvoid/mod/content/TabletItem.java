package subvoid.mod.content;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import subvoid.sim.hardware.Part;
import subvoid.sim.shell.Disk;

/** A computer to carry around. It has places for a radio card and a flash drive, and works in the inventory of whoever carries it. */
public final class TabletItem extends Item {
    /** The disk that is built into it. */
    static final Disk.Kind DRIVE = Disk.Kind.SSD;
    static final int CARD = 0, USB = 1;
    private static final int PLACES = 2, BAR = 13, BAR_COLOR = 0x6FCF7C, LOW_COLOR = 0xE0705A;

    /** Opens the screen of the tablet that a player holds. Set by client code only. */
    public static Runnable OPENER = () -> {};

    public TabletItem(Properties properties) { super(properties.stacksTo(1)); }

    /** What stands at each of its places. */
    static NonNullList<ItemStack> parts(ItemStack tablet) {
        NonNullList<ItemStack> parts = NonNullList.withSize(PLACES, ItemStack.EMPTY);
        tablet.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(parts);
        return parts;
    }

    static void parts(ItemStack tablet, List<ItemStack> parts) {
        if (parts.stream().allMatch(ItemStack::isEmpty)) tablet.remove(DataComponents.CONTAINER);
        else tablet.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(parts));
    }

    /** The place that something goes in, or -1. */
    private static int place(ItemStack stack) {
        if (stack.getItem() instanceof PartItem item && item.part.role == Part.Role.RADIO) return CARD;
        return stack.getItem() instanceof DiskItem item && item.kind == Disk.Kind.FLASH ? USB : -1;
    }

    static int charge(ItemStack stack) { return stack.getOrDefault(Content.CHARGE, Tablet.FULL); }

    /** Such as "80 of 120 mAh". */
    static String shown(int charge) { return PowerCell.mah(charge / Machines.TICKS, Tablet.FULL / Machines.TICKS); }

    // In someone's hand

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            if (!player.isSecondaryUseActive()) OPENER.run();
        } else if (player instanceof ServerPlayer someone) {
            Tablet tablet = Tablet.of(someone, stack);
            if (player.isSecondaryUseActive()) tablet.toggle();
            else tablet.open();
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Plugs it into a machine. Runs before the block reacts, so that this does not work the machine. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || player.isSecondaryUseActive() || !(context.getLevel().getBlockEntity(context.getClickedPos()) instanceof MachineBlockEntity machine) || !Tablet.plugs(machine)) return InteractionResult.PASS;
        if (context.getLevel().isClientSide) OPENER.run();
        else if (player instanceof ServerPlayer someone) {
            Tablet tablet = Tablet.of(someone, stack);
            tablet.plug(machine);
            tablet.open();
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (entity instanceof ServerPlayer player && stack.has(Content.DISK_ID)) Tablet.carried(player, stack);
    }

    @Override public boolean shouldCauseReequipAnimation(ItemStack before, ItemStack after, boolean slotChanged) { return slotChanged || !after.is(this); }

    // In the inventory

    /** A right click with a card or a flash drive puts it in, and one with nothing takes the last one out. */
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess held) {
        if (action != ClickAction.SECONDARY || !slot.allowModification(player)) return false;
        NonNullList<ItemStack> parts = parts(stack);
        int place = !other.isEmpty() ? place(other) : !parts.get(USB).isEmpty() ? USB : !parts.get(CARD).isEmpty() ? CARD : -1;
        if (place < 0) return false;
        ItemStack out = parts.set(place, other.copy());
        held.set(out);
        parts(stack, parts);
        return true;
    }

    @Override public boolean isBarVisible(ItemStack stack) { return charge(stack) < Tablet.FULL; }
    @Override public int getBarWidth(ItemStack stack) { return Math.round((float) BAR * charge(stack) / Tablet.FULL); }
    @Override public int getBarColor(ItemStack stack) { return charge(stack) > Tablet.FULL / 5 ? BAR_COLOR : LOW_COLOR; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("subvoid.tablet.battery", shown(charge(stack))).withStyle(ChatFormatting.GRAY));
        NonNullList<ItemStack> parts = parts(stack);
        for (ItemStack part : parts) if (!part.isEmpty()) lines.add(part.getHoverName().copy().withStyle(ChatFormatting.GRAY));
        if (parts.stream().anyMatch(ItemStack::isEmpty)) lines.add(Component.translatable("subvoid.tablet.places").withStyle(ChatFormatting.DARK_GRAY));
    }
}
