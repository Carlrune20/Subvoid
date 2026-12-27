package subvoid.sim.light;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * The color and the strength of the light from lamps in every block around someone. Light spreads the way Minecraft's does: it loses one
 * level from block to block and stops at walls. Where the light of several lamps meets, their colors mix and their light adds up, which
 * it does not in Minecraft.
 *
 * <p>The space is divided into sections of 16 blocks. When someone moves, sections that fall out behind them make room for those ahead,
 * so everything has a fixed place that repeats every {@link #WIDTH} blocks. Only what changed is worked out again.
 */
public final class LightField {
    /** Sections across and from bottom to top. */
    public static final int WIDE = 12, HIGH = 6;
    public static final int SIZE = 16, WIDTH = WIDE * SIZE, HEIGHT = HIGH * SIZE, BLOCKS = SIZE * SIZE * SIZE;
    /** What stops all light, in the lowest bits of a cell. */
    public static final int WALL = 15;
    /** A section without anything in it. */
    public static final short[] EMPTY = new short[BLOCKS];
    /** Levels are lower than this, and so are distances that light travels. */
    private static final int MOST = 15, SPAN = 2 * MOST + 1;

    private static final int[][] SIDES = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    /**
     * Something that shines. Its place counts from the corner of its section.
     *
     * @param strength how bright it is compared to what Minecraft makes of its level, see {@link Lumens#strength}
     */
    public record Lamp(int x, int y, int z, int level, int color, float strength) {
        /** As bright as Minecraft makes it. */
        public Lamp(int x, int y, int z, int level, int color) { this(x, y, z, level, color, 1); }
    }

    private static final class Source {
        final Lamp lamp;
        /** Every block it reaches: its place around the lamp in three times five bits, and then the level there. */
        int[] reached = {};
        boolean stale = true;

        Source(Lamp lamp) { this.lamp = lamp; }
    }

    /** One section, or nothing while {@code cells} is null. */
    private static final class Part {
        final int x, y, z;
        short[] cells;
        byte[] sky;
        List<Source> sources = List.of();
        boolean queued;

        Part(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        boolean is(int x, int y, int z) { return this.x == x && this.y == y && this.z == z; }
    }

    private final Part[] parts = new Part[WIDE * HIGH * WIDE];
    private final ArrayDeque<Part> ready = new ArrayDeque<>();
    private int middleX, middleY, middleZ;

    // Used again for every lamp and section
    private final byte[] levels = new byte[SPAN * SPAN * SPAN];
    private int[] queue = new int[SPAN * SPAN * SPAN];
    private final float[] red = new float[BLOCKS], green = new float[BLOCKS], blue = new float[BLOCKS], bright = new float[BLOCKS];
    private final byte[] highest = new byte[BLOCKS];

    private static int slot(int x, int y, int z) { return (Math.floorMod(y, HIGH) * WIDE + Math.floorMod(z, WIDE)) * WIDE + Math.floorMod(x, WIDE); }

    /** The number of a block in its section. */
    public static int index(int x, int y, int z) { return (y << 4 | z) << 4 | x; }

    /** Forgets everything. */
    public void clear() {
        Arrays.fill(parts, null);
        ready.clear();
    }

    public boolean covers(int x, int y, int z) {
        return x >= middleX - WIDE / 2 && x < middleX + WIDE / 2 && z >= middleZ - WIDE / 2 && z < middleZ + WIDE / 2 && y >= middleY - HIGH / 2 && y < middleY + HIGH / 2;
    }

    /**
     * Puts this section in the middle.
     *
     * @return the sections that are new and have to be looked at, closest first
     */
    public List<int[]> center(int x, int y, int z) {
        if (x == middleX && y == middleY && z == middleZ && parts[slot(x, y, z)] != null) return List.of();
        middleX = x;
        middleY = y;
        middleZ = z;
        List<int[]> fresh = new ArrayList<>();
        for (int dy = -HIGH / 2; dy < HIGH / 2; dy++) for (int dz = -WIDE / 2; dz < WIDE / 2; dz++) for (int dx = -WIDE / 2; dx < WIDE / 2; dx++) {
            int slot = slot(x + dx, y + dy, z + dz);
            if (parts[slot] != null && parts[slot].is(x + dx, y + dy, z + dz)) continue;
            parts[slot] = new Part(x + dx, y + dy, z + dz);
            // Its place still shows what was there before
            enqueue(parts[slot]);
            fresh.add(new int[] {x + dx, y + dy, z + dz});
        }
        fresh.sort(Comparator.comparingInt(at -> Math.abs(at[0] - x) + Math.abs(at[1] - y) + Math.abs(at[2] - z)));
        return fresh;
    }

    private Part part(int x, int y, int z) {
        Part part = parts[slot(x, y, z)];
        return part != null && part.is(x, y, z) ? part : null;
    }

    private void enqueue(Part part) {
        if (part.queued) return;
        part.queued = true;
        ready.add(part);
    }

    /**
     * Says what is in a section.
     *
     * @param cells how much light each block takes, from 0 to {@link #WALL}, and from bit 4 on which of its sides no light passes, in the order of Minecraft's directions
     * @param sky the light from the sky in each block, from 0 to 15
     */
    public void put(int x, int y, int z, short[] cells, byte[] sky, List<Lamp> lamps) {
        Part part = part(x, y, z);
        if (part == null) return;
        boolean walls = !Arrays.equals(cells, part.cells), other = !lamps.equals(part.sources.stream().map(s -> s.lamp).toList());
        if (walls || !Arrays.equals(sky, part.sky)) enqueue(part);
        part.cells = cells;
        part.sky = sky;
        if (other) {
            for (Source gone : part.sources) if (lamps.stream().noneMatch(gone.lamp::equals)) touched(part, gone.lamp);
            List<Source> before = part.sources;
            part.sources = lamps.stream().map(lamp -> before.stream().filter(s -> s.lamp.equals(lamp)).findFirst().orElseGet(() -> recolored(before, lamp))).toList();
            for (Source source : part.sources) if (!before.contains(source)) touched(part, source.lamp);
        }
        if (!walls) return;
        for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            Part near = part(x + dx, y + dy, z + dz);
            if (near == null) continue;
            for (Source source : near.sources) if (reaches(near, source.lamp, part)) {
                source.stale = true;
                touched(near, source.lamp);
            }
        }
    }

    /** A lamp that only changed its color reaches the same blocks as before. */
    private static Source recolored(List<Source> before, Lamp lamp) {
        Source source = new Source(lamp);
        for (Source old : before) if (!old.stale && old.lamp.x == lamp.x && old.lamp.y == lamp.y && old.lamp.z == lamp.z && old.lamp.level == lamp.level) {
            source.reached = old.reached;
            source.stale = false;
        }
        return source;
    }

    private static boolean reaches(Part from, Lamp lamp, Part to) {
        return apart(from.x, lamp.x, to.x) < lamp.level && apart(from.y, lamp.y, to.y) < lamp.level && apart(from.z, lamp.z, to.z) < lamp.level;
    }

    /** Blocks from a lamp to the nearest edge of a section, along one axis. */
    private static int apart(int section, int at, int other) { return other == section ? 0 : other < section ? at + 1 + (section - other - 1) * SIZE : SIZE - at + (other - section - 1) * SIZE; }

    private void touched(Part from, Lamp lamp) {
        for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            Part near = part(from.x + dx, from.y + dy, from.z + dz);
            if (near != null && reaches(from, lamp, near)) enqueue(near);
        }
    }

    /** Whether some section has changed since it was last written. */
    public boolean changed() { return !ready.isEmpty(); }

    /**
     * Writes the next section that changed.
     *
     * @param color for each block the red, green and blue of its light, times its level, and the level, where 255 is level 15
     * @param air for each block the light from the sky, 255 if light can be there at all, how bright all lamps together make it as {@link Lumens#pack} says it, and
     *     nothing. All are 0 in walls
     * @return where in the field it belongs, in sections, or null if it is gone already
     */
    public int[] next(byte[] color, byte[] air) {
        Part part = ready.poll();
        if (part == null) return null;
        part.queued = false;
        if (parts[slot(part.x, part.y, part.z)] != part) return null;
        Arrays.fill(color, (byte) 0);
        Arrays.fill(air, (byte) 0);
        int[] place = {Math.floorMod(part.x, WIDE), Math.floorMod(part.y, HIGH), Math.floorMod(part.z, WIDE)};
        if (part.cells == null) return place;
        boolean lit = false;
        for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            Part near = part(part.x + dx, part.y + dy, part.z + dz);
            if (near == null) continue;
            for (Source source : near.sources) {
                if (!reaches(near, source.lamp, part)) continue;
                if (!lit) for (float[] sum : List.of(red, green, blue, bright)) Arrays.fill(sum, 0);
                if (!lit) Arrays.fill(highest, (byte) 0);
                lit = true;
                add(source, near, dx * SIZE, dy * SIZE, dz * SIZE);
            }
        }
        for (int i = 0; i < BLOCKS; i++) {
            if ((part.cells[i] & WALL) == WALL) continue;
            air[4 * i] = (byte) (part.sky[i] * 17);
            air[4 * i + 1] = (byte) 255;
            if (!lit || highest[i] == 0) continue;
            float level = highest[i] * 17, scale = level / Math.max(red[i], Math.max(green[i], blue[i]));
            color[4 * i] = (byte) Math.round(red[i] * scale);
            color[4 * i + 1] = (byte) Math.round(green[i] * scale);
            color[4 * i + 2] = (byte) Math.round(blue[i] * scale);
            color[4 * i + 3] = (byte) level;
            air[4 * i + 2] = (byte) Lumens.pack(bright[i]);
        }
        return place;
    }

    /** The color of the light in one block as red, green, blue and level, all from 0 to 1, and how bright it is. The colors are not dimmed by the level. */
    public float[] at(int x, int y, int z) {
        float[] sum = new float[5];
        float all = 0;
        for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            Part near = part((x >> 4) + dx, (y >> 4) + dy, (z >> 4) + dz);
            if (near == null) continue;
            for (Source source : near.sources) {
                Lamp lamp = source.lamp;
                int cx = x - near.x * SIZE - lamp.x + MOST, cy = y - near.y * SIZE - lamp.y + MOST, cz = z - near.z * SIZE - lamp.z + MOST;
                if ((cx | cy | cz) < 0 || cx >= SPAN || cy >= SPAN || cz >= SPAN) continue;
                for (int cell : source.reached) {
                    if (cell >> 4 != (cx << 10 | cy << 5 | cz)) continue;
                    int level = cell & 15;
                    for (int i = 0; i < 3; i++) sum[i] += (lamp.color >> 16 - 8 * i & 255) * level * level * lamp.strength;
                    sum[3] = Math.max(sum[3], level / 15f);
                    sum[4] += Lumens.ofLevel(level) * lamp.strength;
                    break;
                }
            }
        }
        for (int i = 0; i < 3; i++) all = Math.max(all, sum[i]);
        for (int i = 0; i < 3; i++) sum[i] = all == 0 ? 1 : sum[i] / all;
        return sum;
    }

    /** Adds the light of one lamp to the sums. Close lamps count much more than far ones. */
    private void add(Source source, Part from, int offX, int offY, int offZ) {
        if (source.stale) spread(source, from);
        Lamp lamp = source.lamp;
        float r = Math.max(lamp.color >> 16 & 255, 1), g = Math.max(lamp.color >> 8 & 255, 1), b = Math.max(lamp.color & 255, 1);
        for (int cell : source.reached) {
            int x = lamp.x + (cell >> 14 & 31) - MOST + offX, y = lamp.y + (cell >> 9 & 31) - MOST + offY, z = lamp.z + (cell >> 4 & 31) - MOST + offZ, level = cell & 15;
            if ((x | y | z) < 0 || x >= SIZE || y >= SIZE || z >= SIZE) continue;
            int i = index(x, y, z);
            float share = level * level * lamp.strength;
            red[i] += r * share;
            green[i] += g * share;
            blue[i] += b * share;
            bright[i] += Lumens.ofLevel(level) * lamp.strength;
            if (level > highest[i]) highest[i] = (byte) level;
        }
    }

    /** What is in a block, by its place from the corner of a section. Places that nobody has looked at yet are walls. */
    private int cell(Part part, int x, int y, int z) {
        Part at = (x | y | z) >= 0 && x < SIZE && y < SIZE && z < SIZE ? part : part(part.x + (x >> 4), part.y + (y >> 4), part.z + (z >> 4));
        return at == null || at.cells == null ? WALL : at.cells[index(x & 15, y & 15, z & 15)];
    }

    private void spread(Source source, Part part) {
        source.stale = false;
        Lamp lamp = source.lamp;
        Arrays.fill(levels, (byte) 0);
        int head = 0, tail = 0, start = (MOST * SPAN + MOST) * SPAN + MOST;
        levels[start] = (byte) lamp.level;
        queue[tail++] = MOST << 10 | MOST << 5 | MOST;
        // One level is lost at every step, or more in something dim, so a block may turn out brighter later and is looked at again
        while (head < tail) {
            int at = queue[head++], x = at >> 10, y = at >> 5 & 31, z = at & 31, level = levels[(y * SPAN + z) * SPAN + x];
            if (level <= 1) continue;
            int here = cell(part, lamp.x + x - MOST, lamp.y + y - MOST, lamp.z + z - MOST);
            for (int side = 0; side < SIDES.length; side++) {
                if ((here >> 4 + side & 1) != 0) continue;
                int nx = x + SIDES[side][0], ny = y + SIDES[side][1], nz = z + SIDES[side][2], n = (ny * SPAN + nz) * SPAN + nx;
                if (levels[n] >= level - 1) continue;
                int there = cell(part, lamp.x + nx - MOST, lamp.y + ny - MOST, lamp.z + nz - MOST), left = level - Math.max(there & WALL, 1);
                if ((there & WALL) == WALL || (there >> 4 + (side ^ 1) & 1) != 0 || left <= levels[n]) continue;
                levels[n] = (byte) left;
                if (tail == queue.length) queue = Arrays.copyOf(queue, 2 * tail);
                queue[tail++] = nx << 10 | ny << 5 | nz;
            }
        }
        int[] reached = new int[tail];
        int count = 0;
        for (int i = 0; i < tail; i++) {
            int at = queue[i], n = ((at >> 5 & 31) * SPAN + (at & 31)) * SPAN + (at >> 10);
            if (levels[n] == 0) continue;
            reached[count++] = at << 4 | levels[n];
            levels[n] = 0;
        }
        source.reached = Arrays.copyOf(reached, count);
    }
}
