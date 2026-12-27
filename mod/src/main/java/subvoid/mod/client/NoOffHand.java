package subvoid.mod.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import subvoid.mod.Subvoid;

/** Takes the off hand out of Minecraft's own screens and keys. {@link subvoid.mod.body.OneHand} does the rest. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class NoOffHand {
    private static final int SLOT = 18, PANEL = 0xFFC6C6C6;

    private NoOffHand() {}

    @SubscribeEvent
    static void onTick(ClientTickEvent.Pre event) {
        var key = Minecraft.getInstance().options.keySwapOffhand;
        while (key.consumeClick()) { }
    }

    @SubscribeEvent
    static void onKey(ScreenEvent.KeyPressed.Pre event) {
        if (event.getScreen() instanceof AbstractContainerScreen<?> && Minecraft.getInstance().options.keySwapOffhand.isActiveAndMatches(InputConstants.getKey(event.getKeyCode(), event.getScanCode()))) event.setCanceled(true);
    }

    /** The slot is part of the pictures behind Minecraft's screens. */
    @SubscribeEvent
    static void onBackground(ContainerScreenEvent.Render.Background event) {
        var screen = event.getContainerScreen();
        int x = screen.getGuiLeft(), y = screen.getGuiTop();
        if (screen instanceof InventoryScreen) event.getGuiGraphics().fill(x + 76, y + 61, x + 76 + SLOT, y + 61 + SLOT, PANEL);
        else if (screen instanceof CreativeModeInventoryScreen creative && !(screen instanceof CreativeScreen) && creative.isInventoryOpen()) event.getGuiGraphics().fill(x + 34, y + 19, x + 34 + SLOT, y + 19 + SLOT, PANEL);
    }
}
