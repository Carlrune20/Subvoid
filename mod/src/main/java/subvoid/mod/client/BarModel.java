package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.content.Bars;

/** Bars of steel toward the blocks that they reach, also at a slant. See {@link Bars}. */
final class BarModel extends BakedModelWrapper<BakedModel> {
    private final Bars.Bar block;
    private final Map<List<Bars.Arm>, List<BakedQuad>> known = new ConcurrentHashMap<>();

    BarModel(BakedModel empty, Bars.Bar block) {
        super(empty);
        this.block = block;
    }

    @Override public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) { return ModelData.of(Bars.ARMS, block.arms(state, level, pos)); }
    @Override public boolean useAmbientOcclusion() { return false; }
    @Override public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) { return ChunkRenderTypeSet.of(RenderType.solid()); }
    @Override public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext context, PoseStack pose, boolean leftHand) { return this; }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        List<Bars.Arm> arms = data.get(Bars.ARMS);
        // Cracks and pieces that move have no neighbors
        if (arms == null && state != null) arms = block.arms(state, net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        return side != null || arms == null ? List.of() : known.computeIfAbsent(arms, this::draw);
    }

    private List<BakedQuad> draw(List<Bars.Arm> arms) {
        List<BakedQuad> quads = new ArrayList<>();
        Vec3 middle = new Vec3(0.5, 0.5, 0.5);
        // A plate where more than two meet
        double size = arms.size() > 2 && arms.stream().anyMatch(Bars.Arm::ends) ? block.half * 1.3 : block.half;
        if (arms.stream().anyMatch(Bars.Arm::ends)) bar(quads, middle.add(0, -size, 0), middle.add(0, size, 0), size, true);
        for (Bars.Arm arm : arms) bar(quads, middle, middle.add(Vec3.atLowerCornerOf(arm.to()).scale(arm.whole() ? 1 : 0.5)), block.half, false);
        return List.copyOf(quads);
    }

    private void bar(List<BakedQuad> quads, Vec3 from, Vec3 to, double half, boolean caps) {
        TextureAtlasSprite sprite = getParticleIcon(ModelData.EMPTY);
        Vec3 along = to.subtract(from).normalize(), side = Math.abs(along.y) > 0.99 ? new Vec3(1, 0, 0) : along.cross(new Vec3(0, 1, 0)).normalize(), up = side.cross(along);
        float length = (float) Math.min(1, to.distanceTo(from)), width = (float) (2 * half);
        for (Vec3 out : List.of(up, side, up.reverse(), side.reverse())) {
            Vec3 across = along.cross(out).scale(half), lift = out.scale(half);
            quad(quads, sprite, out, width, length, from.add(lift).subtract(across), to.add(lift).subtract(across), to.add(lift).add(across), from.add(lift).add(across));
        }
        if (!caps) return;
        Vec3 a = side.scale(half), b = up.scale(half);
        quad(quads, sprite, along, width, width, to.subtract(a).subtract(b), to.add(a).subtract(b), to.add(a).add(b), to.subtract(a).add(b));
        quad(quads, sprite, along.reverse(), width, width, from.subtract(a).subtract(b), from.subtract(a).add(b), from.add(a).add(b), from.add(a).subtract(b));
    }

    /** Turned so that it is seen from outside. */
    private static void quad(List<BakedQuad> quads, TextureAtlasSprite sprite, Vec3 out, float width, float length, Vec3... corners) {
        boolean turned = corners[1].subtract(corners[0]).cross(corners[2].subtract(corners[1])).dot(out) < 0;
        var baker = new QuadBakingVertexConsumer();
        baker.setSprite(sprite);
        baker.setDirection(Direction.getNearest(out.x, out.y, out.z));
        baker.setShade(true);
        baker.setHasAmbientOcclusion(false);
        for (int i = 0; i < 4; i++) {
            int k = turned ? 3 - i : i;
            Vec3 at = corners[k];
            baker.addVertex((float) at.x, (float) at.y, (float) at.z).setColor(-1).setUv(sprite.getU(k >= 2 ? width : 0), sprite.getV(k == 1 || k == 2 ? length : 0)).setNormal((float) out.x, (float) out.y, (float) out.z);
        }
        quads.add(baker.bakeQuad());
    }
}
