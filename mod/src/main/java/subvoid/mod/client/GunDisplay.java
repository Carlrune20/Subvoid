package subvoid.mod.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.GunInput;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Loaded;
import subvoid.sim.arms.Ammo;
import subvoid.sim.arms.Gun;

/** The ammo in the lower right corner, the marks around the middle of the screen, and scopes. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class GunDisplay {
    private static final int WIDTH = 84, HEIGHT = 36, MARGIN = 4, HOTBAR = 91 + 29, ABOVE_HOTBAR = 42, MARK = 4;
    private static final int PANEL = 0xA0101418, EDGE = 0xFFE0A84A, TEXT = 0xFFC8D0D4, DIM = 0xFF7C868C, WARNING = 0xFFE0705A, MARKS = 0xC0E8ECEE, BLACK = 0xFF000000, CROSS = 0xE0101010;
    private static final float BIG = 2;

    private GunDisplay() {}

    @SubscribeEvent
    static void onSetup(FMLClientSetupEvent event) { GunInput.listener = Shots::show; }

    @SubscribeEvent
    static void onLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, Subvoid.id("aim"), GunDisplay::drawAim);
        event.registerAbove(VanillaGuiLayers.HOTBAR, Subvoid.id("ammo"), GunDisplay::drawAmmo);
    }

    @SubscribeEvent
    static void onLayer(RenderGuiLayerEvent.Pre event) { if (event.getName().equals(VanillaGuiLayers.CROSSHAIR) && GunControls.gun() != null) event.setCanceled(true); }

    /** The gun would be in front of the scope. */
    @SubscribeEvent
    static void onHand(RenderHandEvent event) { if (GunControls.scoped()) event.setCanceled(true); }

    private static void drawAim(GuiGraphics g, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || GunControls.gun() == null || !minecraft.options.getCameraType().isFirstPerson()) return;
        int x = g.guiWidth() / 2, y = g.guiHeight() / 2;
        if (GunControls.scoped()) {
            int size = Math.min(g.guiWidth(), g.guiHeight()), left = x - size / 2, top = y - size / 2;
            g.fill(left, y, left + size, y + 1, CROSS);
            g.fill(x, top, x + 1, top + size, CROSS);
            // Bullets drop, and these help to aim higher.
            for (int i = 1; i <= 4; i++) g.fill(x - 2, y + i * size / 28, x + 3, y + i * size / 28 + 1, CROSS);
            // Everything outside of the lens is black, row by row.
            g.fill(0, 0, left, g.guiHeight(), BLACK);
            g.fill(left + size, 0, g.guiWidth(), g.guiHeight(), BLACK);
            for (int row = 0; row < size; row++) {
                double up = row + 0.5 - size / 2.0;
                int edge = (int) Math.round(size / 2.0 - Math.sqrt(size * size / 4.0 - up * up));
                g.fill(left, top + row, left + edge, top + row + 1, BLACK);
                g.fill(left + size - edge, top + row, left + size, top + row + 1, BLACK);
            }
            return;
        }
        if (GunControls.aim() > 0.5 || GunControls.busy(player)) return;
        int gap = 2 + (int) Math.round(Math.tan(Math.toRadians(GunControls.spread(player))) / Math.tan(Math.toRadians(minecraft.options.fov().get()) / 2) * g.guiHeight() / 2);
        g.fill(x - gap - MARK, y, x - gap, y + 1, MARKS);
        g.fill(x + gap + 1, y, x + gap + 1 + MARK, y + 1, MARKS);
        g.fill(x, y + gap + 1, x + 1, y + gap + 1 + MARK, MARKS);
        g.fill(x, y, x + 1, y + 1, MARKS);
    }

    private static void drawAmmo(GuiGraphics g, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        Gun gun = GunControls.gun();
        if (player == null || gun == null || player.isSpectator()) return;
        ItemStack held = player.getMainHandItem();
        Loaded loaded = Guns.loaded(held);
        Font font = minecraft.font;
        boolean narrow = MARGIN + WIDTH > g.guiWidth() / 2 - HOTBAR;
        int x = g.guiWidth() - MARGIN - WIDTH, y = g.guiHeight() - MARGIN - HEIGHT - (narrow ? ABOVE_HOTBAR : 0), rounds = GunControls.rounds();
        var supply = Guns.supply(player, gun);
        Item ammo = supply.containsKey(loaded.ammo()) || rounds > 0 || supply.isEmpty() ? loaded.ammo() : supply.keySet().iterator().next();
        int spare = supply.getOrDefault(ammo, 0);
        boolean low = rounds * 4 <= gun.magazine();
        g.fill(x, y, x + WIDTH, y + HEIGHT, PANEL);
        g.fill(x + WIDTH - 1, y, x + WIDTH, y + HEIGHT, low ? WARNING : EDGE);
        String number = String.valueOf(rounds), rest = "/ " + (player.hasInfiniteMaterials() ? "\u221E" : String.valueOf(spare));
        g.pose().pushPose();
        g.pose().translate(x + 6, y + 4, 0);
        g.pose().scale(BIG, BIG, 1);
        g.drawString(font, number, 0, 0, low ? WARNING : TEXT, false);
        g.pose().popPose();
        g.drawString(font, rest, x + 10 + (int) (font.width(number) * BIG), y + 11, DIM, false);
        g.drawString(font, kind(gun, ammo), x + 6, y + HEIGHT - font.lineHeight - 2, DIM, false);
        Component warning = warning(player, gun, loaded, rounds, supply.isEmpty());
        if (warning != null) g.drawString(font, warning, x + WIDTH - 2 - font.width(warning), y - font.lineHeight - 2, WARNING);
    }

    private static Component kind(Gun gun, Item item) {
        Component caliber = Component.translatable("subvoid.caliber." + gun.caliber());
        Ammo ammo = Guns.ammo(item);
        String kind = "subvoid.ammo.short." + BuiltInRegistries.ITEM.getKey(item).getPath();
        return ammo == null || !I18n.exists(kind) ? caliber : Component.translatable(kind);
    }

    private static Component warning(LocalPlayer player, Gun gun, Loaded loaded, int rounds, boolean none) {
        if (GunControls.busy(player)) return null;
        if (GunControls.jammed()) return Component.translatable("subvoid.gun.clear", GunControls.RELOAD.getTranslatedKeyMessage());
        if (rounds == 0) return none ? Component.translatable("subvoid.gun.no_ammo") : Component.translatable("subvoid.gun.reload", GunControls.RELOAD.getTranslatedKeyMessage());
        return gun.condition(loaded.dirt()) < 0.5 ? Component.translatable("subvoid.gun.dirty") : null;
    }
}
