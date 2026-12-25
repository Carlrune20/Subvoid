package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.content.Crystal;
import subvoid.mod.content.CrystalBank;
import subvoid.mod.content.CrystalCaseItem;

/**
 * A field case or a block with the crystals that are in it. Its model has all of them, and the tint index of a face says what it belongs to:
 * {@link #CRYSTALS} and twice the place of a crystal, plus one if it is charged, or {@link #GAUGE} and a step of the gauge.
 */
final class CrystalModel extends BakedModelWrapper<BakedModel> {
    private static final int CRYSTALS = 10, GAUGE = 40;

    /** For an item, which has no other way to say what is in it. */
    private final Crystal.Shown shown;
    private final Map<Crystal.Shown, BakedModel> items = new HashMap<>();
    private final ItemOverrides overrides = new ItemOverrides() {
        @Override
        public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity holder, int seed) {
            Crystal.Shown now = stack.getItem() instanceof CrystalCaseItem ? CrystalCaseItem.shown(stack) : Crystal.Shown.EMPTY;
            return now.equals(shown) ? CrystalModel.this : items.computeIfAbsent(now, s -> new CrystalModel(originalModel, s));
        }
    };

    CrystalModel(BakedModel whole) { this(whole, Crystal.Shown.EMPTY); }

    private CrystalModel(BakedModel whole, Crystal.Shown shown) {
        super(whole);
        this.shown = shown;
    }

    private static boolean visible(BakedQuad quad, Crystal.Shown shown) {
        int tint = quad.getTintIndex();
        if (tint < CRYSTALS) return true;
        if (tint >= GAUGE) return tint - GAUGE < shown.steps();
        int place = 1 << (tint - CRYSTALS) / 2;
        return (shown.filled() & place) != 0 && ((shown.charged() & place) != 0) == ((tint - CRYSTALS) % 2 == 1);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        Crystal.Shown now = data.has(CrystalBank.SHOWN) ? data.get(CrystalBank.SHOWN) : shown;
        return super.getQuads(state, side, random, data, type).stream().filter(quad -> visible(quad, now)).toList();
    }

    @Override public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) { return getQuads(state, side, random, ModelData.EMPTY, null); }

    // Without these the game would go on with the whole model

    @Override public ItemOverrides getOverrides() { return overrides; }
    @Override public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) { return List.of(this); }

    @Override
    public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean leftHand) {
        super.applyTransform(context, pose, leftHand);
        return this;
    }
}
