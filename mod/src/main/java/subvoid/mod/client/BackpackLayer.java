package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import subvoid.mod.body.Backpacks;

/** Draws the model of a backpack on the back of its wearer. */
final class BackpackLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    /** Where the shoulders and the back are in the models, whose outer side faces north. In pixels, from the middle of the block. */
    private static final float SHOULDERS = 5, BACK = 2;
    /** How far the back is from the middle of the body, without and with armor on it. */
    private static final float SKIN = 2.3f, ARMOR = 3.2f;
    private static final float PIXEL = 1 / 16f;

    BackpackLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) { super(parent); }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer wearer, float walk, float speed, float partialTick, float age, float yaw, float pitch) {
        ItemStack pack = Backpacks.seen(wearer);
        if (pack.isEmpty() || wearer.isInvisible()) return;
        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);
        pose.translate(0, SHOULDERS * PIXEL, ((wearer.getItemBySlot(EquipmentSlot.CHEST).isEmpty() ? SKIN : ARMOR) + BACK) * PIXEL);
        // Up is down in the models of creatures, and this turns the outer side backward too.
        pose.mulPose(Axis.XP.rotationDegrees(180));
        Minecraft.getInstance().getItemRenderer().renderStatic(wearer, pack, ItemDisplayContext.NONE, false, pose, buffers, wearer.level(), light, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }
}
