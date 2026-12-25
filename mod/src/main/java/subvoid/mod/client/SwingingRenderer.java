package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import org.joml.Quaternionf;
import subvoid.api.CellBox;
import subvoid.api.Wire;
import subvoid.mod.content.Swinging;

/** Draws welded blocks that a bearing turns, with the wires on them. */
final class SwingingRenderer extends EntityRenderer<Swinging> {
    SwingingRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override
    public void render(Swinging swinging, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (swinging.standing()) return;
        pose.pushPose();
        pose.translate(0, 0.5, 0);
        // Clockwise from the front is the other way around for a turn about the axis.
        pose.mulPose(new Quaternionf().rotationAxis((float) Math.toRadians(-swinging.turned(partialTick)), swinging.axis().step()));
        pose.translate(-0.5, -0.5, -0.5);
        swinging.eachBlock((at, state, cells) -> {
            pose.pushPose();
            pose.translate(at.getX(), at.getY(), at.getZ());
            MachineRenderer.block(state, cells, pose, buffers, light(swinging, at), OverlayTexture.NO_OVERLAY);
            pose.popPose();
        });
        for (Wire wire : swinging.wires())
            for (CellBox box : wire.boxes()) SubvoidClient.wire(wire, box, buffers.getBuffer(RenderType.cutout()), pose.last(), at -> light(swinging, at));
        pose.popPose();
    }

    private static int light(Swinging swinging, BlockPos at) { return LevelRenderer.getLightColor(swinging.level(), swinging.place(at)); }

    @Override public ResourceLocation getTextureLocation(Swinging swinging) { return InventoryMenu.BLOCK_ATLAS; }
}
