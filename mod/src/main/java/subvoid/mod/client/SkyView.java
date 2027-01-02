package subvoid.mod.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import subvoid.mod.sky.Skies;
import subvoid.sim.sky.SkyPart;
import subvoid.sim.sky.SkyWeather;
import subvoid.sim.sky.Sun;

/** Draws the sky of the overworld, and gives fog and light the colors of it. */
public final class SkyView extends DimensionSpecialEffects.OverworldEffects {
    static final SkyView OVERWORLD = new SkyView();
    private static final float BOX = 50;
    /** The wind starts over after this many ticks, before the numbers get too large for a shader. */
    private static final int WIND_TICKS = 2_000_000;
    private static final float BRIGHTER_WITHOUT_SUNLIGHT = 1.3f;
    /** The grey that the game adds to all light, once before the brightness in the options and once after it. */
    private static final float GREY = 0.75f * 0.04f;

    private VertexBuffer box;
    private float[] values = new float[SkyPart.VALUES];
    private double valuesAt = Double.NaN;
    private ClientLevel valuesOf;

    private SkyView() {}

    /** Whether the world around the player has this sky. */
    static boolean active(ClientLevel level) { return level != null && level.effects() == OVERWORLD; }

    /** The sky at this moment, with the rain that is falling. The array is shared and must not be changed. */
    float[] values(ClientLevel level, float partialTick) {
        double now = level.getGameTime() + (double) partialTick;
        if (level == valuesOf && now == valuesAt) return values;
        values = Skies.values(level, partialTick);
        SkyWeather.breakThrough(values, SkyWeather.sunOut(now));
        rain(values, level.getRainLevel(partialTick), level.getThunderLevel(partialTick));
        int fog = SkyPart.AIR.firstNumber();
        values[fog] = Math.min(values[fog] + Mist.amount(partialTick), 1);
        valuesOf = level;
        valuesAt = now;
        return values;
    }

    /** Rain closes the clouds and takes the color out of the light. */
    private static void rain(float[] sky, float rain, float thunder) {
        if (rain <= 0) return;
        float dark = 1 - 0.35f * rain - 0.25f * thunder;
        for (SkyPart part : new SkyPart[] {SkyPart.TOP, SkyPart.MIDDLE, SkyPart.HORIZON, SkyPart.CLOUD_LIGHT, SkyPart.CLOUD_DARK, SkyPart.HIGH_CLOUD, SkyPart.AMBIENT}) {
            int i = part.start();
            float grey = (sky[i] + sky[i + 1] + sky[i + 2]) / 3;
            for (int c = 0; c < 3; c++) sky[i + c] = Mth.lerp(0.6f * rain, sky[i + c], grey) * dark;
        }
        for (SkyPart part : new SkyPart[] {SkyPart.GLOW, SkyPart.SUN}) for (int c = 0; c < 3; c++) sky[part.start() + c] *= 1 - 0.85f * rain;
        for (SkyPart part : new SkyPart[] {SkyPart.NEBULA_CORE, SkyPart.NEBULA_LEFT, SkyPart.NEBULA_RIGHT, SkyPart.AURORA, SkyPart.SUNLIGHT}) sky[part.firstNumber()] *= 1 - 0.9f * rain;
        for (int i = 0; i < 3; i++) sky[SkyPart.LIGHTS.start() + i] *= 1 - 0.9f * rain;
        sky[SkyPart.SUN_FORM.firstNumber() + 1] *= 1 - rain;
        int clouds = SkyPart.CLOUD_LIGHT.firstNumber(), fog = SkyPart.AIR.firstNumber();
        sky[clouds] = Mth.lerp(rain, sky[clouds], Math.max(sky[clouds], 0.9f));
        sky[fog] = Mth.lerp(rain, sky[fog], Math.max(sky[fog], 0.75f));
    }

    static Vector3f sun(ClientLevel level, float partialTick) {
        Sun.Way sun = Skies.sun(level.getTimeOfDay(partialTick));
        return new Vector3f((float) sun.x(), (float) sun.y(), (float) sun.z());
    }

    /** The moon stands across from the sun. */
    static Vector3f moon(ClientLevel level, float partialTick) { return sun(level, partialTick).negate(); }

    @Override
    public boolean renderSky(ClientLevel level, int ticks, float partialTick, Matrix4f modelView, Camera camera, Matrix4f projection, boolean isFoggy, Runnable setupFog) {
        ShaderInstance shader = SkyShaders.sky;
        if (shader == null) return false;
        setupFog.run();
        if (isFoggy || !clearView(camera)) return true;
        SkyShaders.set(shader, values(level, partialTick));
        shader.safeGetUniform("SunDirection").set(sun(level, partialTick));
        shader.safeGetUniform("MoonDirection").set(moon(level, partialTick));
        shader.safeGetUniform("MoonPhase").set(level.getMoonPhase() / 8f);
        shader.safeGetUniform("SunOut").set(SkyWeather.sunOut(level.getGameTime() + (double) partialTick));
        shader.safeGetUniform("Clock").set((level.getGameTime() % WIND_TICKS + partialTick) / 20);
        shader.safeGetUniform("Flash").set(level.getSkyFlashTime() > 0 ? 1f : 0f);
        RenderSystem.setShaderTexture(0, SkyShaders.NOISE);
        RenderSystem.setShaderTexture(1, SkyShaders.MOON);
        RenderSystem.depthMask(false);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        if (WorldLight.active(level) && Mirror.on()) Mirror.drawSky(shader);
        if (box == null) box = box();
        box.bind();
        box.drawWithShader(modelView, projection, shader);
        VertexBuffer.unbind();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        return true;
    }

    /** The clouds are part of the sky. */
    @Override
    public boolean renderClouds(ClientLevel level, int ticks, float partialTick, PoseStack poseStack, double camX, double camY, double camZ, Matrix4f modelView, Matrix4f projection) { return true; }

    /** Light from the sky has the color of the sky. Light from lamps is white here, and gets its color in {@code lamps.glsl}. */
    @Override
    public void adjustLightmapColors(ClientLevel level, float partialTicks, float skyDarken, float blockLightRedFlicker, float skyLight, int pixelX, int pixelY, Vector3f colors) {
        if (WorldLight.active(level)) {
            // The game makes it yellow, by these sums
            float lamp = LightTexture.getBrightness(level.dimensionType(), pixelX) * blockLightRedFlicker;
            colors.add(0, 0.96f * (lamp - lamp * ((lamp * 0.6f + 0.4f) * 0.6f + 0.4f)), 0.96f * (lamp - lamp * (lamp * lamp * 0.6f + 0.4f)));
        }
        // Where no light comes, it is black. A little has to stay, because night vision divides by it
        float grey = GREY * closed(pixelY);
        colors.sub(grey, grey, grey).max(new Vector3f(0.0005f));
        float[] sky = values(level, partialTicks);
        float usual = skyDarken * 0.95f + 0.05f;
        if (level.getSkyFlashTime() > 0) return;
        float reaches = LightTexture.getBrightness(level.dimensionType(), pixelY) * 0.96f;
        float strength = sky[SkyPart.AMBIENT.firstNumber()] * (WorldLight.active(level) ? 1 : BRIGHTER_WITHOUT_SUNLIGHT);
        int i = SkyPart.AMBIENT.start();
        float cool = Mth.lerp(0.35f, skyDarken, 1);
        colors.add(reaches * (sky[i] * strength - cool * usual), reaches * (sky[i + 1] * strength - cool * usual), reaches * (sky[i + 2] * strength - usual));
        colors.max(new Vector3f(0.0005f));
    }

    /** How far a place is from the open sky, from 0 to 1. Nights outside stay as bright as they are. */
    private static float closed(int skyLight) { return 1 - skyLight / 15f; }

    /** Takes away the grey that the game adds after everything else, so that even the highest brightness in the options shows nothing in the dark. */
    public static int darken(int skyLight, int color) {
        if (!active(Minecraft.getInstance().level)) return color;
        float grey = 255 * GREY * closed(skyLight);
        int darker = color & 0xFF000000;
        for (int shift = 0; shift < 24; shift += 8) darker |= Math.round(Math.max((color >> shift & 255) - grey, 0) * 255 / (255 - grey)) << shift;
        return darker;
    }

    /** The color of the haze in some direction. The same sum as {@code clearSky} in {@code sky.glsl}, at the horizon. */
    private static Vector3f haze(float[] sky, Vector3f sun, float x, float z) {
        Vector3f side = new Vector3f(x, 0, z).normalize();
        Vector3f low = new Vector3f(sun.x, Math.max(sun.y, 0) * 1.8f, sun.z).normalize();
        float near = Math.max(side.dot(low), 0), reach = sky[SkyPart.GLOW.firstNumber()];
        float strength = ((float) Math.pow(near, 2 + 30 * (1 - reach)) * 0.6f + (float) Math.pow(near, 60) * 0.25f) * Mth.clampedMap(sun.y, -0.25f, 0.02f, 0, 1);
        int glow = SkyPart.GLOW.start(), horizon = SkyPart.HORIZON.start();
        return new Vector3f(sky[glow], sky[glow + 1], sky[glow + 2]).mul(strength).add(sky[horizon], sky[horizon + 1], sky[horizon + 2]);
    }

    /** Whether nothing covers the eyes, such as water or blindness. */
    static boolean clearView(Camera camera) {
        return camera.getFluidInCamera() == FogType.NONE && !(camera.getEntity() instanceof LivingEntity entity && (entity.hasEffect(MobEffects.BLINDNESS) || entity.hasEffect(MobEffects.DARKNESS)));
    }

    @SubscribeEvent
    static void onFogColor(ViewportEvent.ComputeFogColor event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (!active(level) || !clearView(event.getCamera())) return;
        float partialTick = (float) event.getPartialTick();
        Vector3f look = event.getCamera().getLookVector();
        Vector3f color = haze(OVERWORLD.values(level, partialTick), sun(level, partialTick), look.x, look.z);
        event.setRed(Math.min(color.x, 1));
        event.setGreen(Math.min(color.y, 1));
        event.setBlue(Math.min(color.z, 1));
    }

    @SubscribeEvent
    static void onFog(ViewportEvent.RenderFog event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN || !active(level) || !clearView(event.getCamera())) return;
        float fog = OVERWORLD.values(level, (float) event.getPartialTick())[SkyPart.AIR.firstNumber()], far = event.getFarPlaneDistance();
        if (FarLand.active(level)) {
            // Nothing ends here, so nothing has to be hidden. Without the world light this comes close to its haze
            event.setNearPlaneDistance(WorldLight.active(level) ? FarLand.reach() : 0);
            event.setFarPlaneDistance(FarLand.reach() * (WorldLight.active(level) ? 2 : 1 - 0.95f * Math.min(fog, 1)));
            event.setCanceled(true);
            return;
        }
        // The world light has a better haze of its own, and only needs the edge of the world hidden
        event.setNearPlaneDistance(far * (WorldLight.active(level) ? 0.7f : 0.6f - 0.55f * fog));
        event.setCanceled(true);
    }

    private static VertexBuffer box() {
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        for (int axis = 0; axis < 3; axis++)
            for (int side = -1; side <= 1; side += 2)
                for (int corner = 0; corner < 4; corner++) {
                    float a = corner == 0 || corner == 3 ? -BOX : BOX, b = corner < 2 ? -BOX : BOX, c = side * BOX;
                    builder.addVertex(axis == 0 ? c : a, axis == 1 ? c : axis == 0 ? a : b, axis == 2 ? c : b);
                }
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(builder.buildOrThrow());
        VertexBuffer.unbind();
        return buffer;
    }
}
