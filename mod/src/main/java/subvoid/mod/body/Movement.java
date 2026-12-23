package subvoid.mod.body;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Protection;
import subvoid.sim.arms.Armor;

/** Lying down and climbing. Server and client follow the same rules, so that they agree on where everyone is. */
public final class Movement {
    /** How far above their feet people in the air can grab something. A jump adds a block and a quarter. */
    private static final double REACH = 1.3, LOWEST = 0.3;
    /** Falling faster than this, in blocks a tick, hands slip off. */
    private static final double GRIP = 0.7;
    private static final double OVER = 0.62, UP_SPEED = 0.11, OVER_SPEED = 0.12, TIRED_SPEED = 0.6, CLEARANCE = 0.01;
    private static final double CLIMB_STAMINA = 12, CLIMB_HUNGER = 0.05;
    /** The server waits this much longer for a climb to end, for slow connections. */
    private static final int PATIENCE = 10;
    /** How much further a player may be from where the server knows them. */
    private static final double SLACK = 0.75;
    private static final double ARRIVED = 0.15, DEEP = 0.4, HARD_TO_SEE = 0.4;
    private static final float QUIET = 0.35f;
    /** Armor that makes less noise than this does not rattle. */
    private static final double RATTLES = 0.3, RATTLE = 2.5, NOTICED = 0.5;

    /** What someone is doing. Each side keeps its own. */
    private static final class State {
        private boolean prone;
        private int climbing;
        private Vec3 top = Vec3.ZERO;
        private double height;
    }

    /** Where a climb ends, and whether it is too low there to stand. */
    public record Ledge(Vec3 to, boolean low) {}

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Subvoid.ID);
    private static final Supplier<AttachmentType<State>> STATE = ATTACHMENTS.register("movement", () -> AttachmentType.builder(() -> new State()).build());

    private Movement() {}

    public static void register(IEventBus bus) {
        ATTACHMENTS.register(bus);
        bus.addListener(MovementInput::register);
    }

    // Lying down

    /** Whether they chose to lie down. In low places, people crawl without that. */
    public static boolean prone(Player player) { return player.getData(STATE).prone; }

    /** Whether they are flat on the ground, for whatever reason. */
    public static boolean flat(Player player) { return player.isVisuallyCrawling(); }

    public static boolean canLieDown(Player player) {
        return player.isAlive() && !player.isSpectator() && !player.isPassenger() && !player.isSleeping() && !player.isFallFlying() && !player.getAbilities().flying && player.getFluidTypeHeight(player.getMaxHeightFluidType()) < DEEP;
    }

    /** Returns whether they are lying now. */
    public static boolean lie(Player player, boolean down) {
        State state = player.getData(STATE);
        state.prone = down && canLieDown(player);
        player.setForcedPose(state.prone ? Pose.SWIMMING : null);
        if (state.prone) player.setSprinting(false);
        return state.prone;
    }

    // Climbing

    public static boolean climbing(Player player) { return player.getData(STATE).climbing > 0; }

    /** Whether both hands are in use, so that they cannot hold or work anything. */
    public static boolean handsBusy(Player player) {
        State state = player.getData(STATE);
        return state.climbing > 0 || Body.mortal(player) && player.onClimbable() && !player.onGround() && Math.abs(player.getY() - state.height) > 0.01;
    }

    /** The lowest ledge in front of a player that is in reach and has room, if they can climb now. */
    public static Optional<Ledge> ledge(Player player) {
        if (player.onGround() || player.onClimbable() || player.isInWater() || flat(player) || climbing(player) || !canLieDown(player) || player.getDeltaMovement().y < -GRIP) return Optional.empty();
        return ledge(player, player.position());
    }

    private static Optional<Ledge> ledge(Player player, Vec3 from) {
        Direction ahead = player.getDirection();
        EntityDimensions low = player.getDimensions(Pose.SWIMMING), tall = player.getDimensions(Pose.STANDING);
        AABB front = low.makeBoundingBox(from).move(ahead.getStepX() * OVER, 0, ahead.getStepZ() * OVER);
        List<Double> tops = new ArrayList<>();
        for (VoxelShape shape : player.level().getCollisions(player, new AABB(front.minX, from.y + LOWEST, front.minZ, front.maxX, from.y + REACH, front.maxZ)))
            for (AABB box : shape.toAabbs()) if (box.maxY >= from.y + LOWEST && box.maxY <= from.y + REACH) tops.add(box.maxY + CLEARANCE);
        for (double top : tops.stream().distinct().sorted().toList()) {
            Vec3 to = new Vec3(from.x + ahead.getStepX() * OVER, top, from.z + ahead.getStepZ() * OVER);
            if (clear(player, tall, from, to)) return Optional.of(new Ledge(to, false));
            if (clear(player, low, from, to)) return Optional.of(new Ledge(to, true));
        }
        return Optional.empty();
    }

    /** Whether someone of this size fits all the way up and then over. */
    private static boolean clear(Player player, EntityDimensions size, Vec3 from, Vec3 to) {
        AABB start = size.makeBoundingBox(from).deflate(CLEARANCE / 2), end = size.makeBoundingBox(to).deflate(CLEARANCE / 2);
        return player.level().noCollision(player, start.expandTowards(0, to.y - from.y, 0)) && player.level().noCollision(player, end.expandTowards(from.x - to.x, 0, from.z - to.z));
    }

    /** Whether there is still room where a climb ends. Blocks can move or appear on the way. */
    public static boolean open(Player player, Ledge ledge) {
        return player.level().noCollision(player, player.getDimensions(ledge.low ? Pose.SWIMMING : Pose.STANDING).makeBoundingBox(ledge.to).deflate(CLEARANCE / 2));
    }

    public static int climbTicks(Player player, Vec3 from, Ledge ledge) {
        double speed = !Body.mortal(player) ? 1 : Armor.climb(Protection.weight(player)) * (Body.vitals(player).canSprint() ? 1 : TIRED_SPEED);
        return upTicks(from, ledge, speed) + (int) Math.ceil(OVER / (OVER_SPEED * speed));
    }

    private static int upTicks(Vec3 from, Ledge ledge, double speed) { return Math.max(1, (int) Math.ceil((ledge.to.y - from.y) / (UP_SPEED * speed))); }

    /** Where someone is after this many ticks of a climb that takes so many in all: first up, then over the edge. */
    public static Vec3 along(Vec3 from, Ledge ledge, int tick, int ticks) {
        double up = (ledge.to.y - from.y) / UP_SPEED, over = OVER / OVER_SPEED, done = (double) tick / ticks * (up + over);
        if (done < up) return new Vec3(from.x, from.y + done / up * (ledge.to.y - from.y), from.z);
        double part = Math.min(1, (done - up) / over);
        return new Vec3(from.x + part * (ledge.to.x - from.x), ledge.to.y, from.z + part * (ledge.to.z - from.z));
    }

    /** Begins to climb. On a server, the time it takes is only an estimate. */
    public static void climb(Player player, Ledge ledge, int ticks) {
        State state = player.getData(STATE);
        state.climbing = player.level().isClientSide ? ticks : ticks + PATIENCE;
        state.top = ledge.to;
        player.resetFallDistance();
        player.stopUsingItem();
        player.setSprinting(false);
        if (ledge.low) lie(player, true);
    }

    public static void stopClimbing(Player player) { player.getData(STATE).climbing = 0; }

    /** A client says that its player climbs. Puts them back if that cannot be. */
    static void climb(ServerPlayer player, Vec3 to, boolean low) {
        Ledge claimed = new Ledge(to, low);
        Vec3 way = to.subtract(player.position());
        boolean possible = canLieDown(player) && !player.isInWater() && way.horizontalDistance() <= OVER + SLACK && way.y > 0 && way.y <= REACH + SLACK && open(player, claimed) && held(player, claimed);
        if (!possible) {
            player.connection.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
            return;
        }
        climb(player, claimed, climbTicks(player, player.position(), claimed));
        if (Body.mortal(player)) Body.vitals(player).effort(CLIMB_STAMINA * Body.effort(player), CLIMB_HUNGER);
    }

    /** Whether there is something to stand on where a climb ends. */
    private static boolean held(Player player, Ledge ledge) {
        AABB feet = player.getDimensions(Pose.SWIMMING).makeBoundingBox(ledge.to);
        return !player.level().noCollision(player, new AABB(feet.minX, feet.minY - 4 * CLEARANCE, feet.minZ, feet.maxX, feet.minY, feet.maxZ));
    }

    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.level().isClientSide && !player.isLocalPlayer()) return;
        State state = player.getData(STATE);
        if (state.prone && !canLieDown(player)) lie(player, false);
        if (state.climbing > 0) {
            player.resetFallDistance();
            if (!player.level().isClientSide && (player.onGround() || !player.isAlive() || player.position().distanceTo(state.top) < ARRIVED)) state.climbing = 0;
            else state.climbing--;
        }
        state.height = player.getY();
    }

    // Busy hands

    @SubscribeEvent
    static void onAttack(AttackEntityEvent event) { if (handsBusy(event.getEntity())) event.setCanceled(true); }

    @SubscribeEvent
    static void onDig(PlayerInteractEvent.LeftClickBlock event) { if (handsBusy(event.getEntity())) event.setCanceled(true); }

    @SubscribeEvent
    static void onUse(PlayerInteractEvent.RightClickItem event) { if (handsBusy(event.getEntity())) event.setCanceled(true); }

    @SubscribeEvent
    static void onKeepUsing(LivingEntityUseItemEvent.Tick event) { if (event.getEntity() instanceof Player player && handsBusy(player)) player.stopUsingItem(); }

    // Being harder to notice

    @SubscribeEvent
    static void onSeen(LivingEvent.LivingVisibilityEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (flat(player)) event.modifyVisibility(HARD_TO_SEE);
        else event.modifyVisibility(1 + NOTICED * Protection.noise(player));
    }

    @SubscribeEvent
    static void onSound(PlayLevelSoundEvent.AtPosition event) {
        if (event.getSound() == null || !event.getSound().value().getLocation().getPath().endsWith(".step")) return;
        for (Player player : event.getLevel().players()) {
            if (player.distanceToSqr(event.getPosition()) >= 0.01) continue;
            double noise = Protection.noise(player);
            if (flat(player)) event.setNewVolume(event.getNewVolume() * QUIET);
            else if (noise > RATTLES) player.playSound(Guns.sound("armor.rattle"), (float) (event.getNewVolume() * noise * RATTLE), 1);
        }
    }
}
