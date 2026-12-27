package subvoid.mod.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Target;

/** Draws test targets as plain people, with one color for each part of the body. */
final class TargetRenderer extends HumanoidMobRenderer<Target, HumanoidModel<Target>> {
    private static final ResourceLocation TEXTURE = Subvoid.id("textures/entity/target.png");
    private static final float SHADOW = 0.5f;

    TargetRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), SHADOW);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)), new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
        addLayer(new VisorLayer<>(this));
    }

    @Override public ResourceLocation getTextureLocation(Target target) { return TEXTURE; }
}
