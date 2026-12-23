package subvoid.mod.client;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Fighting;
import subvoid.mod.arms.GunInput;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.MeleeItem;
import subvoid.mod.arms.Shooting;
import subvoid.sim.arms.Melee;

/** Swinging pipes and knives. Holding the button goes on swinging. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class MeleeControls {
    /** A click this long before the next blow is ready still counts, in milliseconds. */
    private static final double EARLY = 200, LONG_AGO = -1000;

    private static double next, clicked = LONG_AGO;
    private static boolean down;
    private static Item held = Items.AIR;

    private MeleeControls() {}

    @SubscribeEvent
    static void onFrame(RenderFrameEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.isPaused()) return;
        Melee melee = MeleeItem.melee(player.getMainHandItem());
        double now = Util.getNanos() / 1e6;
        if (held != player.getMainHandItem().getItem()) {
            held = player.getMainHandItem().getItem();
            // A button that was down before does not count for the new weapon.
            down = true;
            clicked = LONG_AGO;
        }
        boolean pressed = melee != null && minecraft.screen == null && Shooting.free(player) && minecraft.options.keyAttack.isDown();
        if (pressed && !down) clicked = now;
        if (melee != null && Shooting.free(player) && now >= next && (pressed && clicked >= 0 || now - clicked <= EARLY)) {
            next = now + melee.millisBetweenBlows(Fighting.winded(player));
            swing(player, melee, event.getPartialTick().getGameTimeDeltaPartialTick(true));
            if (!pressed) clicked = LONG_AGO;
        }
        down = pressed;
    }

    private static void swing(LocalPlayer player, Melee melee, float partialTick) {
        GunInput.Aimed aimed = new GunInput.Aimed(player.getEyePosition(partialTick), player.getViewYRot(1), player.getViewXRot(1), 0);
        PacketDistributor.sendToServer(new GunInput.Swing(aimed, player.level().getGameTime() + partialTick - GunControls.BEHIND));
        player.swing(InteractionHand.MAIN_HAND);
        player.playNotifySound(Guns.sound("melee.swing"), SoundSource.PLAYERS, (float) melee.loudness(), 1);
    }

    /** The game itself must not hit or dig with these. */
    @SubscribeEvent
    static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !event.isAttack() || MeleeItem.melee(player.getMainHandItem()) == null) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }
}
