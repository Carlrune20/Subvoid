package subvoid.mod.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/**
 * Reflections. Blocks are drawn once more into a picture that says which way every pixel leans and how it mirrors light. The light on the
 * world goes by it, and at last what is around is mirrored in it: things that are in the picture themselves, or else the sky.
 */
final class Mirror {
    /** The picture uses a place that the game leaves alone, like those of {@link LampLight}. The shaders say the same number. */
    private static final int SURFACE_UNIT = 14;
    private static final int DOME = 384, SECTION = 16;
    /** The numbers of waves start over after this many ticks. */
    private static final int WAVE_TICKS = 72_000;

    private static RenderTarget surface, dome;
    /** The shader that the game draws water and glass with, while ours is in its place. */
    private static ShaderInstance usual;

    private Mirror() {}

    static boolean on() { return WorldLight.REFLECTIONS.get(); }

    /** Whether water has waves and depth instead of its texture. */
    static boolean clearWater() { return on() && WorldLight.CLEAR_WATER.get() && SkyShaders.water != null; }

    /** The game draws water and glass next. It does so with our shader, which leaves out the texture of water. */
    static void beforeWater(Minecraft minecraft, ClientLevel level, Vec3 camera, Matrix4f fromScreen, boolean inFluid, float partialTick) {
        afterWater();
        if (!clearWater() || !Surfaces.ready(minecraft)) return;
        ShaderInstance shader = SkyShaders.water;
        shader.setSampler("Shines", Surfaces.shines());
        shader.setSampler("SolidDepth", Shine.solidDepth());
        shader.safeGetUniform("FromScreen").set(fromScreen);
        shader.safeGetUniform("InFluid").set(inFluid ? 1f : 0f);
        setWaves(shader, level, camera, partialTick);
        usual = GameRenderer.rendertypeTranslucentShader;
        GameRenderer.rendertypeTranslucentShader = shader;
    }

    static void afterWater() {
        if (usual != null) GameRenderer.rendertypeTranslucentShader = usual;
        usual = null;
    }

    /** Gives a shader with {@code waves.glsl} what it needs. */
    static void setWaves(ShaderInstance shader, ClientLevel level, Vec3 camera, float partialTick) {
        shader.safeGetUniform("Eye64").set((float) Mth.positiveModulo(camera.x, 64), (float) Mth.positiveModulo(camera.y, 64), (float) Mth.positiveModulo(camera.z, 64));
        shader.safeGetUniform("Clock").set((level.getGameTime() % WAVE_TICKS + partialTick) / 20);
        shader.safeGetUniform("Rain").set(level.getRainLevel(partialTick));
    }

    /** Draws the whole sky into a small picture, with the numbers that the shader has already. */
    static void drawSky(ShaderInstance sky) {
        dome = Shine.fine(dome, DOME, DOME, false);
        sky.safeGetUniform("DomeSize").set((float) DOME);
        WorldLight.draw(sky, dome);
        sky.safeGetUniform("DomeSize").set(0f);
        smaller(dome);
        Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
    }

    /** Gives a shader with {@code mirror.glsl} the picture of the sky. */
    static void setSky(ShaderInstance shader) { shader.setSampler("Dome", dome == null ? 0 : dome.getColorTextureId()); }

    /** Makes copies of a picture that are smaller and smaller, for blurred reflections. */
    private static void smaller(RenderTarget picture) {
        RenderSystem.bindTexture(picture.getColorTextureId());
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        RenderSystem.bindTexture(0);
    }

    /** Draws what the blocks in view are made of. Returns whether there is such a picture now. */
    static boolean surfaces(Minecraft minecraft, ClientLevel level, Vec3 camera, Matrix4f view, Matrix4f projection, float partialTick) {
        boolean materials = WorldLight.MATERIALS.get();
        if (SkyShaders.material == null || !Surfaces.ready(minecraft)) return false;
        RenderTarget main = minecraft.getMainRenderTarget();
        surface = Shine.fine(surface, main.width, main.height, true);
        surface.setClearColor(0, 0, 0, 0);
        surface.clear(Minecraft.ON_OSX);
        surface.bindWrite(true);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        ShaderInstance shader = SkyShaders.material;
        shader.setSampler("Normals", Surfaces.normals());
        shader.setSampler("Shines", Surfaces.shines());
        shader.setSampler("Behind", main.getDepthTextureId());
        shader.safeGetUniform("Materials").set(materials ? 1f : 0f);
        setWaves(shader, level, camera, partialTick);
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, view, projection, minecraft.getWindow());
        Uniform offset = shader.CHUNK_OFFSET;
        double reach = WorldLight.MATERIAL_DISTANCE.get() + SECTION;
        for (RenderType layer : List.of(RenderType.solid(), RenderType.cutoutMipped(), RenderType.cutout(), RenderType.translucent())) {
            // Without materials only water and glass count, and they are in the last two. What glows shines through the last one in any case
            if (!materials && (layer == RenderType.solid() || layer == RenderType.cutoutMipped() || layer == RenderType.cutout() && !on())) continue;
            shader.safeGetUniform("Clear").set(layer == RenderType.translucent() ? 1f : 0f);
            shader.apply();
            for (RenderSection section : minecraft.levelRenderer.visibleSections) {
                if (section.getCompiled().isEmpty(layer)) continue;
                BlockPos origin = section.getOrigin();
                // Water mirrors the sky however far away it is
                if (layer != RenderType.translucent() && origin.getCenter().add(SECTION / 2.0 - 0.5, SECTION / 2.0 - 0.5, SECTION / 2.0 - 0.5).distanceToSqr(camera) > reach * reach) continue;
                offset.set((float) (origin.getX() - camera.x), (float) (origin.getY() - camera.y), (float) (origin.getZ() - camera.z));
                offset.upload();
                VertexBuffer buffer = section.getBuffer(layer);
                buffer.bind();
                buffer.draw();
            }
        }
        offset.set(0f, 0f, 0f);
        shader.clear();
        VertexBuffer.unbind();
        return true;
    }

    /** Gives a shader with {@code surface.glsl} the picture of {@link #surfaces}, if there is one. */
    static void set(ShaderInstance shader, boolean surfaces) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + SURFACE_UNIT);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, surfaces ? surface.getColorTextureId() : 0);
        GL13.glActiveTexture(GlStateManager._getActiveTexture());
        shader.safeGetUniform("Materials").set(surfaces && WorldLight.MATERIALS.get() ? on() ? 2f : 1f : 0f);
    }

    /** Draws the finished picture once more, with reflections in it. */
    static void draw(RenderTarget from, RenderTarget to) {
        smaller(from);
        ShaderInstance shader = SkyShaders.mirror;
        set(shader, true);
        setSky(shader);
        shader.setSampler("Color", from.getColorTextureId());
        shader.setSampler("Bright", Shine.shown());
        shader.setSampler("SurfaceDepth", surface.getDepthTextureId());
        shader.safeGetUniform("Steps").set((float) WorldLight.REFLECTION_STEPS.get());
        WorldLight.draw(shader, to);
    }
}
