package subvoid.mod.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * Sunlight and moonlight with shadows, light shafts, haze and glow, in the colors of the sky.
 * It works on the finished picture of the world. For the shadows, the world is drawn once more the way the sun sees it.
 */
public final class WorldLight {
    private static final ModConfigSpec.Builder OPTIONS = new ModConfigSpec.Builder();
    private static final ModConfigSpec.BooleanValue ON = OPTIONS.comment("Sunlight with shadows, light shafts, haze and glow. Turn it off on a slow computer or with a shader pack.").define("world_light", true);
    private static final ModConfigSpec.IntValue DISTANCE = OPTIONS.comment("How many blocks away shadows are drawn.").defineInRange("shadow_distance", 80, 32, 128);
    public static final ModConfigSpec CONFIG = OPTIONS.build();

    private static final int SHADOW_PIXELS = 2048, SHADOW_MILLIS = 200;
    private static final float DEEP = 220;
    /** A sun that moves further than this at once was moved by a command, or changed places with the moon. */
    private static final float JUMP = 0.02f;
    private static final int SECTION = 16;
    /** Parts of the world nobody has looked at yet cast the shadow of their rough shape, in steps of this many blocks. */
    private static final int ROUGH = 4;
    /** The picture of glow and light shafts is this much smaller than the screen. */
    private static final int SOFT = 4;
    private static final Vector3f UP = new Vector3f(0, 1, 0);

    private static RenderTarget shadows, copy, soft, softer;
    private static VertexBuffer screen;
    private static final Matrix4f SEES = new Matrix4f(), KEEPS = new Matrix4f();
    private static Vec3 middle = Vec3.ZERO;
    private static final Vector3f FROM = new Vector3f();
    private static long drawnAt;
    private static ClientLevel drawnFor;

    private WorldLight() {}

    /** Whether the light is on in a world. Without the usual way to draw the world there are no shadows, and light would shine through roofs. */
    static boolean active(ClientLevel level) { return ON.get() && SkyView.active(level) && SkyShaders.light != null && Minecraft.getInstance().levelRenderer.viewArea != null; }

    @SubscribeEvent
    static void onLevelDrawn(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !active(level)) return;
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vector3f sun = SkyView.sun(level, partialTick), light = sun.y > -0.02f ? sun : SkyView.moon(level, partialTick);
        float amount = Mth.clamp((light.y - 0.01f) / 0.12f, 0, 1);
        float[] sky = SkyView.OVERWORLD.values(level, partialTick);
        Vec3 camera = event.getCamera().getPosition();

        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        if (amount > 0) drawShadows(minecraft, level, camera, light);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);

        RenderTarget main = minecraft.getMainRenderTarget();
        copy = fitted(copy, main.width, main.height);
        soft = fitted(soft, Math.max(main.width / SOFT, 1), Math.max(main.height / SOFT, 1));
        softer = fitted(softer, soft.width, soft.height);
        Matrix4f fromScreen = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).invert();
        Matrix4f toShadow = new Matrix4f(KEEPS).mul(SEES).translate((float) (camera.x - middle.x), (float) (camera.y - middle.y), (float) (camera.z - middle.z));
        for (ShaderInstance shader : List.of(SkyShaders.air, SkyShaders.light)) {
            SkyShaders.set(shader, sky);
            shader.setSampler("Color", main.getColorTextureId());
            shader.setSampler("Depth", main.getDepthTextureId());
            shader.setSampler("Shadow", shadows == null ? main.getDepthTextureId() : shadows.getDepthTextureId());
            shader.safeGetUniform("FromScreen").set(fromScreen);
            shader.safeGetUniform("ToShadow").set(toShadow);
            shader.safeGetUniform("SunDirection").set(sun);
            shader.safeGetUniform("LightDirection").set(light);
            shader.safeGetUniform("LightAmount").set(amount);
            shader.safeGetUniform("Reach").set(shadows == null ? 0f : DISTANCE.get());
            shader.safeGetUniform("Seed").set(level.getGameTime() % 64 * 5.588238f);
        }
        draw(SkyShaders.air, soft);
        for (int spread = 1; spread <= 2; spread++) {
            blur(soft, softer, (float) spread / soft.width, 0);
            blur(softer, soft, 0, (float) spread / soft.height);
        }
        SkyShaders.light.setSampler("Soft", soft.getColorTextureId());
        SkyShaders.light.safeGetUniform("Pixel").set(1f / main.width, 1f / main.height);
        SkyShaders.light.safeGetUniform("InFluid").set(SkyView.clearView(event.getCamera()) ? 0f : 1f);
        draw(SkyShaders.light, copy);
        GlStateManager._glBindFramebuffer(36008, copy.frameBufferId);
        GlStateManager._glBindFramebuffer(36009, main.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, copy.width, copy.height, 0, 0, main.width, main.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

        main.bindWrite(true);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
    }

    private static void blur(RenderTarget from, RenderTarget to, float x, float y) {
        SkyShaders.blur.setSampler("Color", from.getColorTextureId());
        SkyShaders.blur.safeGetUniform("Step").set(x, y);
        draw(SkyShaders.blur, to);
    }

    private static void draw(ShaderInstance shader, RenderTarget to) {
        if (screen == null) screen = screen();
        to.bindWrite(true);
        screen.bind();
        screen.drawWithShader(new Matrix4f(), new Matrix4f(), shader);
        VertexBuffer.unbind();
    }

    private static RenderTarget fitted(RenderTarget target, int width, int height) {
        if (target != null && target.width == width && target.height == height) return target;
        if (target != null) target.destroyBuffers();
        RenderTarget fitted = new TextureTarget(width, height, false, Minecraft.ON_OSX);
        fitted.setFilterMode(GL11.GL_LINEAR);
        return fitted;
    }

    private static VertexBuffer screen() {
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        builder.addVertex(-1, -1, 0).addVertex(1, -1, 0).addVertex(1, 1, 0).addVertex(-1, 1, 0);
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(builder.buildOrThrow());
        VertexBuffer.unbind();
        return buffer;
    }

    /** Draws the world as the light sees it, a few times a second, because the sun is slow. */
    private static void drawShadows(Minecraft minecraft, ClientLevel level, Vec3 camera, Vector3f light) {
        Vec3 now = new Vec3(Mth.floor(camera.x), Mth.floor(camera.y), Mth.floor(camera.z));
        long time = Util.getMillis();
        if (level == drawnFor && now.equals(middle) && time < drawnAt + SHADOW_MILLIS && light.distance(FROM) < JUMP) return;
        drawnFor = level;
        drawnAt = time;
        middle = now;
        FROM.set(light);
        if (shadows == null) shadows = new TextureTarget(SHADOW_PIXELS, SHADOW_PIXELS, true, Minecraft.ON_OSX);
        float reach = DISTANCE.get();
        SEES.setLookAlong(new Vector3f(light).negate(), UP);
        KEEPS.setOrtho(-reach, reach, -reach, reach, -DEEP, DEEP);

        ViewArea area = minecraft.levelRenderer.viewArea;
        List<RenderSection> near = new ArrayList<>();
        LongSet known = new LongOpenHashSet();
        Vector3f at = new Vector3f();
        for (RenderSection section : area.sections) {
            CompiledSection compiled = section.getCompiled();
            if (compiled == CompiledSection.UNCOMPILED) continue;
            BlockPos origin = section.getOrigin();
            if (!inReach(at.set((float) (origin.getX() + SECTION / 2 - middle.x), (float) (origin.getY() + SECTION / 2 - middle.y), (float) (origin.getZ() + SECTION / 2 - middle.z)), reach + SECTION)) continue;
            known.add(SectionPos.asLong(origin));
            if (!compiled.hasNoRenderableLayers()) near.add(section);
        }

        shadows.clear(Minecraft.ON_OSX);
        shadows.bindWrite(true);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        ShaderInstance shader = SkyShaders.shadow;
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, SEES, KEEPS, minecraft.getWindow());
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
        MeshData rough = rough(minecraft, level, known, reach);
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

    private static boolean inReach(Vector3f place, float reach) {
        SEES.transformPosition(place);
        return Math.abs(place.x) < reach && Math.abs(place.y) < reach;
    }

    /** The ground where it is not ready to be drawn yet, so that no light falls into the caves under it. */
    private static MeshData rough(Minecraft minecraft, ClientLevel level, LongSet known, float reach) {
        TextureAtlasSprite solid = minecraft.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(ResourceLocation.withDefaultNamespace("block/stone"));
        float u = (solid.getU0() + solid.getU1()) / 2, v = (solid.getV0() + solid.getV1()) / 2;
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
        int wide = (int) reach + SECTION, x0 = Mth.floor(middle.x) - wide, z0 = Mth.floor(middle.z) - wide;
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
