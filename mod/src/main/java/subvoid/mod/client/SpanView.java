package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import java.util.function.ToIntFunction;
import java.util.stream.IntStream;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import subvoid.api.Cell;
import subvoid.api.Span;

/** Draws the parts of wires that hang in the air, as a curve and not in steps. */
final class SpanView {
    /** Length of a straight piece, and half the thickness of a wire, in blocks. */
    private static final double PIECE = 0.5, HALF = 0.5 / Cell.PER_BLOCK;

    private SpanView() {}

    /** Points along it, in blocks. */
    static List<Vec3> points(Span span) {
        int pieces = Math.max(1, Mth.ceil(span.length() / Cell.PER_BLOCK / PIECE));
        return IntStream.rangeClosed(0, pieces).mapToObj(i -> {
            double[] at = span.at((double) i / pieces);
            return new Vec3(at[0], at[1], at[2]).scale(1.0 / Cell.PER_BLOCK);
        }).toList();
    }

    /** Draws one straight piece. */
    static void piece(VertexConsumer buffer, PoseStack.Pose pose, Vec3 from, Vec3 to, TextureAtlasSprite sprite, ToIntFunction<BlockPos> light) { piece(buffer, pose, from, to, HALF, sprite, light); }

    /** @param half half of its thickness */
    static void piece(VertexConsumer buffer, PoseStack.Pose pose, Vec3 from, Vec3 to, double half, TextureAtlasSprite sprite, ToIntFunction<BlockPos> light) {
        Vec3 way = to.subtract(from);
        // It reaches a little into the next one, so that no gap shows at the bend.
        Vec3 along = way.normalize(), over = along.scale(half * 0.3), side = along.cross(new Vec3(0, 1, 0)).lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : along.cross(new Vec3(0, 1, 0)).normalize(), up = side.cross(along);
        Vec3 start = from.subtract(over), end = to.add(over);
        int packed = light.applyAsInt(BlockPos.containing(from.add(to).scale(0.5)));
        float length = (float) Math.min(1, way.length());
        for (Vec3 out : List.of(up, side, up.reverse(), side.reverse())) {
            Vec3 across = along.cross(out);
            float shade = (float) (out.x * out.x * 0.6 + out.z * out.z * 0.8 + out.y * out.y * (out.y > 0 ? 1 : 0.5));
            for (int i = 0; i < 4; i++) {
                boolean far = i == 1 || i == 2;
                Vec3 at = (far ? end : start).add(out.scale(half)).add(across.scale(i >= 2 ? half : -half));
                buffer.addVertex(pose, (float) at.x, (float) at.y, (float) at.z).setColor(shade, shade, shade, 1).setUv(sprite.getU(far ? length : 0), sprite.getV(i >= 2 ? 1f / Cell.PER_BLOCK : 0))
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packed).setNormal(pose, (float) out.x, (float) out.y, (float) out.z);
            }
        }
    }
}
