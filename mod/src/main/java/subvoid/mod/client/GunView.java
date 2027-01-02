package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.joml.Vector3f;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Mods;
import subvoid.mod.arms.Shooting;
import subvoid.sim.arms.Mod;

/** How guns are held, in the player's own hands and in those of others. */
final class GunView {
    /** Sights that bring things this much closer are drawn as a scope that fills the screen. */
    static final double SCOPE = 2.5;

    /**
     * Places on the model of a gun, in its own units.
     *
     * @param sight how high the eye has to be to look along the sights
     * @param muzzle how high and how far ahead the bullets come out
     */
    private record Places(double sight, double muzzle, double front) {}

    private static final Places USUAL = new Places(14.5, 10.5, -8);
    private static final Map<String, Places> PLACES = Map.ofEntries(Map.entry("cs_p04", new Places(13.9, 11.6, 0)), Map.entry("br_r50", new Places(15.1, 11, -1.5)), Map.entry("vx_k19", new Places(14.45, 10.6, -5)),
            Map.entry("vx_sm2", new Places(14.4, 10.6, -10)), Map.entry("cs_pd9", new Places(16.1, 10.7, -7)), Map.entry("br_sg12", new Places(14.15, 11, -14.5)), Map.entry("cs_sg8", new Places(15, 11, -13.5)),
            Map.entry("cs_cr3", new Places(14.65, 10.4, -7.5)), Map.entry("kd_ar14", new Places(15.4, 10.4, -13.5)), Map.entry("cs_ar20", new Places(15.25, 10.2, -15)), Map.entry("kd_br7", new Places(14.65, 10.4, -14.5)),
            Map.entry("kd_dm11", new Places(15.4, 10.4, -16.5)), Map.entry("kd_sr40", new Places(15.7, 10.5, -16.5)), Map.entry("br_mg6", new Places(16.4, 10.6, -16)), Map.entry("ux_pr3", new Places(16.9, 9.9, -9)),
            Map.entry("ux_rg9", new Places(15.7, 10.1, -16.5)));

    /**
     * Where things are fitted to a gun, in the units of its model.
     *
     * @param rail how high the rail on top is
     * @param top where on the rail a sight begins
     * @param under how low the lower side of the handguard is
     * @param front where the handguard begins
     */
    record Mounts(double rail, double top, double under, double front, double muzzle, double end) {
        /** How far a part has to go from the middle, where it is drawn. */
        double up(Mod mod) { return switch (mod) { case SIGHT, SCOPE -> rail; case LASER, GRIP -> under; case SUPPRESSOR -> muzzle; } - MIDDLE; }

        double back(Mod mod) { return switch (mod) { case SIGHT -> top; case SCOPE -> top - 2; case LASER -> front + 0.3; case GRIP -> front + 4.2; case SUPPRESSOR -> end; } - MIDDLE; }
    }

    private static final double MIDDLE = 8, SIGHT_LINE = 2.4, SUPPRESSOR = 5.6;
    /** Only these guns can have something fitted. */
    static final Map<String, Mounts> MOUNTS = Map.of("cs_cr3", mounts("cs_cr3", 13.35, 10.5, 7.94, -2), "kd_ar14", mounts("kd_ar14", 13.35, 10.5, 7.94, -5), "cs_ar20", mounts("cs_ar20", 13.85, 10.5, 7.4, -6.4),
            "kd_br7", mounts("kd_br7", 13.35, 9.5, 7.94, -6), "kd_dm11", mounts("kd_dm11", 13.35, 9.5, 7.94, -6), "br_sg12", mounts("br_sg12", 13.55, 5.5, 8, -12.5));

    private static Mounts mounts(String gun, double rail, double top, double under, double front) { return new Mounts(rail, top, under, front, PLACES.get(gun).muzzle, PLACES.get(gun).front); }

    private static final double EYE_DISTANCE = -0.62, SETTLE = 12, BACK = 0.09, UP = 3.5, EASE = 6;

    static final IClientItemExtensions EXTENSIONS = new IClientItemExtensions() {
        /** People hold guns up in front of them, with both hands. */
        @Override
        public HumanoidModel.ArmPose getArmPose(LivingEntity holder, InteractionHand hand, ItemStack stack) {
            if (hand != InteractionHand.MAIN_HAND) return null;
            return Shooting.stance(holder).reloading() ? HumanoidModel.ArmPose.CROSSBOW_CHARGE : HumanoidModel.ArmPose.CROSSBOW_HOLD;
        }

        @Override
        public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack, float partialTick, float equip, float swing) {
            if (stack != player.getMainHandItem()) return false;
            hold(pose, player, arm, stack, equip);
            return true;
        }
    };

    private static double kick, lowered, last;
    /** Where the end of the barrel was when it was last drawn, from the eye. The hand has the turn of the camera in it already. */
    private static Vec3 muzzle = new Vec3(0.3, -0.25, -1.2);

    private GunView() {}

    private static Places places(ItemStack gun) {
        String name = BuiltInRegistries.ITEM.getKey(gun.getItem()).getPath();
        Places places = PLACES.getOrDefault(name, USUAL);
        Mounts mounts = MOUNTS.get(name);
        Mods mods = Guns.mods(gun);
        if (mounts == null || mods.fitted().isEmpty()) return places;
        return new Places(mods.has(Mod.SIGHT) || mods.has(Mod.SCOPE) ? mounts.rail + SIGHT_LINE : places.sight, places.muzzle, places.front - (mods.has(Mod.SUPPRESSOR) ? SUPPRESSOR : 0));
    }

    static void kick() { kick = 1; }

    static Vec3 muzzle() { return muzzle; }

    private static void hold(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack, float equip) {
        double now = Util.getNanos() / 1e9, passed = Math.min(now - last, 0.1);
        last = now;
        kick *= Math.exp(-passed * SETTLE);
        lowered += ((GunControls.busy(player) ? 1 : player.isSprinting() ? 0.6 : 0) - lowered) * (1 - Math.exp(-passed * EASE));
        double aim = GunControls.aim(), hip = 1 - aim, side = arm == HumanoidArm.RIGHT ? 1 : -1;
        boolean left = arm == HumanoidArm.LEFT;
        BakedModel shown = Minecraft.getInstance().getItemRenderer().getModel(stack, player.level(), player, 0);
        ItemDisplayContext hand = left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        Places places = places(stack);
        PoseStack model = new PoseStack();
        shown.applyTransform(hand, model, left);
        Vector3f sight = model.last().pose().transformPosition(point(places.sight, 8));
        pose.translate(side * 0.56 * hip - sight.x * aim, -0.52 * hip - sight.y * aim - equip * 0.6 - lowered * 0.28 * hip, -0.72 * hip + (EYE_DISTANCE - sight.z) * aim + kick * BACK);
        pose.mulPose(Axis.XP.rotationDegrees((float) (kick * UP * (hip * 0.8 + 0.2) - lowered * 22 * hip)));
        pose.mulPose(Axis.ZP.rotationDegrees((float) (side * lowered * 18 * hip)));
        // The model is turned a little in the hand. With the sights up it has to be straight.
        Vector3f ahead = model.last().pose().transformDirection(new Vector3f(0, 0, -1));
        pose.rotateAround(Axis.YP.rotation((float) (Math.atan2(ahead.x, -ahead.z) * aim)), sight.x, sight.y, sight.z);
        PoseStack end = new PoseStack();
        end.mulPose(pose.last().pose());
        shown.applyTransform(hand, end, left);
        muzzle = new Vec3(end.last().pose().transformPosition(point(places.muzzle, places.front)));
    }

    private static Vector3f point(double y, double z) { return new Vector3f(0, (float) (y / 16 - 0.5), (float) (z / 16 - 0.5)); }
}
