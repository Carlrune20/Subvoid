package subvoid.mod.client;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import subvoid.mod.Subvoid;
import subvoid.mod.content.DiskItem;

/** Magnetic disks are spelled with a k and optical discs with a c. The creative search finds them all either way. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class DiskSearch {
    private DiskSearch() {}

    /** The search reads tooltips without a player, so nobody sees this line. */
    @SubscribeEvent
    static void onTooltip(ItemTooltipEvent event) {
        if (event.getEntity() != null || !(event.getItemStack().getItem() instanceof DiskItem item)) return;
        String kind = item.kind.name().toLowerCase(Locale.ROOT);
        event.getToolTip().add(Component.literal(kind + " disk"));
        event.getToolTip().add(Component.literal(kind + " disc"));
    }
}
