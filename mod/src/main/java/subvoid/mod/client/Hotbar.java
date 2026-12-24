package subvoid.mod.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import subvoid.mod.Subvoid;

/** The nine slots at the bottom of the screen, in the look of the inventory. They are where the game has them. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class Hotbar {
    static final int HALF = 91;
    /** The room that the slot of the other hand takes next to them. */
    static final int OTHER_HAND = 27;
    private static final int STEP = 20, HEIGHT = 22, LIGHTS = 2, SLOTS = 9, V = 142, SINGLE = 184, CHOSEN = 210;

    private Hotbar() {}

    @SubscribeEvent
    static void onLayers(RegisterGuiLayersEvent event) { event.registerBelow(VanillaGuiLayers.HOTBAR, Subvoid.id("hotbar"), Hotbar::draw); }

    @SubscribeEvent
    static void onLayer(RenderGuiLayerEvent.Pre event) { if (event.getName().equals(VanillaGuiLayers.HOTBAR) && player() != null) event.setCanceled(true); }

    /** Whose slots to show. Spectators have a menu of their own there. */
    private static Player player() { return Minecraft.getInstance().getCameraEntity() instanceof Player player && !Minecraft.getInstance().player.isSpectator() ? player : null; }

    /** How far the slots reach to one side of the middle. */
    static int reach(Player player, HumanoidArm side) { return HALF + (!player.getOffhandItem().isEmpty() && player.getMainArm() != side ? OTHER_HAND : 0); }

    private static void draw(GuiGraphics g, DeltaTracker delta) {
        Player player = player();
        if (player == null) return;
        int left = g.guiWidth() / 2 - HALF, top = g.guiHeight() - HEIGHT;
        boolean otherLeft = player.getMainArm() == HumanoidArm.RIGHT;
        int other = otherLeft ? left - OTHER_HAND + 1 : left + 2 * HALF + OTHER_HAND - HEIGHT - 1;
        ItemStack offhand = player.getOffhandItem();
        RenderSystem.enableBlend();
        Tactical.sheet(g, left, top - LIGHTS, 0, V, 2 * HALF, HEIGHT + LIGHTS);
        if (!offhand.isEmpty()) Tactical.sheet(g, other, top - LIGHTS, SINGLE, V, HEIGHT, HEIGHT + LIGHTS);
        for (int i = 0; i < SLOTS; i++) item(g, delta, player, player.getInventory().items.get(i), left + 3 + STEP * i, top + 3, i + 1);
        if (!offhand.isEmpty()) item(g, delta, player, offhand, other + 3, top + 3, SLOTS + 1);
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        RenderSystem.enableBlend();
        Tactical.sheet(g, left + STEP * player.getInventory().selected, top - LIGHTS, CHOSEN, V, HEIGHT, HEIGHT + LIGHTS);
        g.pose().popPose();
        float ready = player.getAttackStrengthScale(0);
        if (Minecraft.getInstance().options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR && ready < 1) g.fill(left, top - LIGHTS - 2, left + (int) (2 * HALF * ready), top - LIGHTS - 1, Tactical.GREEN);
    }

    /** New items jump a little, as the game does it. */
    private static void item(GuiGraphics g, DeltaTracker delta, Player player, ItemStack stack, int x, int y, int seed) {
        if (stack.isEmpty()) return;
        float jump = stack.getPopTime() - delta.getGameTimeDeltaPartialTick(false);
        g.pose().pushPose();
        if (jump > 0) {
            float size = 1 + jump / 5;
            g.pose().translate(x + 8, y + 12, 0);
            g.pose().scale(1 / size, Mth.lerp(0.5f, 1, size), 1);
            g.pose().translate(-x - 8, -y - 12, 0);
        }
        g.renderItem(player, stack, x, y, seed);
        g.pose().popPose();
        Tactical.decorate(g, stack, x, y, null);
    }
}
