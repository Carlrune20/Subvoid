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
import subvoid.api.CellBox;
import subvoid.api.Wire;
import subvoid.mod.content.Pulleys;

/** Draws glued blocks on the move, with the wires on them. Parts that turn or show text stand still until they arrive. */
final class MovingRenderer extends EntityRenderer<Pulleys.Moving> {
    MovingRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override
    public void render(Pulleys.Moving moving, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (moving.standing()) return;
        BlockPos origin = BlockPos.containing(moving.getX(), moving.getY() + 0.5, moving.getZ());
        pose.pushPose();
        pose.translate(-0.5, 0, -0.5);
        moving.eachBlock((at, state) -> {
            pose.pushPose();
            pose.translate(at.getX(), at.getY(), at.getZ());
            MachineRenderer.block(state, pose, buffers, LevelRenderer.getLightColor(moving.level(), origin.offset(at)), OverlayTexture.NO_OVERLAY);
            pose.popPose();
        });
        for (Wire wire : moving.wires())
            for (CellBox box : wire.boxes()) SubvoidClient.wire(wire, box, buffers.getBuffer(RenderType.cutout()), pose.last(), at -> LevelRenderer.getLightColor(moving.level(), origin.offset(at)));
        pose.popPose();
    }

    @Override public ResourceLocation getTextureLocation(Pulleys.Moving moving) { return InventoryMenu.BLOCK_ATLAS; }
}
