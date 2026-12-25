package subvoid.mod.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.CompiledSection;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/** The world as the sun or the moon sees it, around the camera. What it cannot see is in the shadow. */
final class ShadowMap {
    private static final float DEEP = 220;
    /** A sun that moves further than this at once was moved by a command, or changed places with the moon. */
    private static final float JUMP = 0.02f;
    private static final int SECTION = 16;
    /** Parts of the world nobody has looked at yet cast the shadow of their rough shape, in steps of this many blocks. */
    private static final int ROUGH = 4;
    private static final Vector3f UP = new Vector3f(0, 1, 0);

    private final double step;
    private final long millis;
    private final Matrix4f sees = new Matrix4f(), keeps = new Matrix4f();
    private final Vector3f from = new Vector3f();
    private Vec3 middle = Vec3.ZERO;
    private int reach, pixels;
    private RenderTarget target;
    private long drawnAt;
    private ClientLevel drawnFor;

    /** Drawn again after the camera moved this many blocks, or after this time, because the sun is slow. */
    ShadowMap(double step, long millis) {
        this.step = step;
        this.millis = millis;
    }

    /** Covers this many blocks around the camera with a picture of this width. */
    void fit(int blocks, int width) {
        if (blocks != reach || width != pixels) drawnFor = null;
        reach = blocks;
        pixels = width;
    }

    private void free() {
        target.destroyBuffers();
        target = null;
    }

    /** How many blocks around the camera have shadows, or 0 before the first picture. */
    float reach() { return target == null ? 0 : (float) (reach - step); }

    /** The picture, or something else that is there while there is none yet. */
    int picture(RenderTarget other) { return (target == null ? other : target).getDepthTextureId(); }

    /** From blocks around the camera to places in the picture. */
    Matrix4f from(Vec3 camera) { return new Matrix4f(keeps).mul(sees).translate((float) (camera.x - middle.x), (float) (camera.y - middle.y), (float) (camera.z - middle.z)); }

    /** Draws the world as the light sees it, unless the last picture is still good. */
    void draw(Minecraft minecraft, ClientLevel level, Vec3 camera, Vector3f light) {
        long time = Util.getMillis();
        if (level == drawnFor && camera.distanceTo(middle) < step && time < drawnAt + millis && light.distance(from) < JUMP) return;
        drawnFor = level;
        drawnAt = time;
        middle = new Vec3(Mth.floor(camera.x), Mth.floor(camera.y), Mth.floor(camera.z));
        from.set(light);
        if (target != null && target.width != pixels) free();
        if (target == null) target = new TextureTarget(pixels, pixels, true, Minecraft.ON_OSX);
        sees.setLookAlong(new Vector3f(light).negate(), UP);
        // The pixels stay on the same places of the world while the camera moves, so that edges do not crawl
        double pixel = 2.0 * reach / pixels;
        double x = sees.m00() * middle.x + sees.m10() * middle.y + sees.m20() * middle.z, y = sees.m01() * middle.x + sees.m11() * middle.y + sees.m21() * middle.z;
        sees.translateLocal((float) (x - Math.floor(x / pixel) * pixel), (float) (y - Math.floor(y / pixel) * pixel), 0);
        keeps.setOrtho(-reach, reach, -reach, reach, -DEEP, DEEP);

        ViewArea area = minecraft.levelRenderer.viewArea;
        List<RenderSection> near = new ArrayList<>();
        LongSet known = new LongOpenHashSet();
        Vector3f at = new Vector3f();
        for (RenderSection section : area.sections) {
            CompiledSection compiled = section.getCompiled();
            if (compiled == CompiledSection.UNCOMPILED) continue;
            BlockPos origin = section.getOrigin();
            if (!inReach(at.set((float) (origin.getX() + SECTION / 2 - middle.x), (float) (origin.getY() + SECTION / 2 - middle.y), (float) (origin.getZ() + SECTION / 2 - middle.z)))) continue;
            known.add(SectionPos.asLong(origin));
            if (!compiled.hasNoRenderableLayers()) near.add(section);
        }

        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        ShaderInstance shader = SkyShaders.shadow;
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, sees, keeps, minecraft.getWindow());
        shader.apply();
        Uniform offset = shader.CHUNK_OFFSET;
        for (RenderType layer : List.of(RenderType.solid(), RenderType.cutoutMipped(), RenderType.cutout()))
            for (RenderSection section : near) {
                if (section.getCompiled().isEmpty(layer)) continue;
                BlockPos origin = section.getOrigin();
                offset.set((float) (origin.getX() - middle.x), (float) (origin.getY() - middle.y), (float) (origin.getZ() - middle.z));
                offset.upload();
                VertexBuffer buffer = section.getBuffer(layer);
                buffer.bind();
                buffer.draw();
            }
        offset.set(0f, 0f, 0f);
        offset.upload();
        MeshData rough = rough(minecraft, level, known);
        if (rough != null) {
            try (VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC)) {
                buffer.bind();
                buffer.upload(rough);
                buffer.draw();
            }
        }
        shader.clear();
        VertexBuffer.unbind();
    }

    private boolean inReach(Vector3f place) {
        sees.transformPosition(place);
        return Math.abs(place.x) < reach + SECTION && Math.abs(place.y) < reach + SECTION;
    }

    /** The ground where it is not ready to be drawn yet, so that no light falls into the caves under it. */
    private MeshData rough(Minecraft minecraft, ClientLevel level, LongSet known) {
        TextureAtlasSprite solid = minecraft.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(ResourceLocation.withDefaultNamespace("block/stone"));
        float u = (solid.getU0() + solid.getU1()) / 2, v = (solid.getV0() + solid.getV1()) / 2;
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
        int wide = reach + SECTION, x0 = Mth.floor(middle.x) - wide, z0 = Mth.floor(middle.z) - wide;
        x0 -= Math.floorMod(x0, ROUGH);
        z0 -= Math.floorMod(z0, ROUGH);
        for (int x = x0; x < x0 + 2 * wide; x += ROUGH)
            for (int z = z0; z < z0 + 2 * wide; z += ROUGH) {
                if (!level.hasChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z))) continue;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + ROUGH / 2, z + ROUGH / 2);
                if (top <= level.getMinBuildHeight() || known.contains(SectionPos.asLong(new BlockPos(x, top - 1, z)))) continue;
                float left = (float) (x - middle.x), back = (float) (z - middle.z), y = (float) (top - middle.y);
                corner(builder, left, y, back, u, v);
                corner(builder, left, y, back + ROUGH, u, v);
                corner(builder, left + ROUGH, y, back + ROUGH, u, v);
                corner(builder, left + ROUGH, y, back, u, v);
            }
        return builder.build();
    }

    private static void corner(BufferBuilder builder, float x, float y, float z, float u, float v) {
        builder.addVertex(x, y, z).setColor(-1).setUv(u, v).setLight(0).setNormal(0, 1, 0);
    }
}
