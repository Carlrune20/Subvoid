package subvoid.mod.client;

import java.util.List;
import java.util.Set;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Protection;
import subvoid.mod.body.Body;
import subvoid.mod.body.Movement;
import subvoid.sim.body.Vitals;

/** What players notice of their own body: the display in the corner, faded colors, and hands that shake. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class BodyDisplay {
    private static final Set<ResourceLocation> REPLACED = Set.of(VanillaGuiLayers.PLAYER_HEALTH, VanillaGuiLayers.ARMOR_LEVEL, VanillaGuiLayers.FOOD_LEVEL);
    private static final ResourceLocation FADED = Subvoid.id("shaders/post/faded.json");

    private static final int WIDTH = 84, HEIGHT = 36, MARGIN = 4, ROW = 15, HOTBAR = 91 + 29, ABOVE_HOTBAR = 42;
    private static final int PANEL = 0xA0101418, EDGE = 0xFF6FCF7C, TEXT = 0xFFC8D0D4, DIM = 0xFF7C868C, GROOVE = 0xFF2A3036, HUNGER = 0xFFE0A84A, BREATH = 0xFF6FB6E0, WARNING = 0xFFE0705A, STEEL = 0xFF9AA7B4;
    private static final int LOW_HEALTH = 25, WORN = 25;

    /** The most that hands shake, in degrees, how much of that is left when lying down, and how much the mouse moves for one degree. */
    private static final double SHAKE = 0.45, LYING = 0.35, MOUSE = 1 / 0.15;

    private static double shakenX, shakenY;

    private BodyDisplay() {}

    @SubscribeEvent
    static void onLayers(RegisterGuiLayersEvent event) { event.registerAbove(VanillaGuiLayers.HOTBAR, Subvoid.id("body"), BodyDisplay::draw); }

    @SubscribeEvent
    static void onLayer(RenderGuiLayerEvent.Pre event) { if (REPLACED.contains(event.getName())) event.setCanceled(true); }

    private static void draw(GuiGraphics g, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.gameMode == null || !minecraft.gameMode.canHurtPlayer() || minecraft.getCameraEntity() != player) return;
        Vitals vitals = Body.vitals(player);
        Font font = minecraft.font;
        List<ItemStack> armor = Protection.pieces(player);
        int height = HEIGHT + (armor.isEmpty() ? 0 : ROW);
        boolean narrow = MARGIN + WIDTH > g.guiWidth() / 2 - HOTBAR;
        int x = MARGIN, y = g.guiHeight() - MARGIN - height - (narrow ? ABOVE_HOTBAR : 0);
        boolean low = player.getHealth() <= LOW_HEALTH;
        g.fill(x, y, x + WIDTH, y + height, PANEL);
        g.fill(x, y, x + 1, y + height, low ? WARNING : EDGE);
        row(g, font, "subvoid.body.health", player.getHealth(), player.getMaxHealth(), x + 5, y + 3, low ? WARNING : EDGE, low);
        boolean hungry = vitals.fatigue() == Vitals.Fatigue.HEAVY;
        row(g, font, "subvoid.body.hunger", vitals.hunger(), Vitals.MAX, x + 5, y + 3 + ROW, hungry ? WARNING : HUNGER, hungry);
        if (!armor.isEmpty()) {
            double whole = 100 * armor.stream().mapToDouble(Protection::condition).average().orElse(0);
            boolean worn = armor.stream().anyMatch(piece -> 100 * Protection.condition(piece) <= WORN);
            row(g, font, "subvoid.body.armor", whole, 100, x + 5, y + 3 + 2 * ROW, worn ? WARNING : STEEL, worn);
        }
        bar(g, x + 5, y + height - 3, vitals.stamina() / Vitals.MAX, vitals.stamina() < Vitals.MAX / 10 ? WARNING : BREATH);
        int line = y - font.lineHeight - 2;
        if (vitals.painkillers() > 0) {
            int seconds = vitals.painkillers() / 20;
            g.drawString(font, Component.translatable("subvoid.body.painkillers", "%d:%02d".formatted(seconds / 60, seconds % 60)), x + 5, line, TEXT);
            line -= font.lineHeight + 1;
        }
        // Blinks faster the worse it is.
        if (vitals.bleeding() > 0) g.drawString(font, Component.translatable("subvoid.body.bleeding"), x + 5, line, player.tickCount * vitals.bleeding() / 10 % 2 == 0 ? WARNING : DIM);
    }

    private static void row(GuiGraphics g, Font font, String name, double value, double max, int x, int y, int color, boolean warn) {
        String number = String.valueOf(Mth.ceil(value));
        g.drawString(font, Component.translatable(name), x, y, DIM, false);
        g.drawString(font, number, x + WIDTH - 10 - font.width(number), y, warn ? WARNING : TEXT, false);
        bar(g, x, y + font.lineHeight, value / max, color);
    }

    private static void bar(GuiGraphics g, int x, int y, double part, int color) {
        int width = WIDTH - 10;
        g.fill(x, y, x + width, y + 2, GROOVE);
        g.fill(x, y, x + Mth.ceil(width * Math.clamp(part, 0, 1)), y + 2, color);
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        boolean faded = player != null && Body.mortal(player) && Body.vitals(player).fatigue() == Vitals.Fatigue.HEAVY;
        PostChain effect = minecraft.gameRenderer.currentEffect();
        boolean ours = effect != null && effect.getName().equals(FADED.toString());
        if (faded && effect == null) minecraft.gameRenderer.loadEffect(FADED);
        else if (!faded && ours) minecraft.gameRenderer.shutdownEffect();
    }

    /** Moves the aim in slow curves around where the player points it. */
    @SubscribeEvent
    static void onFrame(RenderFrameEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.isPaused()) return;
        double x = 0, y = 0;
        if (shaking(player)) {
            double seconds = (player.tickCount + event.getPartialTick().getGameTimeDeltaPartialTick(true)) / 20;
            x = SHAKE * (Math.sin(seconds * 1.7) + 0.4 * Math.sin(seconds * 4.1));
            y = SHAKE * (Math.sin(seconds * 2.3 + 1) + 0.4 * Math.sin(seconds * 5.3));
        }
        if (Movement.flat(player)) {
            x *= LYING;
            y *= LYING;
        }
        // Eases in and out, so that nothing jumps.
        double stepX = Math.clamp(x - shakenX, -0.1, 0.1), stepY = Math.clamp(y - shakenY, -0.1, 0.1);
        if (stepX == 0 && stepY == 0) return;
        shakenX += stepX;
        shakenY += stepY;
        player.turn(stepX * MOUSE, stepY * MOUSE);
    }

    private static boolean shaking(LocalPlayer player) {
        Vitals vitals = Body.vitals(player);
        return Body.mortal(player) && vitals.painkillers() == 0 && (vitals.fatigue() == Vitals.Fatigue.HEAVY || player.getHealth() <= LOW_HEALTH);
    }
}
