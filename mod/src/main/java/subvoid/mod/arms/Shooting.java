package subvoid.mod.arms;

import io.netty.buffer.ByteBuf;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.Subvoid;
import subvoid.mod.body.Movement;
import subvoid.mod.content.PowerCell;
import subvoid.mod.content.PowerCellItem;
import subvoid.sim.arms.Ammo;
import subvoid.sim.arms.Figure;
import subvoid.sim.arms.Gun;
import subvoid.sim.arms.Mod;
import subvoid.sim.arms.Trigger;

/** The server's side of shooting. It decides who is hit, and what is left in the gun. */
public final class Shooting {
    /** How far from their place on the server a shooter may claim to be. */
    private static final double SLACK = 1.5;
    private static final int BLOOD = 6;

    /** What someone does with their gun, for everyone who sees them. */
    public record Stance(boolean aiming, boolean reloading) {
        public static final Stance EASY = new Stance(false, false);
        private static final StreamCodec<ByteBuf, Stance> STREAM = StreamCodec.composite(ByteBufCodecs.BOOL, Stance::aiming, ByteBufCodecs.BOOL, Stance::reloading, Stance::new);
    }

    /** What only the server needs to know about someone's gun. */
    private static final class Hands {
        private Trigger trigger = new Trigger();
        private Item weapon;
        /** The gun that is being loaded or cleared, with what, and how long that still takes. */
        private ItemStack open = ItemStack.EMPTY;
        private @Nullable Item ammo;
        private int left;
    }

    static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Subvoid.ID);
    private static final Supplier<AttachmentType<Stance>> STANCE = ATTACHMENTS.register("stance", () -> AttachmentType.builder(() -> Stance.EASY).sync(Stance.STREAM).build());
    private static final Supplier<AttachmentType<Hands>> HANDS = ATTACHMENTS.register("gun_hands", () -> AttachmentType.builder(() -> new Hands()).build());
    private static final Supplier<AttachmentType<Past>> PAST = ATTACHMENTS.register("past", () -> AttachmentType.builder(() -> new Past()).build());

    private Shooting() {}

    public static Stance stance(LivingEntity entity) { return entity.getExistingData(STANCE).orElse(Stance.EASY); }

    public static void stance(LivingEntity entity, Stance stance) {
        if (stance.equals(stance(entity))) return;
        entity.setData(STANCE, stance);
        entity.syncData(STANCE);
    }

    /** Whether someone could hold and work a gun now. */
    public static boolean free(Player player) { return player.isAlive() && !player.isSpectator() && !player.isSleeping() && !player.isUsingItem() && !Movement.handsBusy(player); }

    static void aim(ServerPlayer player, boolean up) { stance(player, new Stance(up && Guns.gun(player.getMainHandItem()) != null, stance(player).reloading)); }

    /**
     * One shot, if there can be one.
     *
     * @param seen the time that the shooter saw around them
     * @param now in milliseconds
     */
    public static boolean shoot(ServerPlayer player, GunInput.Aimed aimed, double seen, double now) {
        ItemStack stack = player.getMainHandItem();
        Gun gun = Guns.gun(stack);
        Hands hands = player.getData(HANDS);
        if (gun == null || !free(player)) return false;
        Loaded loaded = Guns.loaded(stack);
        Ammo ammo = Guns.ammo(loaded.ammo());
        if (loaded.rounds() <= 0 || ammo == null || hands.left > 0 && !gun.oneByOne()) return false;
        if (!ready(player, stack, now, gun.millisBetweenShots())) return false;
        stopReloading(player);
        Guns.load(stack, loaded.fire());

        GunInput.Aimed fair = new GunInput.Aimed(believable(player, aimed.from()), aimed.yaw(), aimed.pitch(), (float) Math.clamp(aimed.spread(), 0, 2 * gun.aim().spread()));
        fire(player.serverLevel(), player, stack, gun, ammo, loaded, fair, fair(player.serverLevel(), seen), body -> true);
        return true;
    }

    /** One shot of someone who is no player, if there is a round in their gun. Those who are spared cannot be hit. */
    public static boolean shoot(Mob shooter, GunInput.Aimed aimed, Predicate<LivingEntity> spared) {
        ItemStack stack = shooter.getMainHandItem();
        Gun gun = Guns.gun(stack);
        Loaded loaded = Guns.loaded(stack);
        Ammo ammo = Guns.ammo(loaded.ammo());
        if (gun == null || ammo == null || loaded.rounds() <= 0 || !(shooter.level() instanceof ServerLevel level)) return false;
        Guns.load(stack, loaded.fire());
        fire(level, shooter, stack, gun, ammo, loaded, aimed, level.getGameTime(), spared.negate());
        return true;
    }

    /** @param loaded what was in the gun before this shot @param time when everyone was where the shooter saw them */
    private static void fire(ServerLevel level, LivingEntity shooter, ItemStack stack, Gun gun, Ammo ammo, Loaded loaded, GunInput.Aimed aimed, double time, Predicate<LivingEntity> mayHit) {
        record Wound(double damage, double stopped, Figure.Zone worst) {}
        Map<LivingEntity, Wound> wounds = new LinkedHashMap<>();
        Vec3 end = aimed.from();
        for (Vec3 direction : Bullets.directions(aimed.yaw(), aimed.pitch(), loaded.shots(), aimed.spread(), ammo.pellets(), ammo.scatter())) {
            Bullets.Path path = Bullets.fly(level, shooter, gun, ammo.power(gun), aimed.from(), direction, body -> mayHit.test(body) ? then(body, time) : null);
            end = path.end();
            for (Bullets.Struck struck : path.struck()) {
                if (struck.body() == null) {
                    Bullets.damage(level, struck, ammo.power(gun), ammo.damage(gun));
                    continue;
                }
                boolean stopped = Protection.stops(struck.body(), struck.zone(), ammo.power(gun));
                double bare = ammo.damage(gun) * struck.left() * struck.zone().damage, left = Protection.bullet(struck.body(), struck.zone(), ammo.power(gun), bare);
                if (!stopped) bleed(level, struck);
                else level.playSound(null, struck.at().x, struck.at().y, struck.at().z, Guns.sound("armor.hit"), SoundSource.PLAYERS, 1, 1);
                // All pellets that hit someone are one wound.
                wounds.merge(struck.body(), new Wound(left, bare - left, struck.zone()), (a, b) -> new Wound(a.damage + b.damage, a.stopped + b.stopped, a.worst.damage > b.worst.damage ? a.worst : b.worst));
                if (stopped) break;
            }
        }
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(Guns.BULLET), shooter);
        wounds.forEach((body, wound) -> {
            if (body instanceof Target target) target.struck(wound.worst, wound.damage, wound.stopped);
            body.hurt(source, (float) wound.damage);
        });
        boolean quiet = Guns.mods(stack).has(Mod.SUPPRESSOR);
        PacketDistributor.sendToPlayersTrackingEntity(shooter, new GunInput.Shot(shooter.getId(), aimed, loaded.shots(), stack.getItem(), loaded.ammo(), quiet));
        NeoForge.EVENT_BUS.post(new ShotEvent(level, shooter, aimed.from(), end, quiet));
    }

    /** Whether the weapon in someone's hand can be used again. If so, it is used now. */
    static boolean ready(ServerPlayer player, ItemStack stack, double now, double between) {
        Hands hands = player.getData(HANDS);
        if (hands.weapon != stack.getItem()) hands.trigger = new Trigger();
        hands.weapon = stack.getItem();
        return hands.trigger.pull(now, between);
    }

    /** The time that an attacker says they saw, within reason. */
    static double fair(ServerLevel level, double seen) { return Math.clamp(seen, level.getGameTime() - Past.TICKS, (double) level.getGameTime()); }

    /** Where someone was at a time. */
    public static Past.Moment then(LivingEntity body, double time) {
        Past.Moment moment = body.getExistingData(PAST).map(past -> past.at(time)).orElse(null);
        return moment == null ? Past.Moment.of(body) : moment;
    }

    /** Shots start at the eyes that the client had, unless those are too far away or behind a wall. */
    static Vec3 believable(ServerPlayer player, Vec3 claimed) {
        Vec3 eyes = player.getEyePosition();
        if (claimed.distanceTo(eyes) > SLACK) return eyes;
        return player.level().clip(new ClipContext(eyes, claimed, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS ? claimed : eyes;
    }

    static void bleed(ServerLevel level, Bullets.Struck struck) {
        Vec3 at = struck.at();
        // Whoever was hit would have it right in front of their eyes.
        for (ServerPlayer player : level.players()) if (player != struck.body()) level.sendParticles(player, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()), false, at.x, at.y, at.z, BLOOD, 0.05, 0.05, 0.05, 0.05);
        level.playSound(null, at.x, at.y, at.z, Guns.sound("impact.flesh"), SoundSource.PLAYERS, 1, 1);
    }

    // Loading

    /** Begins to load, if that makes sense. */
    public static void reload(ServerPlayer player, boolean other) {
        ItemStack stack = player.getMainHandItem();
        Gun gun = Guns.gun(stack);
        Hands hands = player.getData(HANDS);
        if (gun == null || hands.left > 0 || !free(player)) return;
        Loaded loaded = Guns.loaded(stack);
        hands.ammo = Guns.next(player, gun, loaded, other);
        if (hands.ammo == null) return;
        hands.open = stack;
        hands.left = gun.reloadTicks();
        stance(player, new Stance(stance(player).aiming, true));
        hear(player, "gun.reload_start");
    }

    private static void stopReloading(ServerPlayer player) {
        Hands hands = player.getData(HANDS);
        hands.left = 0;
        hands.open = ItemStack.EMPTY;
        stance(player, new Stance(stance(player).aiming, false));
    }

    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) { if (event.getEntity() instanceof ServerPlayer player) tick(player); }

    private static void tick(ServerPlayer player) {
        Hands hands = player.getData(HANDS);
        if (stance(player).aiming && Guns.gun(player.getMainHandItem()) == null) aim(player, false);
        if (hands.left == 0) return;
        Gun gun = Guns.gun(hands.open);
        if (gun == null || player.getMainHandItem() != hands.open || !free(player)) stopReloading(player);
        else if (--hands.left == 0) finish(player, gun, hands);
    }

    private static void finish(ServerPlayer player, Gun gun, Hands hands) {
        ItemStack stack = hands.open;
        Loaded loaded = Guns.loaded(stack);
        int rounds = loaded.rounds();
        if (loaded.ammo() != hands.ammo && rounds > 0) {
            // Charge does not go back into a cell.
            if (!player.hasInfiniteMaterials() && !(loaded.ammo() instanceof PowerCellItem)) player.getInventory().placeItemBackInInventory(new ItemStack(loaded.ammo(), rounds));
            rounds = 0;
        }
        rounds += take(player, hands.ammo, gun.oneByOne() ? 1 : gun.magazine() - rounds);
        Guns.load(stack, loaded.with(rounds, hands.ammo));
        hear(player, gun.oneByOne() ? "gun.shell" : "gun.reload_end");
        if (gun.oneByOne() && rounds < gun.magazine() && Guns.supply(player, gun).containsKey(hands.ammo)) hands.left = gun.reloadTicks();
        else stopReloading(player);
    }

    /** Plays a sound for everyone else. Players hear their own guns without the server. */
    private static void hear(ServerPlayer player, String sound) { player.level().playSound(player, player.blockPosition(), Guns.sound(sound), SoundSource.PLAYERS, 1, 1); }

    /** Takes loose rounds from someone, or charge from their cells, and returns how many there were. */
    private static int take(Player player, Item ammo, int wanted) {
        if (player.hasInfiniteMaterials()) return wanted;
        if (ammo instanceof PowerCellItem) {
            int taken = 0;
            for (ItemStack stack : player.getInventory().items) if (stack.is(ammo)) taken += PowerCell.takeShots(stack, wanted - taken);
            return taken;
        }
        return player.getInventory().clearOrCountMatchingItems(stack -> stack.is(ammo), wanted, player.inventoryMenu.getCraftSlots());
    }

    // Looking back

    @SubscribeEvent
    static void onEntityTick(EntityTickEvent.Post event) { if (!event.getEntity().level().isClientSide && event.getEntity() instanceof LivingEntity body) body.getData(PAST).remember(body); }
}
