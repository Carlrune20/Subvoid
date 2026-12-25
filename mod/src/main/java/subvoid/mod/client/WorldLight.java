package subvoid.mod.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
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
    private static final ModConfigSpec.IntValue PIXELS = OPTIONS.comment("How sharp shadows are: the width of their two pictures in pixels. 2048 is quicker, 8192 is sharper.").defineInRange("shadow_pixels", 4096, 1024, 8192);
    public static final ModConfigSpec CONFIG = OPTIONS.build();

    /** Shadows this close have a picture of their own, so that they are sharp right in front of the eyes. */
    private static final int NEAR_REACH = 20;
    private static final ShadowMap NEAR = new ShadowMap(2, 100), FAR = new ShadowMap(4, 300);
    /** The picture of glow and light shafts is this much smaller than the screen. */
    private static final int SOFT = 4;

    private static RenderTarget copy, soft, softer;
    private static VertexBuffer screen;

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
        if (amount > 0) {
            NEAR.fit(NEAR_REACH, PIXELS.get());
            FAR.fit(DISTANCE.get(), PIXELS.get());
            NEAR.draw(minecraft, level, camera, light);
            FAR.draw(minecraft, level, camera, light);
        }
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);

        RenderTarget main = minecraft.getMainRenderTarget();
        copy = fitted(copy, main.width, main.height);
        soft = fitted(soft, Math.max(main.width / SOFT, 1), Math.max(main.height / SOFT, 1));
        softer = fitted(softer, soft.width, soft.height);
        Matrix4f fromScreen = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).invert();
        for (ShaderInstance shader : List.of(SkyShaders.air, SkyShaders.light)) {
            SkyShaders.set(shader, sky);
            shader.setSampler("Color", main.getColorTextureId());
            shader.setSampler("Depth", main.getDepthTextureId());
            shader.setSampler("Shadow", FAR.picture(main));
            shader.setSampler("NearShadow", NEAR.picture(main));
            shader.safeGetUniform("FromScreen").set(fromScreen);
            shader.safeGetUniform("ToShadow").set(FAR.from(camera));
            shader.safeGetUniform("ToNearShadow").set(NEAR.from(camera));
            shader.safeGetUniform("SunDirection").set(sun);
            shader.safeGetUniform("LightDirection").set(light);
            shader.safeGetUniform("LightAmount").set(amount);
            shader.safeGetUniform("Reach").set(FAR.reach());
            shader.safeGetUniform("NearReach").set(NEAR.reach());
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
}
