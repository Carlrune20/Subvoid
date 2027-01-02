package subvoid.mod.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Everything that glows by itself is drawn a second time into a picture of its own. That picture says what is bright whatever the light
 * around it does, and its blurred copies are the glow around lamps, screens and crystals.
 */
final class Shine {
    /** Where a corner of a surface keeps its light, and what stands there if the surface glows. */
    static final int LIGHT = 6, OWN_LIGHT = LightTexture.FULL_BRIGHT;
    /** The blurred copies are this much smaller than the screen. */
    private static final int[] SMALLER = {4, 8, 16, 32};

    private static final RenderTarget[] BLURRED = new RenderTarget[SMALLER.length], SPARE = new RenderTarget[SMALLER.length];
    private static final Map<RenderType, RenderType> INTO = new IdentityHashMap<>();
    /** For what the renderers of machines draw into it. All of it waits here, so that the game's own buffers do not change back and forth. */
    static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(RenderType.SMALL_BUFFER_SIZE));
    /** What glows, without the parts of it that are out of sight, and how far away everything is but water and glass. */
    private static RenderTarget shown, solid;
    private static RenderTarget glow;
    /** Whether anything was drawn since it was last cleared. */
    private static boolean used;
    private static boolean collecting;

    /** For models. Only the parts of them that glow are drawn. */
    static final RenderType PARTS = new RenderType("subvoid_glow", DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, RenderType.SMALL_BUFFER_SIZE, false, false, () -> {
        RenderSystem.setShader(() -> SkyShaders.glow);
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        begin();
    }, () -> {
        end();
        RenderSystem.enableCull();
    }) {};

    private Shine() {}

    /** Whether there is a picture to draw into. */
    static boolean active() { return glow != null && WorldLight.active(Minecraft.getInstance().level); }

    /** Whether what is drawn into {@link #BUFFERS} now will be in the picture of the world. People in the inventory would leave their glow in the world otherwise. */
    static boolean collecting() { return collecting && active(); }

    static void forget() { INTO.clear(); }

    /** The same way of drawing, but into the picture of what glows. */
    private static RenderType into(RenderType type) {
        return INTO.computeIfAbsent(type, t -> new RenderType("subvoid_glow_" + t, t.format(), t.mode(), t.bufferSize(), false, t.sortOnUpload(), () -> {
            t.setupRenderState();
            begin();
        }, () -> {
            end();
            t.clearRenderState();
        }) {});
    }

    static MultiBufferSource into(MultiBufferSource buffers) { return type -> buffers.getBuffer(into(type)); }

    private static void begin() {
        glow.bindWrite(false);
        used = true;
    }

    private static void end() { Minecraft.getInstance().getMainRenderTarget().bindWrite(false); }

    static RenderTarget fitted(RenderTarget target, int width, int height, boolean depth) {
        if (target != null && target.width == width && target.height == height) return target;
        if (target != null) target.destroyBuffers();
        RenderTarget fitted = new TextureTarget(width, height, depth, Minecraft.ON_OSX);
        fitted.setFilterMode(GL11.GL_LINEAR);
        return fitted;
    }

    /** The same with finer steps of brightness, because the glow is made much stronger after it is blurred and would show them as squares. */
    static RenderTarget fine(RenderTarget target, int width, int height, boolean depth) {
        RenderTarget fine = fitted(target, width, height, depth);
        if (fine == target) return fine;
        RenderSystem.bindTexture(fine.getColorTextureId());
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, width, height, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (java.nio.ByteBuffer) null);
        RenderSystem.bindTexture(0);
        return fine;
    }

    /** Starts over, for the world, the hands or a screen. */
    static void clear() {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        glow = fitted(glow, main.width, main.height, true);
        glow.setClearColor(0, 0, 0, 0);
        glow.clear(Minecraft.ON_OSX);
        main.bindWrite(true);
        used = false;
    }

    /** The world is about to be drawn. */
    static void collect() {
        clear();
        collecting = true;
    }

    /** Keeps how far away things are before water and glass are drawn in front of them. */
    static void keepDepth(Minecraft minecraft) {
        // Some of the machines may still wait to be drawn
        minecraft.renderBuffers().bufferSource().endLastBatch();
        // So do items, and the game keeps those for later because some are like glass. Light on what is behind a gun would shine through it
        minecraft.renderBuffers().bufferSource().endBatch(Sheets.translucentCullBlockSheet());
        RenderTarget main = minecraft.getMainRenderTarget();
        solid = fitted(solid, main.width, main.height, true);
        // Only pictures of the same kind can be copied
        if (main.isStencilEnabled() && !solid.isStencilEnabled()) solid.enableStencil();
        solid.copyDepthFrom(main);
        main.bindWrite(true);
    }

    /** How far away everything is but water and glass. */
    static int solidDepth() { return (solid == null ? Minecraft.getInstance().getMainRenderTarget() : solid).getDepthTextureId(); }

    /** What glows, without the parts of it that are out of sight. */
    static int shown() { return shown.getColorTextureId(); }

    /** Draws what machines left in {@link #BUFFERS}. */
    static void machines(Matrix4f view) {
        collecting = false;
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix().mul(view);
        RenderSystem.applyModelViewMatrix();
        BUFFERS.endBatch();
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    /** Draws the lamps of blocks, from the same buffers as the blocks themselves. */
    static void blocks(Minecraft minecraft, List<RenderSection> sections, Vec3 camera, Matrix4f view, Matrix4f projection) {
        if (sections.isEmpty()) return;
        PARTS.setupRenderState();
        ShaderInstance shader = SkyShaders.glow;
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, view, projection, minecraft.getWindow());
        shader.apply();
        Uniform offset = shader.CHUNK_OFFSET;
        for (RenderType layer : List.of(RenderType.solid(), RenderType.cutoutMipped(), RenderType.cutout(), RenderType.translucent()))
            for (RenderSection section : sections) {
                if (section.getCompiled().isEmpty(layer)) continue;
                BlockPos origin = section.getOrigin();
                offset.set((float) (origin.getX() - camera.x), (float) (origin.getY() - camera.y), (float) (origin.getZ() - camera.z));
                offset.upload();
                VertexBuffer buffer = section.getBuffer(layer);
                buffer.bind();
                buffer.draw();
            }
        offset.set(0f, 0f, 0f);
        shader.clear();
        VertexBuffer.unbind();
        PARTS.clearRenderState();
    }

    /** Gives a shader the picture of what glows, and the blurred ones. */
    static void set(ShaderInstance shader) {
        shader.setSampler("Bright", shown.getColorTextureId());
        shader.safeGetUniform("Bloom").set(WorldLight.GLOW.get() / 100f);
        for (int i = 0; i < BLURRED.length; i++) shader.setSampler("Halo" + i, BLURRED[i].getColorTextureId());
    }

    /**
     * Blurs what glows. Changes how things are drawn: whoever calls it has to put that back.
     *
     * @param hidden whether things in the main picture can stand in front of it
     * @param haze how thick the air is, from 0 to 1
     * @param fromScreen from the picture to the world, if it is the world, where light comes through water and glass
     */
    static void blur(boolean hidden, float haze, @Nullable Matrix4f fromScreen) {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        for (int i = 0; i < SMALLER.length; i++) {
            BLURRED[i] = fine(BLURRED[i], Math.max(main.width / SMALLER[i], 1), Math.max(main.height / SMALLER[i], 1), false);
            SPARE[i] = fine(SPARE[i], BLURRED[i].width, BLURRED[i].height, false);
        }
        shown = hidden ? fitted(shown, main.width, main.height, false) : glow;
        if (hidden) {
            ShaderInstance veil = SkyShaders.veil;
            veil.setSampler("Glows", glow.getColorTextureId());
            veil.setSampler("GlowsDepth", glow.getDepthTextureId());
            veil.setSampler("Color", main.getColorTextureId());
            veil.setSampler("Depth", main.getDepthTextureId());
            veil.setSampler("SolidDepth", (fromScreen == null || solid == null ? main : solid).getDepthTextureId());
            if (fromScreen != null) veil.safeGetUniform("FromScreen").set(fromScreen);
            WorldLight.draw(veil, shown);
        }
        ShaderInstance gather = SkyShaders.gather;
        gather.setSampler("Bright", shown.getColorTextureId());
        gather.setSampler("BrightDepth", glow.getDepthTextureId());
        gather.safeGetUniform("Hidden").set(hidden ? 1f : 0f);
        gather.safeGetUniform("Haze").set(haze);
        FarLand.set(gather);
        WorldLight.draw(gather, BLURRED[0]);
        for (int i = 0; i < SMALLER.length; i++) {
            if (i > 0) WorldLight.blur(BLURRED[i - 1], BLURRED[i], 0.36f / BLURRED[i - 1].width, 0.36f / BLURRED[i - 1].height);
            for (int spread = 1; spread <= 2; spread++) {
                WorldLight.blur(BLURRED[i], SPARE[i], (float) spread / BLURRED[i].width, 0);
                WorldLight.blur(SPARE[i], BLURRED[i], 0, (float) spread / BLURRED[i].height);
            }
        }
    }

    /** Puts a glow around what was drawn since the last {@link #clear}, on the main picture as it is. */
    private static void halo(boolean hidden) {
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        blur(hidden, 0, null);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        set(SkyShaders.halo);
        WorldLight.draw(SkyShaders.halo, Minecraft.getInstance().getMainRenderTarget());
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
    }

    /** After the hands were drawn. */
    static void hands() {
        if (used) halo(true);
        clear();
    }

    /** Draws something on a screen of the interface that glows. Without this light it is drawn just once. */
    static void onScreen(GuiGraphics g, Runnable drawing) {
        drawing.run();
        g.flush();
        if (!active()) return;
        clear();
        begin();
        drawing.run();
        g.flush();
        end();
        halo(false);
        clear();
    }
}
