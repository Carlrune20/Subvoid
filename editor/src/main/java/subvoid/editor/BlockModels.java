package subvoid.editor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import subvoid.api.Side;
import subvoid.blueprint.BlockRef;
import subvoid.blueprint.Catalog;

/** Reads Minecraft's block state and model files. A block without a usable model is drawn as its shape, in a warning pattern. */
final class BlockModels {
    /** Pixels along each edge of the smallest and the largest texture. */
    private static final int MIN_TEXTURE = 16, MAX_TEXTURE = 256;

    /**
     * @param corners four points, from 0 to 1 within the block
     * @param uv four texture positions, from 0 to 1
     * @param cull the side it lies against. It is hidden if a full block covers that side. May be null
     * @param facing the side it faces most
     */
    record Quad(Vector3f[] corners, float[] uv, int layer, Side cull, Side facing) {}

    private final Assets assets;
    private final Map<BlockRef, List<Quad>> models = new HashMap<>();
    private final Map<String, Integer> layers = new LinkedHashMap<>();
    private final List<BufferedImage> images = new ArrayList<>();
    private final List<Boolean> seeThrough = new ArrayList<>();
    /** Things that could not be read, for the person making the assets. */
    final TreeSet<String> problems = new TreeSet<>();

    BlockModels(Assets assets, Catalog catalog) {
        this.assets = assets;
        BufferedImage warning = new BufferedImage(MIN_TEXTURE, MIN_TEXTURE, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < MIN_TEXTURE * MIN_TEXTURE; i++)
            warning.setRGB(i % MIN_TEXTURE, i / MIN_TEXTURE, i % MIN_TEXTURE / 8 == i / MIN_TEXTURE / 8 ? 0xFFFF00FF : 0xFF000000);
        images.add(warning);
        seeThrough.add(false);
        for (Catalog.BlockType type : catalog.blocks()) for (Catalog.State state : type.states().values()) models.put(state.ref(), load(state));
        for (Catalog.WireType wire : catalog.wires()) layer(wireTexture(wire.id()));
    }

    /** One picture per texture layer. All have the size of the largest, because the graphics card wants them equal. */
    List<BufferedImage> images() {
        int size = images.stream().mapToInt(BufferedImage::getWidth).max().orElse(MIN_TEXTURE);
        return images.stream().map(image -> scaled(image, size)).toList();
    }

    /** Pixels stay sharp when they grow, and are averaged when they shrink. */
    private static BufferedImage scaled(BufferedImage source, int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        if (size < source.getWidth()) g.drawImage(source.getScaledInstance(size, size, Image.SCALE_AREA_AVERAGING), 0, 0, null);
        else g.drawImage(source, 0, 0, size, size, null);
        g.dispose();
        return image;
    }

    List<Quad> quads(BlockRef block) { return models.getOrDefault(block, List.of()); }

    /** Whether any part of this block's textures can be seen through. */
    boolean seeThrough(BlockRef block) { return quads(block).stream().anyMatch(q -> seeThrough.get(q.layer)); }

    /** Whether its model hides everything behind it. Many machines have gaps, even though people cannot walk through them. */
    boolean covers(BlockRef block) {
        return !seeThrough(block) && Arrays.stream(Side.values()).allMatch(side -> quads(block).stream().anyMatch(q -> q.facing == side && wall(q.corners, side)));
    }

    /** Whether a face fills one side of the block. */
    private static boolean wall(Vector3f[] corners, Side side) {
        int across = side.dx != 0 ? 0 : side.dy != 0 ? 1 : 2;
        float edge = side.dx + side.dy + side.dz > 0 ? 1 : 0;
        return Arrays.stream(corners).allMatch(c -> Math.abs(c.get(across) - edge) < 1e-3
                && IntStream.range(0, 3).allMatch(i -> i == across || Math.abs(c.get(i) - Math.round(c.get(i))) < 1e-3));
    }

    int wireLayer(String wire) { return layers.getOrDefault(wireTexture(wire), 0); }

    private static String wireTexture(String wire) { return wire.replace(":", ":block/"); }

    /** Any shape, in the warning pattern. */
    static List<Quad> shape(List<Catalog.Box> boxes) {
        List<Quad> quads = new ArrayList<>();
        for (Catalog.Box b : boxes) {
            Vector3f from = new Vector3f((float) b.x0(), (float) b.y0(), (float) b.z0()), to = new Vector3f((float) b.x1(), (float) b.y1(), (float) b.z1());
            for (Side side : Side.values()) quads.add(new Quad(face(from, to, side), rotated(defaultUv(from, to, side), 0), 0, null, side));
        }
        return quads;
    }

    /** The models of the game itself are not here, so these take their place. */
    private static final Map<String, String> STAND_INS = Map.of(Catalog.WATER, "containment_glass", Catalog.EARTH, "quarry_tile");

    private List<Quad> load(Catalog.State state) {
        String id = state.ref().id();
        try {
            if (STAND_INS.containsKey(id)) {
                JsonObject other = new JsonObject();
                other.addProperty("model", "subvoid:block/" + STAND_INS.get(id));
                return List.copyOf(variant(other));
            }
            JsonObject file = json("blockstates", id);
            if (file == null) throw new IOException("no blockstates file");
            List<Quad> quads = new ArrayList<>();
            boolean found = false;
            if (file.has("variants")) for (Map.Entry<String, JsonElement> variant : file.getAsJsonObject("variants").entrySet()) {
                if (found || !matches(variant.getKey(), state.ref())) continue;
                quads.addAll(variant(variant.getValue()));
                found = true;
            }
            if (file.has("multipart")) for (JsonElement part : file.getAsJsonArray("multipart")) {
                JsonObject object = part.getAsJsonObject();
                if (object.has("when") && !when(object.getAsJsonObject("when"), state.ref())) continue;
                quads.addAll(variant(object.get("apply")));
                found = true;
            }
            if (!found) throw new IOException("no model for " + state.ref());
            // The game draws the rotor by itself, because it turns.
            if (id.equals("subvoid:fan")) {
                JsonObject rotor = new JsonObject();
                rotor.addProperty("model", "subvoid:block/fan_rotor");
                rotor.addProperty("y", 90 * List.of("north", "east", "south", "west").indexOf(state.ref().get("facing")));
                quads.addAll(variant(rotor));
            }
            return List.copyOf(quads);
        } catch (IOException | JsonParseException | IllegalStateException | ClassCastException | NullPointerException | IndexOutOfBoundsException e) {
            problems.add(id + ": " + e.getMessage());
            return shape(state.shape().isEmpty() ? List.of(new Catalog.Box(0.25, 0.25, 0.25, 0.75, 0.75, 0.75)) : state.shape());
        }
    }

    private static boolean matches(String variant, BlockRef block) {
        for (String part : variant.split(",")) {
            if (part.isBlank()) continue;
            String[] pair = part.split("=", 2);
            if (pair.length != 2 || !pair[1].equals(block.get(pair[0]))) return false;
        }
        return true;
    }

    private static boolean when(JsonObject rule, BlockRef block) {
        if (rule.has("OR")) {
            for (JsonElement option : rule.getAsJsonArray("OR")) if (when(option.getAsJsonObject(), block)) return true;
            return false;
        }
        if (rule.has("AND")) {
            for (JsonElement option : rule.getAsJsonArray("AND")) if (!when(option.getAsJsonObject(), block)) return false;
            return true;
        }
        for (Map.Entry<String, JsonElement> entry : rule.entrySet())
            if (!Arrays.asList(entry.getValue().getAsString().split("\\|")).contains(block.get(entry.getKey()))) return false;
        return true;
    }

    /** Where a block picks between several models at random, the first is used. */
    private List<Quad> variant(JsonElement element) throws IOException {
        JsonObject variant = element.isJsonArray() ? element.getAsJsonArray().get(0).getAsJsonObject() : element.getAsJsonObject();
        int x = variant.has("x") ? variant.get("x").getAsInt() / 90 : 0, y = variant.has("y") ? variant.get("y").getAsInt() / 90 : 0;

        JsonArray elements = null;
        Map<String, String> textures = new HashMap<>();
        String name = variant.get("model").getAsString();
        for (int depth = 0; name != null; depth++) {
            JsonObject model = json("models", name);
            if (model == null || depth > 20) throw new IOException("no model " + name);
            if (model.has("textures")) model.getAsJsonObject("textures").entrySet().forEach(t -> textures.putIfAbsent(t.getKey(), t.getValue().getAsString()));
            if (elements == null && model.has("elements")) elements = model.getAsJsonArray("elements");
            name = model.has("parent") ? model.get("parent").getAsString() : null;
        }
        if (elements == null) throw new IOException(variant.get("model").getAsString() + " has no elements");

        List<Quad> quads = new ArrayList<>();
        for (JsonElement e : elements) {
            JsonObject box = e.getAsJsonObject();
            Vector3f from = vector(box.getAsJsonArray("from")).div(16), to = vector(box.getAsJsonArray("to")).div(16);
            Matrix4f turn = turn(box.getAsJsonObject("rotation"));
            for (Map.Entry<String, JsonElement> entry : box.getAsJsonObject("faces").entrySet()) {
                Side side = side(entry.getKey());
                JsonObject face = entry.getValue().getAsJsonObject();
                float[] uv = defaultUv(from, to, side);
                if (face.has("uv")) for (int i = 0; i < 4; i++) uv[i] = face.getAsJsonArray("uv").get(i).getAsFloat() / 16;
                Vector3f[] corners = face(from, to, side);
                for (Vector3f corner : corners) quarters(turn.transformPosition(corner), x, y);
                Side cull = face.has("cullface") ? quarters(side(face.get("cullface").getAsString()), x, y) : null;
                quads.add(new Quad(corners, rotated(uv, face.has("rotation") ? face.get("rotation").getAsInt() / 90 : 0),
                        layer(texture(face.get("texture").getAsString(), textures)), cull, quarters(side, x, y)));
            }
        }
        return quads;
    }

    private static String texture(String name, Map<String, String> textures) {
        for (int i = 0; name != null && name.startsWith("#") && i < 20; i++) name = textures.get(name.substring(1));
        return name == null ? "missing" : name;
    }

    private int layer(String texture) {
        Integer known = layers.get(texture);
        if (known != null) return known;
        int layer = 0;
        try (InputStream in = assets.open("textures", texture, ".png")) {
            BufferedImage source = in == null ? null : ImageIO.read(in);
            if (source == null) problems.add("There is no texture " + texture);
            else {
                // Animated textures stack their frames. The first one is enough for a preview.
                int frame = Math.min(source.getWidth(), source.getHeight());
                if (Integer.bitCount(frame) != 1 || frame > MAX_TEXTURE) problems.add(texture + " is " + frame + " pixels wide. Use 16, 32, 64, 128 or " + MAX_TEXTURE);
                BufferedImage image = scaled(source.getSubimage(0, 0, frame, frame), Math.min(frame, MAX_TEXTURE));
                layer = images.size();
                images.add(image);
                boolean clear = false;
                for (int color : image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth())) clear |= color >>> 24 < 255;
                seeThrough.add(clear);
            }
        } catch (IOException e) {
            problems.add(texture + ": " + e.getMessage());
        }
        layers.put(texture, layer);
        return layer;
    }

    private JsonObject json(String folder, String id) throws IOException {
        try (InputStream in = assets.open(folder, id, ".json")) {
            return in == null ? null : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static Vector3f vector(JsonArray a) { return new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()); }

    private static Side side(String name) { return Side.valueOf(name.toUpperCase(Locale.ROOT)); }

    private static Matrix4f turn(JsonObject rotation) {
        Matrix4f matrix = new Matrix4f();
        if (rotation == null) return matrix;
        Vector3f origin = vector(rotation.getAsJsonArray("origin")).div(16);
        String axis = rotation.get("axis").getAsString();
        Vector3f along = new Vector3f(axis.equals("x") ? 1 : 0, axis.equals("y") ? 1 : 0, axis.equals("z") ? 1 : 0);
        float angle = (float) Math.toRadians(rotation.get("angle").getAsFloat());
        matrix.translate(origin).rotate(angle, along);
        if (rotation.has("rescale") && rotation.get("rescale").getAsBoolean()) {
            float grow = (float) (1 / Math.cos(angle));
            matrix.scale(along.x == 1 ? 1 : grow, along.y == 1 ? 1 : grow, along.z == 1 ? 1 : grow);
        }
        return matrix.translate(origin.negate());
    }

    /** Turns a point the way a block state file does: tipped about x first, then turned about y. */
    private static void quarters(Vector3f p, int x, int y) {
        for (int i = 0; i < x; i++) p.set(p.x, p.z, 1 - p.y);
        for (int i = 0; i < y; i++) p.set(1 - p.z, p.y, p.x);
    }

    private static Side quarters(Side side, int x, int y) {
        for (int i = 0; i < x; i++) side = switch (side) {
            case NORTH -> Side.DOWN;
            case DOWN -> Side.SOUTH;
            case SOUTH -> Side.UP;
            case UP -> Side.NORTH;
            default -> side;
        };
        return side.turned(y);
    }

    /** Corners in Minecraft's order, which starts at the texture's top left and goes down first. */
    private static Vector3f[] face(Vector3f a, Vector3f b, Side side) {
        float[][] c = switch (side) {
            case DOWN -> new float[][] {{a.x, a.y, b.z}, {a.x, a.y, a.z}, {b.x, a.y, a.z}, {b.x, a.y, b.z}};
            case UP -> new float[][] {{a.x, b.y, a.z}, {a.x, b.y, b.z}, {b.x, b.y, b.z}, {b.x, b.y, a.z}};
            case NORTH -> new float[][] {{b.x, b.y, a.z}, {b.x, a.y, a.z}, {a.x, a.y, a.z}, {a.x, b.y, a.z}};
            case SOUTH -> new float[][] {{a.x, b.y, b.z}, {a.x, a.y, b.z}, {b.x, a.y, b.z}, {b.x, b.y, b.z}};
            case WEST -> new float[][] {{a.x, b.y, a.z}, {a.x, a.y, a.z}, {a.x, a.y, b.z}, {a.x, b.y, b.z}};
            case EAST -> new float[][] {{b.x, b.y, b.z}, {b.x, a.y, b.z}, {b.x, a.y, a.z}, {b.x, b.y, a.z}};
        };
        return Arrays.stream(c).map(p -> new Vector3f(p[0], p[1], p[2])).toArray(Vector3f[]::new);
    }

    private static float[] defaultUv(Vector3f a, Vector3f b, Side side) {
        return switch (side) {
            case DOWN -> new float[] {a.x, 1 - b.z, b.x, 1 - a.z};
            case UP -> new float[] {a.x, a.z, b.x, b.z};
            case NORTH -> new float[] {1 - b.x, 1 - b.y, 1 - a.x, 1 - a.y};
            case SOUTH -> new float[] {a.x, 1 - b.y, b.x, 1 - a.y};
            case WEST -> new float[] {a.z, 1 - b.y, b.z, 1 - a.y};
            case EAST -> new float[] {1 - b.z, 1 - b.y, 1 - a.z, 1 - a.y};
        };
    }

    private static float[] rotated(float[] uv, int quarters) {
        float[] out = new float[8];
        for (int i = 0; i < 4; i++) {
            int corner = (i + quarters) % 4;
            out[i * 2] = corner < 2 ? uv[0] : uv[2];
            out[i * 2 + 1] = corner == 0 || corner == 3 ? uv[1] : uv[3];
        }
        return out;
    }
}
