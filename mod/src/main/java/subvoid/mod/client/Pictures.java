package subvoid.mod.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import subvoid.mod.Subvoid;
import subvoid.sim.chart.Picture;

/** Draws the pictures behind the letters on screens. Each stays with the graphics card as long as someone looks at it. */
final class Pictures {
    private static final int KEPT = 32;
    private static int made;
    private static final Map<Picture, ResourceLocation> KNOWN = new LinkedHashMap<>(16, 0.75f, true);

    private Pictures() {}

    private static ResourceLocation texture(Picture picture) {
        ResourceLocation known = KNOWN.get(picture);
        if (known != null) return known;
        var textures = Minecraft.getInstance().getTextureManager();
        if (KNOWN.size() >= KEPT) textures.release(KNOWN.remove(KNOWN.keySet().iterator().next()));
        NativeImage image = new NativeImage(picture.wide(), picture.high(), false);
        for (int y = 0; y < picture.high(); y++) for (int x = 0; x < picture.wide(); x++) {
            int color = Picture.color(picture.cells()[y * picture.wide() + x]);
            // The game keeps blue first
            image.setPixelRGBA(x, y, 0xFF000000 | (color & 255) << 16 | color & 0xFF00 | color >> 16 & 255);
        }
        ResourceLocation id = Subvoid.id("picture/" + made++);
        textures.register(id, new DynamicTexture(image));
        KNOWN.put(picture, id);
        return id;
    }

    static void draw(GuiGraphics g, Picture picture, int wide, int high) { g.blit(texture(picture), 0, 0, wide, high, 0, 0, picture.wide(), picture.high(), picture.wide(), picture.high()); }

    /** In the world, where x goes to the right and y down, and z away from whoever looks at it. */
    static void draw(PoseStack pose, MultiBufferSource buffers, Picture picture, float wide, float high) {
        VertexConsumer buffer = buffers.getBuffer(RenderType.textPolygonOffset(texture(picture)));
        corner(buffer, pose, 0, 0, 0, 0);
        corner(buffer, pose, 0, high, 0, 1);
        corner(buffer, pose, wide, high, 1, 1);
        corner(buffer, pose, wide, 0, 1, 0);
    }

    private static void corner(VertexConsumer buffer, PoseStack pose, float x, float y, float u, float v) { buffer.addVertex(pose.last(), x, y, 0).setColor(0xFFFFFFFF).setUv(u, v).setLight(LightTexture.FULL_BRIGHT); }
}
