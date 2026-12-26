package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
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
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Shooting;
import subvoid.mod.guard.Guard;

/** Draws guards. What they are and what they say stands over their heads in green. */
final class GuardRenderer extends HumanoidMobRenderer<Guard, GuardRenderer.Model> {
    private static final ResourceLocation TEXTURE = Subvoid.id("textures/entity/guard.png");
    private static final float SHADOW = 0.5f, SIZE = 0.9375f, LETTER = 0.022f;
    private static final int WORDS = 0xFF55FF6E, NAME = 0xFF2FA845, EDGE = 0xFF051A0A;
    /** How close one has to be to read a name, and what they say, in blocks. */
    private static final double NAMES = 10, SPEECH = 40;

    GuardRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(context.bakeLayer(ModelLayers.PLAYER)), SHADOW);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)), new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
        addLayer(new VisorLayer<>(this));
    }

    @Override public ResourceLocation getTextureLocation(Guard guard) { return TEXTURE; }
    @Override protected void scale(Guard guard, PoseStack pose, float partialTick) { pose.scale(SIZE, SIZE, SIZE); }
    @Override protected boolean shouldShowName(Guard guard) { return guard.isAlive() && (guard.speech() != null || entityRenderDispatcher.distanceToSqr(guard) < NAMES * NAMES); }

    @Override
    protected void renderNameTag(Guard guard, Component name, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        double distance = Math.sqrt(entityRenderDispatcher.distanceToSqr(guard));
        pose.pushPose();
        pose.translate(0, guard.getBbHeight() + 0.45, 0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        // Words get a little bigger with distance, so that they can be read.
        float size = LETTER * (float) Math.max(1, distance / 14);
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

    /** A person who carries a gun across the chest until it is needed, and can crouch low behind a wall. */
    static final class Model extends HumanoidModel<Guard> {
        Model(ModelPart root) { super(root); }

        @Override
        public void setupAnim(Guard guard, float walk, float speed, float age, float yaw, float pitch) {
            Shooting.Stance stance = Shooting.stance(guard);
            crouching = false;
            leftArmPose = ArmPose.EMPTY;
            rightArmPose = stance.reloading() ? ArmPose.CROSSBOW_CHARGE : stance.aiming() ? ArmPose.CROSSBOW_HOLD : ArmPose.EMPTY;
            super.setupAnim(guard, walk, speed, age, yaw, pitch);
            if (rightArmPose == ArmPose.EMPTY) {
                float sway = rightArm.xRot * 0.15f;
                rightArm.xRot = -0.75f + sway;
                rightArm.yRot = -0.55f;
                rightArm.zRot = 0;
                leftArm.xRot = -1.05f + sway;
                leftArm.yRot = 0.75f;
                leftArm.zRot = 0;
            }
            if (guard.isCrouching()) duck();
            hat.copyFrom(head);
        }

        private void duck() {
            float down = 14.5f, ahead = -4;
            body.xRot = 0.95f;
            body.y = head.y = down;
            body.z = head.z = ahead;
            rightArm.y = leftArm.y = down + 2;
            rightArm.z = leftArm.z = ahead + 1;
            rightLeg.y = leftLeg.y = 20.5f;
            rightLeg.z = leftLeg.z = 5;
            rightLeg.xRot = -1.35f;
            leftLeg.xRot = -1.5f;
            rightLeg.yRot = 0.25f;
            leftLeg.yRot = -0.25f;
        }
    }
}
