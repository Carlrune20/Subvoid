package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

/** An item that has parts which glow, in the world and in the hand. */
final class GlowModel extends BakedModelWrapper<BakedModel> {
    private final boolean glows;
    private final Map<BakedModel, BakedModel> others = new IdentityHashMap<>();
    private final ItemOverrides overrides = new ItemOverrides() {
        @Override
        public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity holder, int seed) {
            BakedModel now = originalModel.getOverrides().resolve(originalModel, stack, level, holder, seed);
            return now == null || now == originalModel ? GlowModel.this : others.computeIfAbsent(now, GlowModel::new);
        }
    };

    GlowModel(BakedModel model) {
        super(model);
        glows = glows(model);
    }

    /** The cells in a case are part of the model, so {@link LampLight#glows} would find those that are not there. */
    private static boolean glows(BakedModel model) {
        RandomSource random = RandomSource.create(0);
        for (int side = 0; side <= 6; side++) if (LampLight.glows(model.getQuads(null, side == 6 ? null : Direction.from3DDataValue(side), random, ModelData.EMPTY, null))) return true;
        return false;
    }

    @Override public ItemOverrides getOverrides() { return overrides; }
    @Override public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) { return List.of(this); }

    @Override
    public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) {
        List<RenderType> types = super.getRenderTypes(stack, fabulous);
        if (!glows || !Shine.active()) return types;
        List<RenderType> all = new ArrayList<>(types);
        all.add(Shine.PARTS);
        return all;
    }

    /** Pictures in the inventory have no light around them. */
    @Override
    public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean leftHand) {
        BakedModel turned = super.applyTransform(context, pose, leftHand);
        return context == ItemDisplayContext.GUI ? turned : this;
    }
}
