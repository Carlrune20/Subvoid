package subvoid.mod.content;

import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import subvoid.sim.shell.Disk;

/** Something that stores files for a computer. */
public final class DiskItem extends Item {
    public final Disk.Kind kind;

    public DiskItem(Properties properties, Disk.Kind kind) {
        super(properties.stacksTo(1));
        this.kind = kind;
    }

    /** With what is written on its label. */
    @Override
    public Component getName(ItemStack stack) {
        String label = stack.getOrDefault(Content.DISK_LABEL, "");
        return label.isEmpty() ? super.getName(stack) : Component.translatable("subvoid.disk.labeled", super.getName(stack), label);
    }

    /** Slides the tab of a floppy that protects it. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (kind != Disk.Kind.FLOPPY) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) {
            boolean locked = !stack.has(Content.DISK_LOCKED);
            if (locked) stack.set(Content.DISK_LOCKED, true);
            else stack.remove(Content.DISK_LOCKED);
            player.displayClientMessage(Component.translatable(locked ? "subvoid.disk.locked" : "subvoid.disk.unlocked"), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("subvoid.disk.size", String.format(Locale.ROOT, "%,d", kind.capacity)).withStyle(ChatFormatting.GRAY));
        lines.add((kind.drive() != null ? Component.translatable("subvoid.disk.needs", Content.part(kind.drive()).getHoverName())
                : Component.translatable("subvoid.disk.fits." + kind.socket.name().toLowerCase(Locale.ROOT))).withStyle(ChatFormatting.GRAY));
        if (stack.has(Content.DISK_LOCKED)) lines.add(Component.translatable("subvoid.disk.locked").withStyle(ChatFormatting.GRAY));
        Integer id = stack.get(Content.DISK_ID);
        if (id != null) lines.add(Component.translatable("subvoid.disk.number", id).withStyle(ChatFormatting.DARK_GRAY));
        else if (!stack.has(Content.INSTALL_DISK) && !stack.has(Content.SOFTWARE)) lines.add(Component.translatable("subvoid.disk.blank").withStyle(ChatFormatting.DARK_GRAY));
    }
}
