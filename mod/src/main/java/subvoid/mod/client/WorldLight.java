package subvoid.mod.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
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
import subvoid.sim.sky.SkyPart;

/**
 * Sunlight and moonlight with shadows, light shafts, haze and glow, in the colors of the sky, and the light of lamps in their own colors.
 * It works on the finished picture of the world. For the shadows, the world is drawn once more the way the sun sees it.
 */
public final class WorldLight {
    private static final ModConfigSpec.Builder OPTIONS = new ModConfigSpec.Builder();
    private static final ModConfigSpec.BooleanValue ON = OPTIONS.comment("Sunlight with shadows, light shafts, haze, lamps in color and glow. Turn it off on a slow computer or with a shader pack.").define("world_light", true);
    static final ModConfigSpec.IntValue GLOW = OPTIONS.comment("How strongly lamps, screens and crystals glow, in percent.").defineInRange("glow_strength", 100, 0, 300);
    private static final ModConfigSpec.IntValue DISTANCE = OPTIONS.comment("How many blocks away shadows are drawn.").defineInRange("shadow_distance", 80, 32, 128);
    private static final ModConfigSpec.IntValue PIXELS = OPTIONS.comment("How sharp shadows are: the width of their two pictures in pixels. 2048 is quicker, 8192 is sharper.").defineInRange("shadow_pixels", 4096, 1024, 8192);
    static final ModConfigSpec.BooleanValue REFLECTIONS = OPTIONS.comment("Water, glass and smooth things mirror what is around them. Part of the world light.").define("reflections", true);
    static final ModConfigSpec.IntValue REFLECTION_STEPS = OPTIONS.comment("How finely reflections look for things in the picture. 12 is quicker, 40 finds thin things far away.").defineInRange("reflection_steps", 28, 8, 48);
    static final ModConfigSpec.BooleanValue CLEAR_WATER = OPTIONS.comment("Water has waves and depth instead of the usual texture. Only together with reflections.").define("clear_water", true);
    static final ModConfigSpec.BooleanValue MATERIALS = OPTIONS.comment("All blocks have relief and shine by what they are made of, such as steel, wet clay or polished stone. Part of the world light.").define("materials", true);
    static final ModConfigSpec.IntValue MATERIAL_DISTANCE = OPTIONS.comment("How many blocks away relief and shine are drawn.").defineInRange("material_distance", 64, 16, 256);
    static final ModConfigSpec.BooleanValue FAR_LAND = OPTIONS.comment("Land far beyond the render distance, in a simpler shape.").define("far_land", true);
    static final ModConfigSpec.IntValue FAR_DISTANCE = OPTIONS.comment("How many chunks away the far land ends.").defineInRange("far_distance", 256, 64, 512);
    static final ModConfigSpec.IntValue FAR_DETAIL = OPTIONS.comment("How fine the far land is, in percent. Twice as much needs about four times the memory of the graphics card.").defineInRange("far_detail", 100, 50, 200);
    static final ModConfigSpec.BooleanValue SHOTS = OPTIONS.comment("Shots light up the room around them for a moment. Turn it off if flashing light is a problem for you.").define("muzzle_light", true);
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
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY && active(level)) Shine.collect();
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES && active(level)) {
            Shine.keepDepth(minecraft);
            Matrix4f fromScreen = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).invert();
            Mirror.beforeWater(minecraft, level, event.getCamera().getPosition(), fromScreen, !SkyView.clearView(event.getCamera()), event.getPartialTick().getGameTimeDeltaPartialTick(false));
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) Mirror.afterWater();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !active(level)) return;
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vector3f sun = SkyView.sun(level, partialTick), light = sun.y > -0.02f ? sun : SkyView.moon(level, partialTick);
        float amount = Mth.clamp((light.y - 0.01f) / 0.12f, 0, 1);
        float[] sky = SkyView.OVERWORLD.values(level, partialTick);
        Vec3 camera = event.getCamera().getPosition();

        LampLight.update(level, camera);
        Shine.machines(event.getModelViewMatrix());
        Shine.blocks(minecraft, LampLight.glowing(minecraft, event.getFrustum()), camera, event.getModelViewMatrix(), event.getProjectionMatrix());
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        boolean surfaces = Mirror.surfaces(minecraft, level, camera, event.getModelViewMatrix(), event.getProjectionMatrix(), partialTick);
        if (amount > 0) {
            NEAR.fit(NEAR_REACH, PIXELS.get());
            FAR.fit(DISTANCE.get(), PIXELS.get());
            NEAR.draw(minecraft, level, camera, light);
            FAR.draw(minecraft, level, camera, light);
        }
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);

        RenderTarget main = minecraft.getMainRenderTarget();
        copy = Shine.fitted(copy, main.width, main.height, false);
        soft = Shine.fitted(soft, Math.max(main.width / SOFT, 1), Math.max(main.height / SOFT, 1), false);
        softer = Shine.fitted(softer, soft.width, soft.height, false);
        Matrix4f fromScreen = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).invert();
        for (ShaderInstance shader : List.of(SkyShaders.air, SkyShaders.light)) {
            SkyShaders.set(shader, sky);
            FarLand.set(shader);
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
        Mirror.set(SkyShaders.veil, surfaces);
        Shine.blur(true, sky[SkyPart.AIR.start()], fromScreen);
        Shine.set(SkyShaders.light);
        LampLight.set(SkyShaders.light, camera);
        SkyShaders.light.setSampler("Soft", soft.getColorTextureId());
        SkyShaders.light.safeGetUniform("Pixel").set(1f / main.width, 1f / main.height);
        SkyShaders.light.safeGetUniform("InFluid").set(SkyView.clearView(event.getCamera()) ? 0f : 1f);
        SkyShaders.light.setSampler("SolidDepth", Shine.solidDepth());
        SkyShaders.light.safeGetUniform("ClearWater").set(surfaces && Mirror.clearWater() ? 1f : 0f);
        Mirror.setWaves(SkyShaders.light, level, camera, partialTick);
        Mirror.set(SkyShaders.light, surfaces);
        draw(SkyShaders.light, copy);
        // Before the mirror, so that water and floors show what flashlights and shots light up
        Torches.draw(event, copy, true);
        if (surfaces && Mirror.on() && SkyView.clearView(event.getCamera())) {
            SkyShaders.set(SkyShaders.mirror, sky);
            SkyShaders.mirror.setSampler("Depth", main.getDepthTextureId());
            SkyShaders.mirror.safeGetUniform("FromScreen").set(fromScreen);
            SkyShaders.mirror.safeGetUniform("ToScreen").set(new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix()));
            SkyShaders.mirror.safeGetUniform("SunDirection").set(sun);
            LampLight.set(SkyShaders.mirror, camera);
            LampLight.setList(SkyShaders.mirror, level, camera);
            FarLand.set(SkyShaders.mirror);
            Mirror.draw(copy, main);
        } else {
            GlStateManager._glBindFramebuffer(36008, copy.frameBufferId);
            GlStateManager._glBindFramebuffer(36009, main.frameBufferId);
            GlStateManager._glBlitFrameBuffer(0, 0, copy.width, copy.height, 0, 0, main.width, main.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        }

        main.bindWrite(true);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        Shine.clear();
        if (minecraft.options.hideGui) return;
        // The hands come next
        float[] tint = LampLight.tint(level);
        RenderSystem.setShaderColor(tint[0], tint[1], tint[2], 1);
    }

    /** Called once the hands are in the picture. */
    public static void onHandsDrawn() {
        if (!active(Minecraft.getInstance().level)) return;
        RenderSystem.setShaderColor(1, 1, 1, 1);
        Shine.hands();
    }

    static void blur(RenderTarget from, RenderTarget to, float x, float y) {
        SkyShaders.blur.setSampler("Color", from.getColorTextureId());
        SkyShaders.blur.safeGetUniform("Step").set(x, y);
        draw(SkyShaders.blur, to);
    }

    static void draw(ShaderInstance shader, RenderTarget to) {
        if (screen == null) screen = screen();
        to.bindWrite(true);
        screen.bind();
        screen.drawWithShader(new Matrix4f(), new Matrix4f(), shader);
        VertexBuffer.unbind();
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
