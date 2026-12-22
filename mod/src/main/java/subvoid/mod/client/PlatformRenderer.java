package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.mod.content.Content;
import subvoid.mod.content.Elevators;

/** Draws an elevator platform on the move, as the blocks it is made of. */
final class PlatformRenderer extends EntityRenderer<Elevators.Platform> {
    PlatformRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override
    public void render(Elevators.Platform platform, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        BlockState state = Content.ELEVATOR_PLATFORM.get().defaultBlockState();
        // Light comes from the block above, because the platform itself may be inside the shaft's floor.
        int above = LevelRenderer.getLightColor(platform.level(), platform.blockPosition().above());
        for (BlockPos at : BlockPos.betweenClosed(platform.low(), platform.high())) {
            pose.pushPose();
            pose.translate(at.getX() - 0.5, 0, at.getZ() - 0.5);
            MachineRenderer.block(state, pose, buffers, above, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    @Override public ResourceLocation getTextureLocation(Elevators.Platform platform) { return InventoryMenu.BLOCK_ATLAS; }
}
