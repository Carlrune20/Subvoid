package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Shooting;
import subvoid.mod.guard.Guard;

/** Draws guards. What they are and what they say stands over their heads in green. */
final class GuardRenderer extends HumanoidMobRenderer<Guard, GuardRenderer.Model> {
    private static final ResourceLocation TEXTURE = Subvoid.id("textures/entity/guard.png");
    private static final float SHADOW = 0.5f, SIZE = 0.9375f, SEAT = 0.6f, LETTER = 0.022f;
    private static final int WORDS = 0xFF55FF6E, NAME = 0xFF2FA845, EDGE = 0xFF051A0A;
    /** How close one has to be to read a name, and what they say, in blocks. */
    private static final double NAMES = 10, SPEECH = 40;

    GuardRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(context.bakeLayer(ModelLayers.PLAYER)), SHADOW);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)), new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
        addLayer(new VisorLayer<>(this));
    }

    @Override public ResourceLocation getTextureLocation(Guard guard) { return TEXTURE; }
    @Override protected void scale(Guard guard, PoseStack pose, float partialTick) {
        pose.scale(SIZE, SIZE, SIZE);
        if (guard.seated()) pose.translate(0, SEAT, 0);
    }
    @Override protected boolean shouldShowName(Guard guard) { return guard.isAlive() && (guard.speech() != null || entityRenderDispatcher.distanceToSqr(guard) < NAMES * NAMES); }

    @Override
    protected void renderNameTag(Guard guard, Component name, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        double distance = Math.sqrt(entityRenderDispatcher.distanceToSqr(guard));
        pose.pushPose();
        pose.translate(0, guard.getBbHeight() + 0.45, 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        // Words get a little bigger with distance, so that they can be read.
        float size = LETTER * (float) Math.max(1, distance / 8);
        pose.scale(size, -size, size);
        if (distance < NAMES) write(name, 0, NAME, pose, buffers);
        if (guard.speech() != null && distance < SPEECH) write(guard.speech(), -11, WORDS, pose, buffers);
        pose.popPose();
    }

    /** Walls hide it, or it would give everyone away. The dark edge keeps it readable before a bright sky. */
    private void write(Component words, float y, int color, PoseStack pose, MultiBufferSource buffers) {
        Font font = getFont();
        font.drawInBatch8xOutline(words.getVisualOrderText(), -font.width(words) / 2f, y, color, EDGE, pose.last().pose(), buffers, LightTexture.FULL_BRIGHT);
    }

    /** A person who carries a gun across the chest until it is needed, and can kneel behind a wall. */
    static final class Model extends HumanoidModel<Guard> {
        private static final float RAISED = -0.85f, UPRIGHT = -2.8f, HAND = 10 / 16f, AHEAD = 1.8f / 16;
        private float raised;

        Model(ModelPart root) { super(root); }

        @Override
        public void setupAnim(Guard guard, float walk, float speed, float age, float yaw, float pitch) {
            Shooting.Stance stance = Shooting.stance(guard);
            crouching = false;
            riding = guard.seated();
            leftArmPose = ArmPose.EMPTY;
            rightArmPose = stance.reloading() ? ArmPose.CROSSBOW_CHARGE : stance.aiming() ? ArmPose.CROSSBOW_HOLD : ArmPose.EMPTY;
            super.setupAnim(guard, walk, speed, age, yaw, pitch);
            if (rightArmPose == ArmPose.EMPTY) {
                float sway = rightArm.xRot * 0.15f;
                turn(rightArm, 1, -0.75f + sway, -0.55f);
                turn(leftArm, 1, -1.05f + sway, 0.75f);
            }
            raised = guard.raised(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
            turn(rightArm, raised, RAISED, -0.3f);
            // The free hand works on the gun while they load it.
            turn(leftArm, raised, stance.reloading() ? -0.8f + 0.2f * Mth.sin(age * 0.35f) : -0.95f, 0.6f);
            if (guard.isCrouching()) kneel();
            hat.copyFrom(head);
        }

        private static void turn(ModelPart arm, float much, float x, float y) {
            arm.xRot = Mth.lerp(much, arm.xRot, x);
            arm.yRot = Mth.lerp(much, arm.yRot, y);
            arm.zRot = Mth.lerp(much, arm.zRot, 0);
        }

        /** On one knee with a straight back, so that all of them is where bullets can hit them, and nothing goes through the wall ahead. */
        private void kneel() {
            body.xRot = 0.22f;
            body.y = 11.5f;
            head.y = 12.5f;
            body.z = head.z = -1.5f;
            rightArm.y = leftArm.y = 13.8f;
            rightArm.z = leftArm.z = 0.8f;
            rightLeg.setPos(-2.1f, 21.6f, -3);
            rightLeg.setRotation(1.5f, 0, 0);
            leftLeg.setPos(2.5f, 15.6f, 3);
            leftLeg.setRotation(-0.75f, -0.1f, 0);
        }

        /** Before a wall the muzzle points up, close to the chest. */
        @Override
        public void translateToHand(HumanoidArm side, PoseStack pose) {
            super.translateToHand(side, pose);
            if (side != HumanoidArm.RIGHT || raised == 0) return;
            pose.translate(0, 0, raised * -AHEAD);
            pose.rotateAround(Axis.XP.rotation(raised * (UPRIGHT - RAISED)), 0, HAND, 0);
        }
    }
}
