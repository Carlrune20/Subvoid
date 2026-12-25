package subvoid.mod.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import subvoid.mod.Subvoid;
import subvoid.mod.body.Movement;
import subvoid.mod.body.MovementInput;

/** Lying down and climbing with the keyboard. The player moves here at once, and the server checks it. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class MovementControls {
    static final KeyMapping PRONE = new KeyMapping("key.subvoid.prone", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, KeyMapping.CATEGORY_MOVEMENT);
    /** If something else moves the player this far, the climb is over. */
    private static final double PULLED_AWAY = 0.6;
    /** Ledges up to this high are left to an ordinary jump. */
    private static final double JUMP = 1.25;

    private static Climb climb;
    /** The height where the player last stood. */
    private static double ground;
    private static boolean jumped;

    private static final class Climb {
        private final Vec3 from;
        private final Movement.Ledge ledge;
        private final int ticks;
        private int tick;

        Climb(Vec3 from, Movement.Ledge ledge, int ticks) {
            this.from = from;
            this.ledge = ledge;
            this.ticks = ticks;
        }

        Vec3 at(int tick) { return Movement.along(from, ledge, tick, ticks); }
    }

    private MovementControls() {}

    @SubscribeEvent
    static void onKeys(RegisterKeyMappingsEvent event) { event.register(PRONE); }

    private static void lie(LocalPlayer player, boolean down) {
        if (Movement.lie(player, down) == down) PacketDistributor.sendToServer(new MovementInput.Lie(down));
    }

    @SubscribeEvent
    static void onInput(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer player)) return;
        var input = event.getInput();
        while (PRONE.consumeClick()) if (climb == null) lie(player, !Movement.prone(player));
        boolean jumping = input.jumping;
        if (climb != null) {
            input.leftImpulse = input.forwardImpulse = 0;
            input.jumping = false;
        } else if (Movement.prone(player)) {
            // The jump key gets people up. They have to press it again to jump.
            input.jumping = false;
            if (jumping && !jumped) lie(player, false);
        }
        jumped = jumping;
    }

    /** Runs after the game moved the player, and before it tells the server where they are. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof LocalPlayer player)) return;
        if (player.onGround()) ground = player.getY();
        if (climb == null) {
            if (player.input.jumping && player.input.forwardImpulse > 0 && player.getDeltaMovement().y <= 0) Movement.ledge(player).filter(ledge -> player.getY() < ground || ledge.to().y - ground > JUMP).ifPresent(ledge -> start(player, ledge));
            return;
        }
        Vec3 expected = climb.at(climb.tick);
        boolean over = player.input.shiftKeyDown || !player.isAlive() || player.isPassenger() || player.position().distanceTo(expected) > PULLED_AWAY || !Movement.open(player, climb.ledge);
        if (!over) {
            player.setPos(climb.at(++climb.tick));
            player.setDeltaMovement(Vec3.ZERO);
            over = climb.tick >= climb.ticks;
            if (over) player.setOnGround(true);
        }
        if (over) {
            climb = null;
            Movement.stopClimbing(player);
        }
    }

    private static void start(LocalPlayer player, Movement.Ledge ledge) {
        climb = new Climb(player.position(), ledge, Movement.climbTicks(player, player.position(), ledge));
        // One more, because this tick counts too.
        Movement.climb(player, ledge, climb.ticks + 1);
        player.setDeltaMovement(Vec3.ZERO);
        PacketDistributor.sendToServer(new MovementInput.Climb(ledge.to(), ledge.low()));
    }

    @SubscribeEvent
    static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer player = Minecraft.getInstance().player;
        // Doors, hatches and buttons still work from a ladder.
        if (player == null || !Movement.handsBusy(player) || event.isUseItem() && climb == null) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    @SubscribeEvent
    static void onHand(RenderHandEvent event) { if (climb != null) event.setCanceled(true); }
}
