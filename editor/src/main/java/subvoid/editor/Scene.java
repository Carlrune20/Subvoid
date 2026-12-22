package subvoid.editor;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.joml.Vector3f;
import subvoid.api.BlockKey;
import subvoid.api.Cell;
import subvoid.api.CellBox;
import subvoid.api.Side;
import subvoid.api.Wire;
import subvoid.blueprint.BlockRef;
import subvoid.blueprint.Catalog;
import subvoid.blueprint.Circuit;
import subvoid.blueprint.Site;
import subvoid.blueprint.SiteWire;

/**
 * A site turned into triangles, as it will look once the game runs it: lamps with power are lit. After a change, only the
 * 16-block sections that look different are built again.
 */
final class Scene {
    /** Position, texture position, texture layer, lamp light and shade. */
    static final int FLOATS = 8;
    private static final int SECTION = 16, FULL_LIGHT = 15;
    private static final Side[] SIDES = Side.values();
    /** Same shading by direction as Minecraft: down, up, north, south, west, east. */
    private static final float[] SHADE = {0.5f, 1, 0.8f, 0.8f, 0.6f, 0.6f};

    private final Catalog catalog;
    private final BlockModels models;
    private BlockKey size = new BlockKey(0, 0, 0);
    private BlockRef[] blocks = {};
    private boolean[] full = {};
    private byte[] light = {};
    final Map<BlockKey, Mesh> sections = new HashMap<>();
    Mesh wires = new Mesh();

    Scene(Catalog catalog, BlockModels models) {
        this.catalog = catalog;
        this.models = models;
    }

    /**
     * Brings the triangles up to date.
     *
     * @param top the highest layer to draw
     * @return the sections that changed
     */
    List<BlockKey> update(Site site, int top) {
        BlockRef[] oldBlocks = blocks;
        byte[] oldLight = light;
        boolean resized = !size.equals(site.size());
        size = site.size();
        int count = size.x() * size.y() * size.z();
        blocks = new BlockRef[count];
        full = new boolean[count];
        light = new byte[count];
        Circuit circuit = new Circuit(site, catalog);
        Map<BlockRef, Boolean> covers = new HashMap<>();
        Deque<Integer> queue = new ArrayDeque<>();
        for (int i = 0; i < count; i++) {
            BlockKey at = position(i);
            BlockRef block = site.get(at);
            if (block == null || block.air()) continue;
            if (circuit.running(at) && block.get(BlockRef.ACTIVE) != null) block = block.with(BlockRef.ACTIVE, "true");
            Catalog.State state = catalog.state(block);
            blocks[i] = block;
            full[i] = covers.computeIfAbsent(block, b -> state != null && state.full() && !models.seeThrough(b));
            if (state == null || state.light() == 0) continue;
            light[i] = (byte) state.light();
            queue.add(i);
        }
        spread(queue);
        // Light comes from the whole site, so hiding the upper floors does not darken the rest.
        int hidden = Math.min(top + 1, size.y()) * size.x() * size.z();
        for (int i = Math.max(hidden, 0); i < count; i++) {
            blocks[i] = null;
            full[i] = false;
        }

        if (resized) sections.clear();
        List<BlockKey> changed = IntStream.range(0, sections(size.x()) * sections(size.y()) * sections(size.z()))
                .mapToObj(i -> new BlockKey(i % sections(size.x()), i / sections(size.x()) % sections(size.y()), i / sections(size.x()) / sections(size.y())))
                .filter(s -> resized || differs(s, oldBlocks, oldLight)).toList();
        Map<BlockKey, Mesh> built = new java.util.concurrent.ConcurrentHashMap<>();
        changed.parallelStream().forEach(s -> built.put(s, build(s)));
        sections.putAll(built);

        wires = new Mesh();
        for (SiteWire wire : site.wires()) for (CellBox box : Wire.boxes(wire.path())) addWire(wires, box, models.wireLayer(wire.type()), top);
        return changed;
    }

    /** Lamp light reaching a position, 0 to 15. */
    int light(BlockKey at) { return inside(at.x(), at.y(), at.z()) ? light[index(at.x(), at.y(), at.z())] : 0; }

    private static int sections(int blocks) { return (blocks + SECTION - 1) / SECTION; }

    private int index(int x, int y, int z) { return (y * size.z() + z) * size.x() + x; }

    private BlockKey position(int i) { return new BlockKey(i % size.x(), i / size.x() / size.z(), i / size.x() % size.z()); }

    private boolean inside(int x, int y, int z) { return x >= 0 && y >= 0 && z >= 0 && x < size.x() && y < size.y() && z < size.z(); }

    /** Fills outward from lamps, losing one level per block, like the game does. */
    private void spread(Deque<Integer> queue) {
        while (!queue.isEmpty()) {
            int i = queue.poll();
            BlockKey at = position(i);
            for (Side side : SIDES) {
                BlockKey next = at.next(side);
                if (!inside(next.x(), next.y(), next.z())) continue;
                int n = index(next.x(), next.y(), next.z());
                if (full[n] || light[n] >= light[i] - 1) continue;
                light[n] = (byte) (light[i] - 1);
                queue.add(n);
            }
        }
    }

    /** Whether anything in a section or right next to it looks different. */
    private boolean differs(BlockKey section, BlockRef[] oldBlocks, byte[] oldLight) {
        int x0 = Math.max(section.x() * SECTION - 1, 0), x1 = Math.min((section.x() + 1) * SECTION + 1, size.x());
        for (int y = Math.max(section.y() * SECTION - 1, 0); y < Math.min((section.y() + 1) * SECTION + 1, size.y()); y++)
            for (int z = Math.max(section.z() * SECTION - 1, 0); z < Math.min((section.z() + 1) * SECTION + 1, size.z()); z++) {
                int from = index(x0, y, z), to = from + x1 - x0;
                if (!Arrays.equals(blocks, from, to, oldBlocks, from, to) || !Arrays.equals(light, from, to, oldLight, from, to)) return true;
            }
        return false;
    }

    private Mesh build(BlockKey section) {
        Mesh mesh = new Mesh();
        for (int y = section.y() * SECTION; y < Math.min((section.y() + 1) * SECTION, size.y()); y++)
            for (int z = section.z() * SECTION; z < Math.min((section.z() + 1) * SECTION, size.z()); z++)
                for (int x = section.x() * SECTION; x < Math.min((section.x() + 1) * SECTION, size.x()); x++) {
                    BlockRef block = blocks[index(x, y, z)];
                    if (block == null) continue;
                    Catalog.State state = catalog.state(block);
                    List<BlockModels.Quad> quads = state == null ? BlockModels.shape(List.of(new Catalog.Box(0, 0, 0, 1, 1, 1))) : models.quads(block);
                    boolean glows = state != null && state.light() > 0;
                    for (BlockModels.Quad quad : quads) if (quad.cull() == null || !full(x + quad.cull().dx, y + quad.cull().dy, z + quad.cull().dz)) add(mesh, quad, x, y, z, glows);
                }
        return mesh;
    }

    private boolean full(int x, int y, int z) { return inside(x, y, z) && full[index(x, y, z)]; }

    private void add(Mesh mesh, BlockModels.Quad quad, int x, int y, int z, boolean glows) {
        float[][] corners = new float[4][];
        float[] shades = new float[4];
        Side side = quad.facing();
        for (int i = 0; i < 4; i++) {
            Vector3f p = quad.corners()[i];
            float px = x + p.x, py = y + p.y, pz = z + p.z;
            // Average the four positions that meet at this corner, just in front of the face.
            float glow = 0;
            int open = 0;
            for (int a = -1; a <= 1; a += 2)
                for (int b = -1; b <= 1; b += 2) {
                    float e = 0.01f, dx = side.dx != 0 ? side.dx : a, dy = side.dy != 0 ? side.dy : side.dx != 0 ? a : b, dz = side.dz != 0 ? side.dz : b;
                    int cx = (int) Math.floor(px + dx * e), cy = (int) Math.floor(py + dy * e), cz = (int) Math.floor(pz + dz * e);
                    if (full(cx, cy, cz)) continue;
                    open++;
                    if (inside(cx, cy, cz)) glow += light[index(cx, cy, cz)];
                }
            shades[i] = glows ? 1 : SHADE[side.ordinal()] * (0.4f + 0.15f * open);
            corners[i] = new float[] {px, py, pz, quad.uv()[i * 2], quad.uv()[i * 2 + 1], quad.layer(),
                    glows ? 1 : open == 0 ? 0 : glow / open / FULL_LIGHT, shades[i]};
        }
        // Splitting along the brighter diagonal keeps corner shadows symmetrical.
        int first = shades[0] + shades[2] >= shades[1] + shades[3] ? 0 : 1;
        for (int i : new int[] {0, 1, 2, 0, 2, 3}) mesh.add(corners[(i + first) % 4]);
    }

    /** Draws a run of wire in one piece per block, so each piece takes the light of its own block. */
    private void addWire(Mesh mesh, CellBox box, int layer, int top) {
        for (int x = box.x0(); x < box.x1(); x = after(x))
            for (int y = box.y0(); y < box.y1(); y = after(y))
                for (int z = box.z0(); z < box.z1(); z = after(z)) {
                    BlockKey at = new Cell(x, y, z).block();
                    if (at.y() > top) continue;
                    float lit = (float) light(at) / FULL_LIGHT;
                    addBox(mesh, x, y, z, Math.min(after(x), box.x1()), Math.min(after(y), box.y1()), Math.min(after(z), box.z1()), layer, lit);
                }
    }

    private static int after(int cell) { return (Math.floorDiv(cell, Cell.PER_BLOCK) + 1) * Cell.PER_BLOCK; }

    private static void addBox(Mesh mesh, int x0, int y0, int z0, int x1, int y1, int z1, int layer, float lit) {
        Catalog.Box box = new Catalog.Box((double) x0 / Cell.PER_BLOCK, (double) y0 / Cell.PER_BLOCK, (double) z0 / Cell.PER_BLOCK,
                (double) x1 / Cell.PER_BLOCK, (double) y1 / Cell.PER_BLOCK, (double) z1 / Cell.PER_BLOCK);
        for (BlockModels.Quad quad : BlockModels.shape(List.of(box)))
            for (int i : new int[] {0, 1, 2, 0, 2, 3}) {
                Vector3f p = quad.corners()[i];
                mesh.add(p.x, p.y, p.z, quad.uv()[i * 2], quad.uv()[i * 2 + 1], layer, lit, SHADE[quad.facing().ordinal()]);
            }
    }
}
