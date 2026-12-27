package subvoid.mod.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FastColor;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.registries.datamaps.DataMapsUpdatedEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;
import subvoid.api.MaterialProfile;
import subvoid.mod.Subvoid;
import subvoid.mod.content.CellBank;
import subvoid.mod.content.Materials;
import subvoid.mod.content.PowerCell;
import subvoid.sim.light.Relief;
import subvoid.sim.light.Relief.Material;

/**
 * Two pictures with the same places as the game's picture of all block textures: which way every pixel leans, and how it mirrors light.
 * Both are worked out from the textures when a world opens, so they fit any texture pack. A pack can also bring its own, next to a
 * texture and with {@code _n} and {@code _s} behind its name, in the usual layout called LabPBR.
 */
final class Surfaces {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ResourceLocation LIST = Subvoid.id("materials.json");
    /** What stands in blue for each kind of thing. The shader says the same numbers. */
    private static final int WATER = 128, GLASS = 255;
    /** How smooth flowing water is, which tells it from still water and from water behind glass. */
    private static final float FLOWS = 0.9f;
    private static final int OPAQUE = 250;
    /** Larger textures are sheets with many sides on them, whose edges do not meet. */
    private static final int WHOLE_SIDE = 32;
    private static final Material PLAIN = new Material(0.15f, 0.04f, 1);

    private record Rule(Pattern names, Material material, boolean glass) {}

    private static int normals, shines;
    private static boolean ready;

    private Surfaces() {}

    static void forget() { ready = false; }

    static int normals() { return normals; }

    static int shines() { return shines; }

    /** The server said what blocks are made of. */
    @SubscribeEvent
    static void onMaterials(DataMapsUpdatedEvent event) { event.ifRegistry(Registries.BLOCK, blocks -> forget()); }

    static boolean ready(Minecraft minecraft) {
        if (ready) return true;
        ready = true;
        long start = System.nanoTime();
        TextureAtlas atlas = minecraft.getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
        RenderSystem.bindTexture(atlas.getId());
        int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH), height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        int smaller = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL);
        List<Rule> rules = rules(minecraft.getResourceManager());
        Map<ResourceLocation, Material> profiles = profiles(minecraft);
        int count = 0;
        try (NativeImage leaning = new NativeImage(width, height, false); NativeImage shining = new NativeImage(width, height, false)) {
            leaning.fillRect(0, 0, width, height, FastColor.ABGR32.color(255, 255, 128, 128));
            shining.fillRect(0, 0, width, height, FastColor.ABGR32.color(255, 0, 10, 0));
            for (TextureAtlasSprite sprite : atlas.getTextures().values()) {
                write(minecraft.getResourceManager(), sprite, rules, profiles, leaning, shining);
                count++;
            }
            normals = upload(normals, leaning, smaller);
            shines = upload(shines, shining, smaller);
        }
        RenderSystem.bindTexture(0);
        LOG.info("Worked out the surfaces of {} textures in {} ms", count, (System.nanoTime() - start) / 1_000_000);
        return true;
    }

    private static void write(ResourceManager files, TextureAtlasSprite sprite, List<Rule> rules, Map<ResourceLocation, Material> profiles, NativeImage leaning, NativeImage shining) {
        SpriteContents contents = sprite.contents();
        int width = contents.width(), height = contents.height();
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) pixels[y * width + x] = FastColor.ABGR32.fromArgb32(contents.getOriginalImage().getPixelRGBA(x, y));
        ResourceLocation name = contents.name();
        String text = name.toString();
        boolean water = name.getPath().startsWith("block/water_") && name.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE);
        Rule rule = rules.stream().filter(r -> r.names.matcher(text).matches()).findFirst().orElse(null);
        Material material = water ? new Material(name.getPath().equals("block/water_flow") ? FLOWS : 1, 0.05f, 0) : rule != null ? rule.material : profiles.getOrDefault(name, PLAIN);
        boolean glass = !water && rule != null && rule.glass;
        int[] normal = file(files, name, "_n", width, height), shine = file(files, name, "_s", width, height);
        if (normal == null) normal = Relief.normals(pixels, width, glass ? 0 : material.relief(), width == height && width <= WHOLE_SIDE);
        if (shine == null) shine = Relief.shine(pixels, material);
        // Water is the same everywhere, whatever its texture looks like
        if (water) Arrays.fill(shine, Math.round(material.smooth() * 255) << 16 | Math.round(material.shine() * 255) << 8);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int i = y * width + x, alpha = pixels[i] >>> 24;
            // Anything that lets some light through counts as glass, such as the dome of a beacon
            int kind = water ? WATER : alpha < OPAQUE && (glass || alpha > 0) ? GLASS : 0;
            leaning.setPixelRGBA(sprite.getX() + x, sprite.getY() + y, FastColor.ABGR32.fromArgb32(normal[i] | 0xFF000000));
            shining.setPixelRGBA(sprite.getX() + x, sprite.getY() + y, FastColor.ABGR32.fromArgb32(0xFF000000 | shine[i] & 0xFFFF00 | kind));
        }
    }

    /** A picture that a texture pack brings for this, in the size of the texture. */
    private static int[] file(ResourceManager files, ResourceLocation name, String kind, int width, int height) {
        var file = files.getResource(name.withPath(path -> "textures/" + path + kind + ".png"));
        if (file.isEmpty()) return null;
        try (InputStream in = file.get().open(); NativeImage image = NativeImage.read(in)) {
            // Moving textures have their pictures below each other, and the first one stands for all
            int size = image.getWidth(), high = Math.min(size * height / width, image.getHeight());
            int[] pixels = new int[width * height];
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) pixels[y * width + x] = FastColor.ABGR32.fromArgb32(image.getPixelRGBA(x * size / width, y * high / height));
            return pixels;
        } catch (IOException e) {
            LOG.warn("{}{} does not load", name, kind, e);
            return null;
        }
    }

    private static int upload(int id, NativeImage image, int smaller) {
        if (id == 0) id = TextureUtil.generateTextureId();
        TextureUtil.prepareImage(id, smaller, image.getWidth(), image.getHeight());
        image.upload(0, 0, 0, 0, 0, image.getWidth(), image.getHeight(), smaller > 0, false);
        RenderSystem.bindTexture(id);
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, smaller > 0 ? GL11.GL_NEAREST_MIPMAP_LINEAR : GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        return id;
    }

    /** What textures are made of by their names. The first line that fits counts. */
    private static List<Rule> rules(ResourceManager files) {
        List<Rule> rules = new ArrayList<>();
        // A pack on top of others comes last in the list, and its lines come first
        for (var file : files.getResourceStack(LIST).reversed()) try (var in = file.openAsReader()) {
            for (var line : JsonParser.parseReader(in).getAsJsonArray()) {
                JsonObject rule = line.getAsJsonObject();
                Material material = new Material(GsonHelper.getAsFloat(rule, "smooth"), GsonHelper.getAsFloat(rule, "shine", 0.04f), GsonHelper.getAsFloat(rule, "relief", 1));
                List<String> names = new ArrayList<>();
                for (var name : GsonHelper.getAsJsonArray(rule, "textures")) names.add((name.getAsString().contains(":") ? "" : ".*:block/") + name.getAsString().replace("*", ".*"));
                rules.add(new Rule(Pattern.compile(String.join("|", names)), material, GsonHelper.getAsBoolean(rule, "glass", false)));
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("The list of materials from {} does not load", file.sourcePackId(), e);
        }
        return rules;
    }

    /** What textures are made of by the profiles of the blocks that use them. */
    private static Map<ResourceLocation, Material> profiles(Minecraft minecraft) {
        Map<ResourceLocation, Material> profiles = new HashMap<>();
        ModelData data = ModelData.of(CellBank.SHOWN, PowerCell.Shown.EVERYTHING);
        RandomSource random = RandomSource.create(0);
        for (Block block : BuiltInRegistries.BLOCK) {
            MaterialProfile profile = Materials.of(block);
            if (profile == null) continue;
            // Painted steel mirrors less than bare steel, and most of ours is painted
            Material material = new Material(1 - profile.roughness(), Math.clamp(profile.reflectivity() * 0.6f, 0.04f, 0.9f), 1);
            Set<BakedModel> seen = new HashSet<>();
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                BakedModel model = minecraft.getBlockRenderer().getBlockModel(state);
                if (!seen.add(model)) continue;
                for (int side = 0; side <= 6; side++)
                    for (var quad : model.getQuads(state, side == 6 ? null : Direction.from3DDataValue(side), random, data, null)) profiles.putIfAbsent(quad.getSprite().contents().name(), material);
            }
        }
        return profiles;
    }
}
