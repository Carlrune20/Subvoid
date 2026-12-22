package subvoid.mod.content;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import subvoid.sim.shell.Disk;

/** A disk that fits in terminals and microcontrollers. */
public final class DiskItem extends Item {
    public final Disk.Kind kind;

    public DiskItem(Properties properties, Disk.Kind kind) {
        super(properties.stacksTo(1));
        this.kind = kind;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        Integer id = stack.get(Content.DISK_ID);
        lines.add(id == null ? Component.translatable("subvoid.disk.blank") : Component.translatable("subvoid.disk.number", id));
    }
}
