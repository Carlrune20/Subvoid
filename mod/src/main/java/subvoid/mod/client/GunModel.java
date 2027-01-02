package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Mods;
import subvoid.sim.arms.Mod;

/** A gun with whatever is fitted to it. */
final class GunModel extends BakedModelWrapper<BakedModel> {
    private final GunView.Mounts mounts;
    private final Map<Mod, BakedModel> parts;
    private final Map<Integer, BakedModel> fitted = new HashMap<>();
    private final ItemOverrides overrides = new ItemOverrides() {
        @Override
        public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity holder, int seed) {
            Mods mods = Guns.mods(stack);
            return mods.fitted().isEmpty() ? GunModel.this : fitted.computeIfAbsent(mods.bits(), bits -> new Fitted(originalModel, mods));
        }
    };

    private GunModel(BakedModel gun, GunView.Mounts mounts, Map<Mod, BakedModel> parts) {
        super(gun);
        this.mounts = mounts;
        this.parts = parts;
    }

    static ModelResourceLocation part(Mod mod) { return ModelResourceLocation.standalone(Subvoid.id("item/mod_" + Mods.name(mod))); }

    /** The model of a gun that things can be fitted to, or the same as before if there are no places for them. */
    static BakedModel of(BakedModel gun, String name, Map<ModelResourceLocation, BakedModel> all) {
        GunView.Mounts mounts = GunView.MOUNTS.get(name);
        if (mounts == null) return gun;
        Map<Mod, BakedModel> parts = new EnumMap<>(Mod.class);
        for (Mod mod : Mod.values()) parts.put(mod, all.get(part(mod)));
        return new GunModel(gun, mounts, parts);
    }

    @Override public ItemOverrides getOverrides() { return overrides; }

    @Override
    public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean leftHand) {
        super.applyTransform(context, pose, leftHand);
        Held.drawn(context, pose, mounts);
        return this;
    }

    private final class Fitted extends BakedModelWrapper<BakedModel> {
        /** What belongs to no side of a block, which is everything on a gun. */
        private final List<BakedQuad> quads;

        Fitted(BakedModel gun, Mods mods) {
            super(gun);
            RandomSource random = RandomSource.create(0);
            quads = new ArrayList<>(gun.getQuads(null, null, random, ModelData.EMPTY, null));
            for (Mod mod : Mod.values()) if (mods.has(mod)) {
                Transformation moved = new Transformation(new Vector3f((float) mounts.side(mod) / 16, (float) mounts.up(mod) / 16, (float) mounts.back(mod) / 16), null, null, null);
                for (int side = 0; side <= 6; side++) quads.addAll(QuadTransformers.applying(moved).process(parts.get(mod).getQuads(null, side == 6 ? null : Direction.from3DDataValue(side), random, ModelData.EMPTY, null)));
            }
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) { return side == null ? quads : super.getQuads(state, side, random, data, type); }

        @Override public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) { return getQuads(state, side, random, ModelData.EMPTY, null); }
        @Override
        public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean leftHand) {
            super.applyTransform(context, pose, leftHand);
            Held.drawn(context, pose, mounts);
            return this;
        }

        @Override public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) { return List.of(this); }
    }
}
