package subvoid.mod.arms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import subvoid.mod.Subvoid;
import subvoid.mod.body.Body;
import subvoid.sim.arms.Melee;

/** The server's side of blows with pipes and knives. Like shots, they are checked against what the attacker saw. */
public final class Fighting {
    private static final ResourceKey<DamageType> BLADE = ResourceKey.create(Registries.DAMAGE_TYPE, Subvoid.id("blade")), BLUNT = ResourceKey.create(Registries.DAMAGE_TYPE, Subvoid.id("blunt"));
    /** A blow is wider than a bullet. These are tried from the middle to the sides, in degrees. */
    private static final int[] SWEEP = {0, -6, 6, -12, 12};
    private static final double PUSH = 0.45, HUNGER = 0.01;
    private static final int STAGGER_TICKS = 14, STAGGER_STRENGTH = 3;

    private Fighting() {}

    /** Whether someone is out of breath, which makes blows weak and slow. */
    public static boolean winded(Player player) { return Body.mortal(player) && !Body.vitals(player).canSprint(); }

    /**
     * One blow, if there can be one.
     *
     * @param seen the time that the attacker saw around them
     * @param now in milliseconds
     */
    public static boolean swing(ServerPlayer player, GunInput.Aimed aimed, double seen, double now) {
        ItemStack stack = player.getMainHandItem();
        Melee melee = MeleeItem.melee(stack);
        if (melee == null || !Shooting.free(player)) return false;
        boolean winded = winded(player);
        if (!Shooting.ready(player, stack, now, melee.millisBetweenBlows(winded))) return false;
        if (Body.mortal(player)) Body.vitals(player).effort(melee.breath() * Body.effort(player), HUNGER);
        ServerLevel level = player.serverLevel();
        Vec3 from = Shooting.believable(player, aimed.from());
        double time = Shooting.fair(level, seen);
        level.playSound(player, player.blockPosition(), Guns.sound("melee.swing"), SoundSource.PLAYERS, (float) melee.loudness(), 1);
        Bullets.Struck struck = touch(level, player, melee, from, aimed.yaw(), aimed.pitch(), time);
        if (struck == null) return true;
        if (struck.body() == null) level.playSound(null, struck.at().x, struck.at().y, struck.at().z, Guns.sound(struck.metal() ? "impact.metal" : "melee.wall"), SoundSource.PLAYERS, (float) melee.loudness(), 1);
        else hit(level, player, melee, struck, melee.damage(winded));
        return true;
    }

    /** The first one that a blow reaches, or else the wall in front. */
    private static Bullets.Struck touch(ServerLevel level, ServerPlayer player, Melee melee, Vec3 from, float yaw, float pitch, double time) {
        List<Bullets.Struck> bodies = new ArrayList<>();
        Bullets.Struck wall = null;
        for (int side : SWEEP) {
            Bullets.Struck struck = Bullets.touch(level, player, from, Vec3.directionFromRotation(pitch, yaw + side), melee.reach(), body -> Shooting.then(body, time));
            if (struck != null && struck.body() != null) {
                // Someone right in the middle is who they meant.
                if (side == 0) return struck;
                bodies.add(struck);
            } else if (side == 0) wall = struck;
        }
        return bodies.stream().min(Comparator.comparingDouble(struck -> struck.at().distanceToSqr(from))).orElse(wall);
    }

    private static void hit(ServerLevel level, ServerPlayer player, Melee melee, Bullets.Struck struck, double damage) {
        LivingEntity body = struck.body();
        double bare = damage * struck.zone().damage, left = Protection.blow(body, struck.zone(), melee.threat(), bare);
        if (melee.blade()) Shooting.bleed(level, struck);
        level.playSound(null, struck.at().x, struck.at().y, struck.at().z, Guns.sound(melee.blade() ? "melee.cut" : "melee.thud"), SoundSource.PLAYERS, (float) melee.loudness(), 1);
        if (body instanceof Target target) target.struck(struck.zone(), left, bare - left);
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(melee.blade() ? BLADE : BLUNT), player);
        if (!body.hurt(source, (float) left) || melee.stagger() <= 0) return;
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        body.knockback(PUSH * melee.stagger(), Mth.sin(yaw), -Mth.cos(yaw));
        body.hurtMarked = true;
        body.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, (int) (STAGGER_TICKS * melee.stagger()), STAGGER_STRENGTH, false, false, false));
    }
}
