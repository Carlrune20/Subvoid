package subvoid.mod.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import subvoid.mod.Subvoid;
import subvoid.mod.content.MeterItem;
import subvoid.mod.content.MeterView;

/** Writes what the meter says next to the middle of the screen. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class MeterDisplay {
    private static final int BESIDE = 14, LINE = 10, EDGE = 3, BACK = 0xA0101418;

    private MeterDisplay() {}

    @SubscribeEvent
    static void onLayers(RegisterGuiLayersEvent event) { event.registerAbove(VanillaGuiLayers.CROSSHAIR, Subvoid.id("meter"), MeterDisplay::draw); }

    private static void draw(GuiGraphics g, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui || !MeterItem.tells(minecraft.player.getMainHandItem())) return;
        RenderSystem.enableBlend();
        int x = g.guiWidth() / 2 + BESIDE, y = g.guiHeight() / 2 + BESIDE / 2, height = LINE * MeterView.latest.size() - LINE + Lettering.NORMAL.height;
        int width = (int) Math.ceil(MeterView.latest.stream().mapToDouble(Lettering.NORMAL::width).max().orElse(0));
        if (width == 0) return;
        g.fill(x - EDGE, y - EDGE, x + width + EDGE, y + height + EDGE, BACK);
        for (String line : MeterView.latest) {
            Lettering.NORMAL.write(g, line, x, y, Tactical.GREEN, true);
            y += LINE;
        }
    }
}
