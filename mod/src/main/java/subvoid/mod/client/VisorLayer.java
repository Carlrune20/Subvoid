package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Arms;

/** The parts of worn armor that glow, each in the color of its own piece. */
final class VisorLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    VisorLayer(RenderLayerParent<T, M> parent) { super(parent); }

    @Override
    @SuppressWarnings("unchecked")
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T wearer, float walk, float speed, float partialTick, float age, float yaw, float pitch) {
        if (wearer.isInvisible()) return;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack stack = wearer.getItemBySlot(slot);
            if (!(stack.getItem() instanceof Arms.Armor armor) || !(ArmorModels.glowing(armor) instanceof HumanoidModel<?> model)) continue;
            HumanoidModel<T> glowing = (HumanoidModel<T>) model;
            getParentModel().copyPropertiesTo(glowing);
            glowing.setAllVisible(true);
            RenderType type = RenderType.entityCutoutNoCull(Subvoid.id("textures/item/" + armor.set + "_armor.png"));
            int color = 0xFF000000 | Arms.visor(stack);
            glowing.renderToBuffer(pose, buffers.getBuffer(type), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color);
            if (Shine.collecting()) glowing.renderToBuffer(pose, Shine.into(Shine.BUFFERS).getBuffer(type), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color);
        }
    }
}
