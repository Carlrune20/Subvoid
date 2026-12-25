package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.client.model.data.ModelData;
import subvoid.mod.Subvoid;
import subvoid.mod.body.LootBag;

/** Draws a loot bag from its block model. */
final class LootBagRenderer extends EntityRenderer<LootBag> {
    static final ModelResourceLocation MODEL = ModelResourceLocation.standalone(Subvoid.id("block/loot_bag"));
    private static final float SHADOW = 0.45f;

    LootBagRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = SHADOW;
    }

    @Override
    public void render(LootBag bag, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.translate(-0.5, 0, -0.5);
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(RenderType.cutout()), null, minecraft.getModelManager().getModel(MODEL), 1, 1, 1, light, OverlayTexture.NO_OVERLAY,
                ModelData.EMPTY, null);
        pose.popPose();
        super.render(bag, yaw, partialTick, pose, buffers, light);
    }

    @Override public ResourceLocation getTextureLocation(LootBag bag) { return InventoryMenu.BLOCK_ATLAS; }
}
