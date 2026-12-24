package subvoid.mod.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.List;
import java.util.Set;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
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
import subvoid.mod.client.Tactical.Icon;
import subvoid.sim.body.Vitals;

/** What players notice of their own body: the display in the corner, faded colors, and hands that shake. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class BodyDisplay {
    private static final Set<ResourceLocation> REPLACED = Set.of(VanillaGuiLayers.PLAYER_HEALTH, VanillaGuiLayers.ARMOR_LEVEL, VanillaGuiLayers.FOOD_LEVEL);
    private static final ResourceLocation FADED = Subvoid.id("shaders/post/faded.json");

    private static final int WIDTH = 112, HEIGHT = Tactical.BIG, MARGIN = 5, BIG_STEP = 38, LINE = 11, ABOVE_HOTBAR = 26;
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
        boolean narrow = MARGIN + WIDTH > g.guiWidth() / 2 - Hotbar.reach(player, HumanoidArm.LEFT);
        int x = MARGIN, y = g.guiHeight() - MARGIN - HEIGHT - (narrow ? ABOVE_HOTBAR : 0);
        RenderSystem.enableBlend();
        big(g, Icon.HEALTH, player.getHealth(), x, y, player.getHealth() <= LOW_HEALTH);
        big(g, Icon.FOOD, vitals.hunger(), x + BIG_STEP, y, vitals.fatigue() == Vitals.Fatigue.HEAVY);
        List<ItemStack> armor = Protection.pieces(player);
        int column = x + 2 * BIG_STEP;
        small(g, Icon.BREATH, 100 * vitals.stamina() / Vitals.MAX, column, armor.isEmpty() ? y + 4 : y - 2, !vitals.canSprint() || vitals.stamina() < Vitals.MAX / 10);
        if (!armor.isEmpty()) small(g, Icon.SHIELD, 100 * Protection.overall(player).condition(), column, y + 8, armor.stream().anyMatch(piece -> 100 * Protection.condition(piece) <= WORN));
        int line = y - LINE - 2;
        if (vitals.painkillers() > 0) {
            int seconds = vitals.painkillers() / 20;
            line(g, Icon.PILL, Component.translatable("subvoid.body.painkillers", "%d:%02d".formatted(seconds / 60, seconds % 60)), x, line, Tactical.GREEN);
            line -= LINE;
        }
        // Blinks faster the worse it is.
        if (vitals.bleeding() > 0) line(g, Icon.BLOOD, Component.translatable("subvoid.body.bleeding"), x, line, player.tickCount * vitals.bleeding() / 10 % 2 == 0 ? Tactical.WARNING : Tactical.DIM);
    }

    private static void big(GuiGraphics g, Icon icon, double value, int x, int y, boolean warn) {
        int color = warn ? Tactical.WARNING : Tactical.GREEN;
        Tactical.icon(g, icon, x, y + 2, color);
        Tactical.write(g, Tactical.big(String.valueOf(Mth.ceil(value))), x + Tactical.ICON + 2, y, color, true);
    }

    private static void small(GuiGraphics g, Icon icon, double percent, int x, int y, boolean warn) { line(g, icon, Component.literal(Mth.ceil(percent) + "%"), x, y, warn ? Tactical.WARNING : Tactical.GREEN); }

    private static void line(GuiGraphics g, Icon icon, Component text, int x, int y, int color) {
        Tactical.icon(g, icon, x, y - 1, color);
        Tactical.write(g, Tactical.small(text.getString()), x + Tactical.ICON + 2, y, color, true);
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
