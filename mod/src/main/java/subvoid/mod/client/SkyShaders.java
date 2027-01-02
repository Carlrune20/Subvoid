package subvoid.mod.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.lwjgl.opengl.GL30;
import subvoid.mod.Subvoid;
import subvoid.sim.sky.SkyPart;

/** The shaders and pictures of the sky, of the light on the world and of what glows. */
final class SkyShaders {
    static final ResourceLocation NOISE = Subvoid.id("textures/environment/sky_noise.png"), MOON = Subvoid.id("textures/environment/moon.png");
    static ShaderInstance sky, shadow, air, blur, light, glow, gather, halo, material, mirror, water, veil, far, farCopy, torch, hole;

    private SkyShaders() {}

    static void register(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Subvoid.id("sky"), DefaultVertexFormat.POSITION), shader -> sky = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Subvoid.id("shadow"), DefaultVertexFormat.BLOCK), shader -> shadow = shader);
            event.registerShader(screen(event, "air"), shader -> air = shader);
            event.registerShader(screen(event, "blur"), shader -> blur = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Subvoid.id("glow"), DefaultVertexFormat.BLOCK), shader -> glow = shader);
            event.registerShader(screen(event, "gather"), shader -> gather = shader);
            event.registerShader(screen(event, "halo"), shader -> halo = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Subvoid.id("material"), DefaultVertexFormat.BLOCK), shader -> material = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Subvoid.id("water"), DefaultVertexFormat.BLOCK), shader -> water = shader);
            event.registerShader(screen(event, "veil"), shader -> veil = shader);
            event.registerShader(screen(event, "mirror"), shader -> mirror = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Subvoid.id("far"), DefaultVertexFormat.POSITION_COLOR_NORMAL), shader -> far = shader);
            event.registerShader(screen(event, "far_copy"), shader -> farCopy = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Subvoid.id("torch"), DefaultVertexFormat.BLOCK), shader -> torch = shader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Subvoid.id("hole"), DefaultVertexFormat.POSITION_TEX_COLOR), shader -> hole = shader);
            event.registerShader(screen(event, "light"), shader -> light = shader);
        } catch (IOException e) {
            throw new IllegalStateException("The shaders of the sky do not load", e);
        }
    }

    private static ShaderInstance screen(RegisterShadersEvent event, String name) throws IOException {
        VertexFormat format = DefaultVertexFormat.POSITION;
        return new ShaderInstance(event.getResourceProvider(), Subvoid.id(name), format);
    }

    /** Gives a shader every value of a sky that it asks for. */
    static void set(ShaderInstance shader, float[] sky) {
        for (SkyPart part : SkyPart.values()) {
            int i = part.start();
            shader.safeGetUniform(part.uniform).set(sky[i], sky[i + 1], sky[i + 2], sky[i + 3]);
        }
    }

    static void loadPictures() {
        Minecraft.getInstance().getTextureManager().register(NOISE, new Smooth(NOISE));
        Minecraft.getInstance().getTextureManager().register(MOON, new Smooth(MOON));
    }

    /** A picture without visible pixels, which gets smaller copies of itself so that it does not flicker far away. */
    private static final class Smooth extends AbstractTexture {
        private static final int SMALLER = 6;
        private final ResourceLocation file;

        private Smooth(ResourceLocation file) { this.file = file; }

        @Override
        public void load(ResourceManager resources) throws IOException {
            try (InputStream in = resources.open(file); NativeImage image = NativeImage.read(in)) {
                TextureUtil.prepareImage(getId(), SMALLER, image.getWidth(), image.getHeight());
                image.upload(0, 0, 0, 0, 0, image.getWidth(), image.getHeight(), true, false);
                bind();
                GL30.glGenerateMipmap(GL30.GL_TEXTURE_2D);
                setFilter(true, true);
                GL30.glTexParameteri(GL30.GL_TEXTURE_2D, GL30.GL_TEXTURE_WRAP_S, GL30.GL_REPEAT);
                GL30.glTexParameteri(GL30.GL_TEXTURE_2D, GL30.GL_TEXTURE_WRAP_T, GL30.GL_REPEAT);
            }
        }
    }
}
