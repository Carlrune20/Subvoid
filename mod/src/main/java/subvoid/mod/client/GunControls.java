package subvoid.mod.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.GunInput;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Loaded;
import subvoid.mod.arms.Shooting;
import subvoid.mod.body.Movement;
import subvoid.sim.arms.Gun;
import subvoid.sim.arms.Mod;

/** Aiming, shooting and loading with mouse and keyboard. Shots happen here at once, and the server checks them. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class GunControls {
    static final KeyMapping RELOAD = new KeyMapping("key.subvoid.reload", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.subvoid");
    static final KeyMapping OTHER = new KeyMapping("key.subvoid.next_ammo", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.subvoid");

    static final KeyMapping PARTS = new KeyMapping("key.subvoid.parts", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, "key.categories.subvoid");
    /** Minecraft uses this one for the off hand, which the mod does not have. */
    static final KeyMapping FLASHLIGHT = new KeyMapping("key.subvoid.flashlight", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F, "key.categories.subvoid");
    static final KeyMapping LASER = new KeyMapping("key.subvoid.laser", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "key.categories.subvoid");

    /** How far behind the server others are shown, in ticks: the game moves them smoothly from one place it hears of to the next. */
    static final double BEHIND = 4;
    /** A click this long before the gun is ready still counts, in milliseconds. */
    private static final double EARLY = 150;
    /** If the server has not heard of a shot after this long, it never will. */
    private static final double FORGET = 1500;
    private static final double MOUSE = 1 / 0.15, TICK = 50, KICK_SPEED = 35, SETTLE = 7, SETTLED = 0.6;
    private static final double WALKING = 1.5, CROUCHING = 0.7, LYING = 0.4, CROUCHING_KICK = 0.8, LYING_KICK = 0.5, STILL = 0.003;
    private static final float SLOW = 0.55f;

    private static @Nullable Gun gun;
    private static ItemStack held = ItemStack.EMPTY;
    private static int slot;
    /** What was in the gun a tick ago. */
    private static Loaded known = Loaded.NEW;
    /** Shots so far, with those that the server does not know yet. */
    private static int shots;
    private static boolean pulled, toldAim, usedBefore;
    private static double lastFrame, next, clicked = -EARLY, lastShot;
    /** How far the sights are up, from 0 to 1, now and in the tick before. */
    private static double aim;
    /** Ticks until the gun is loaded, by the clock of this side. */
    private static int loading;
    private static double kickUp, kickSide, settleUp;

    private GunControls() {}

    @SubscribeEvent
    static void onKeys(RegisterKeyMappingsEvent event) {
        event.register(RELOAD);
        event.register(OTHER);
        event.register(PARTS);
        event.register(FLASHLIGHT);
        event.register(LASER);
    }

    // What others need to know

    static @Nullable Gun gun() { return gun; }

    static double aim() { return aim * aim * (3 - 2 * aim); }

    static boolean scoped() { return gun != null && gun.aim().zoom() >= GunView.SCOPE && aim > 0.85; }

    static boolean busy(LocalPlayer player) { return loading > 0 || Shooting.stance(player).reloading(); }

    static double sinceShot() { return Util.getNanos() / 1e6 - lastShot; }

    private static int unknown() { return Math.max(0, shots - Guns.loaded(held).shots()); }

    static int rounds() { return Math.max(0, Guns.loaded(held).rounds() - unknown()); }

    /** How far bullets stray now. */
    static double spread(LocalPlayer player) {
        if (gun == null) return 0;
        double moved = Math.hypot(player.getX() - player.xo, player.getZ() - player.zo);
        double steady = Movement.flat(player) ? LYING : player.isCrouching() ? CROUCHING : 1;
        return Mth.lerp(aim(), gun.aim().spread() * steady, gun.aim().aimedSpread()) * (moved > STILL || !player.onGround() ? WALKING : 1);
    }

    // Each frame

    @SubscribeEvent
    static void onFrame(RenderFrameEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        double now = Util.getNanos() / 1e6, passed = Math.min(now - lastFrame, 100);
        lastFrame = now;
        if (player == null || minecraft.isPaused()) {
            gun = null;
            return;
        }
        hold(player);
        boolean ready = gun != null && minecraft.screen == null && Shooting.free(player);
        aim(minecraft, player, ready, passed);
        settle(player, passed);
        boolean down = ready && minecraft.options.keyAttack.isDown();
        if (down && !pulled) clicked = now;
        if (down && (gun.automatic() || now - clicked <= EARLY)) {
            boolean first = !pulled;
            if (now >= next && (!busy(player) || gun.oneByOne() && rounds() > 0)) {
                if (rounds() == 0) {
                    if (first || clicked > 0 && now - clicked <= EARLY) empty(player);
                } else shoot(player, now, event.getPartialTick().getGameTimeDeltaPartialTick(true));
                clicked = -EARLY;
            }
        }
        pulled = down;
    }

    /** Notices when the player takes another gun. */
    private static void hold(LocalPlayer player) {
        ItemStack stack = player.getMainHandItem();
        if (player.getInventory().selected != slot || !ItemStack.isSameItem(stack, held)) {
            shots = Guns.loaded(stack).shots();
            aim = 0;
            loading = 0;
            pulled = true;
            known = Guns.loaded(stack);
        }
        slot = player.getInventory().selected;
        held = stack;
        gun = Guns.gun(stack);
        if (sinceShot() > FORGET) shots = Guns.loaded(stack).shots();
    }

    private static void aim(Minecraft minecraft, LocalPlayer player, boolean ready, double passed) {
        boolean up = ready && minecraft.options.keyUse.isDown() && !busy(player);
        if (up) player.setSprinting(false);
        double step = gun == null ? 1 : passed / TICK / gun.aim().ticks();
        aim = Math.clamp(aim + (up ? step : -step), 0, 1);
        if (up == toldAim) return;
        toldAim = up;
        PacketDistributor.sendToServer(new GunInput.Aim(up));
    }

    private static void shoot(LocalPlayer player, double now, float partialTick) {
        Loaded loaded = Guns.loaded(held);
        int number = shots;
        GunInput.Aimed aimed = new GunInput.Aimed(player.getEyePosition(partialTick), player.getViewYRot(1), player.getViewXRot(1), (float) spread(player));
        PacketDistributor.sendToServer(new GunInput.Shoot(aimed, player.level().getGameTime() + partialTick - BEHIND));
        player.setSprinting(false);
        loading = 0;
        next = now - next < gun.millisBetweenShots() ? next + gun.millisBetweenShots() : now + gun.millisBetweenShots();
        lastShot = now;
        shots++;
        double steady = Movement.flat(player) ? LYING_KICK : player.isCrouching() ? CROUCHING_KICK : 1;
        kickUp += gun.aim().kick() * steady;
        kickSide += gun.aim().sway() * steady * (2 * player.getRandom().nextDouble() - 1);
        GunView.kick();
        Shots.show(new GunInput.Shot(player.getId(), aimed, number, held.getItem(), loaded.ammo(), Guns.mods(held).has(Mod.SUPPRESSOR)));
    }

    private static void empty(LocalPlayer player) {
        player.playNotifySound(Guns.sound("gun.empty"), SoundSource.PLAYERS, 1, 1);
        load(player, false);
    }

    /** Throws the aim up after a shot, and lets most of that sink back. */
    private static void settle(LocalPlayer player, double passed) {
        double part = 1 - Math.exp(-passed / 1000 * KICK_SPEED), up = kickUp * part, side = kickSide * part;
        kickUp -= up;
        kickSide -= side;
        settleUp += up * SETTLED;
        if (gun == null || sinceShot() > gun.millisBetweenShots() + TICK) {
            double down = settleUp * (1 - Math.exp(-passed / 1000 * SETTLE));
            settleUp -= down;
            up -= down;
        }
        if (Math.abs(up) + Math.abs(side) > 1e-5) player.turn(side * MOUSE, -up * MOUSE);
    }

    // Each tick

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        usedBefore = minecraft.options.keyUse.isDown();
        if (player == null) return;
        Loaded loaded = Guns.loaded(held);
        if (gun != null && loaded.shots() == known.shots() && loaded.rounds() > known.rounds()) player.playNotifySound(Guns.sound(gun.oneByOne() ? "gun.shell" : "gun.reload_end"), SoundSource.PLAYERS, 1, 1);
        known = loaded;
        if (loading > 0 && (--loading == 0 || !Shooting.free(player))) loading = 0;
        while (RELOAD.consumeClick()) load(player, false);
        while (OTHER.consumeClick()) load(player, true);
        while (FLASHLIGHT.consumeClick()) light(player, Mod.FLASHLIGHT);
        while (LASER.consumeClick()) light(player, Mod.LASER);
        while (PARTS.consumeClick()) if (gun != null && minecraft.screen == null && !busy(player)) minecraft.setScreen(new GunScreen());
    }

    private static void light(LocalPlayer player, Mod mod) {
        if (!Guns.mods(held).has(mod)) return;
        boolean on = !Guns.lit(held, mod);
        // At once, and the server will say the same
        Guns.light(held, mod, on);
        PacketDistributor.sendToServer(new GunInput.Light(mod, on));
        player.playNotifySound(SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.3f, on ? 1.9f : 1.7f);
    }

    private static void load(LocalPlayer player, boolean other) {
        if (gun == null || busy(player) || !Shooting.free(player)) return;
        Loaded loaded = Guns.loaded(held);
        if (Guns.next(player, gun, new Loaded(rounds(), loaded.ammo(), 0), other) == null) return;
        loading = gun.reloadTicks();
        PacketDistributor.sendToServer(new GunInput.Reload(other));
        player.playNotifySound(Guns.sound("gun.reload_start"), SoundSource.PLAYERS, 1, 1);
    }

    @SubscribeEvent
    static void onMove(MovementInputUpdateEvent event) {
        if (aim == 0 || gun == null) return;
        event.getInput().forwardImpulse *= SLOW;
        event.getInput().leftImpulse *= SLOW;
    }

    /** With a gun in hand, the attack button only shoots. The use button still works doors and buttons, once for each click. */
    @SubscribeEvent
    static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || Guns.gun(player.getMainHandItem()) == null || event.isPickBlock()) return;
        if (event.isUseItem() && event.getHand() == InteractionHand.MAIN_HAND && !usedBefore) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    // Looking through the sights

    @SubscribeEvent
    static void onFov(ViewportEvent.ComputeFov event) { if (gun != null && event.usedConfiguredFov()) event.setFOV(event.getFOV() / zoom()); }

    private static double zoom() { return gun == null ? 1 : 1 + (gun.aim().zoom() - 1) * aim(); }

    /** Slows the mouse as much as things look closer. The game takes the third power of this setting. */
    @SubscribeEvent
    static void onTurn(CalculatePlayerTurnEvent event) { if (aim > 0) event.setMouseSensitivity(((event.getMouseSensitivity() * 0.6 + 0.2) / Math.cbrt(zoom()) - 0.2) / 0.6); }
}
