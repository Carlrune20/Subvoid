package subvoid.sim.far;

import java.util.Arrays;

/** Turns the cells of a tile into flat sides. Neighbours of the same height and color share one. */
public final class FarMesh {
    /** The way a side looks. */
    public enum Side { DOWN, UP, NORTH, SOUTH, WEST, EAST }

    /** What everything in a tile looks like. A color is red, green and blue, and says in its highest byte whether it is water. */
    public interface Colors {
        int top(int kind);

        int side(int kind);
    }

    /** Takes the finished sides. */
    public interface Sink {
        /**
         * @param a0 where it begins and ends along x, or along z if it looks west or east. Counted in blocks from the corner of the tile
         * @param b0 where it begins and ends along z if it looks up or down, and its heights otherwise
         * @param c where it is along the way it looks
         */
        void quad(Side side, int a0, int a1, int b0, int b1, int c, int color, int light);
    }

    /** How far the sides at the edge of a tile go into the ground, in cells. The tile next to it can be rougher, and there must be no gap between them. */
    private static final int SKIRT = 3;
    /** Under a tree it is darker. */
    private static final double SHADE = 0.72;
    private static final int SIDE = FarTile.SIDE;

    private final FarTile tile;
    private final int cell;
    private final Colors colors;
    private final Sink sink;

    private FarMesh(FarTile tile, int cell, Colors colors, Sink sink) {
        this.tile = tile;
        this.cell = cell;
        this.colors = colors;
        this.sink = sink;
    }

    /** @param cell blocks along the side of a cell */
    public static void build(FarTile tile, int cell, Colors colors, Sink sink) {
        FarMesh mesh = new FarMesh(tile, cell, colors, sink);
        mesh.flat(Side.UP, false);
        mesh.flat(Side.UP, true);
        // From far away nobody sees the bottom of a crown
        if (cell == FarKey.FINEST) mesh.flat(Side.DOWN, true);
        for (Side side : new Side[] {Side.NORTH, Side.SOUTH, Side.WEST, Side.EAST}) for (int line = 0; line < SIDE; line++) mesh.walls(side, line);
    }

    /** Everything about a flat side that has to be the same for two cells to share it. */
    private static long same(int height, int color, int light) { return (height & 0xFFFFL) << 40 | (long) light << 32 | color & 0xFFFFFFFFL; }

    private static final long NOTHING = Long.MIN_VALUE;

    private void flat(Side side, boolean roof) {
        long[] all = new long[SIDE * SIDE];
        boolean any = false;
        for (int x = 0; x < SIDE; x++) for (int z = 0; z < SIDE; z++) {
            int i = FarTile.at(x, z);
            boolean there = tile.known(i) && (!roof || tile.roofed(i));
            any |= there;
            int color = !there ? 0 : colors.top(roof ? tile.roofKind[i] : tile.kind[i]);
            if (there && !roof && tile.roofed(i)) color = shade(color);
            all[x * SIDE + z] = there ? same(!roof ? tile.top[i] : side == Side.UP ? tile.roof[i] : tile.under[i], color, tile.light[i]) : NOTHING;
        }
        if (!any) return;
        for (int x = 0; x < SIDE; x++) for (int z = 0; z < SIDE; z++) {
            long here = all[x * SIDE + z];
            if (here == NOTHING) continue;
            int deep = z + 1, far = x + 1;
            while (deep < SIDE && all[x * SIDE + deep] == here) deep++;
            while (far < SIDE && row(all, far, z, deep, here)) far++;
            for (int i = x; i < far; i++) Arrays.fill(all, i * SIDE + z, i * SIDE + deep, NOTHING);
            sink.quad(side, x * cell, far * cell, z * cell, deep * cell, (short) (here >> 40), (int) here, (int) (here >> 32) & 0xF);
        }
    }

    private static boolean row(long[] all, int x, int from, int to, long same) {
        for (int z = from; z < to; z++) if (all[x * SIDE + z] != same) return false;
        return true;
    }

    private static int shade(int color) { return color & 0xFF000000 | (int) ((color >> 16 & 255) * SHADE) << 16 | (int) ((color >> 8 & 255) * SHADE) << 8 | (int) ((color & 255) * SHADE); }

    private static int mix(int a, int b) { return a & 0xFF000000 | ((a & 0xFEFEFE) >> 1) + ((b & 0xFEFEFE) >> 1); }

    /** All sides that look one way in one line of cells. */
    private void walls(Side side, int line) {
        Run ground = new Run(side, line), below = new Run(side, line), above = new Run(side, line);
        boolean alongX = side == Side.NORTH || side == Side.SOUTH;
        int step = side == Side.NORTH || side == Side.WEST ? -1 : 1;
        boolean edge = line == (step < 0 ? 0 : SIDE - 1);
        for (int along = 0; along < SIDE; along++) {
            int i = alongX ? FarTile.at(along, line) : FarTile.at(line, along), next = alongX ? FarTile.at(along, line + step) : FarTile.at(line + step, along);
            if (!tile.known(i)) {
                ground.end(along);
                below.end(along);
                above.end(along);
                continue;
            }
            int top = tile.top[i], other = tile.known(next) ? tile.top[next] : top, low = edge ? Math.min(top, other) - SKIRT * cell : other;
            // The side of a rough cell stands for many small steps, and shows what lies on them as well
            ground.gentle = cell > FarKey.FINEST && tile.side[i] == tile.kind[i];
            ground.add(along, low, top, tile.side[i], tile.light[i]);
            if (!tile.roofed(i)) {
                below.end(along);
                above.end(along);
                continue;
            }
            int from = Math.max(tile.under[i], tile.known(next) ? other : Short.MIN_VALUE), to = tile.roof[i];
            boolean roofed = tile.known(next) && tile.roofed(next);
            below.add(along, from, roofed ? Math.min(to, tile.under[next]) : to, tile.roofKind[i], tile.light[i]);
            above.add(along, roofed ? Math.max(from, tile.roof[next]) : to, to, tile.roofKind[i], tile.light[i]);
        }
        ground.end(SIDE);
        below.end(SIDE);
        above.end(SIDE);
    }

    /** Cells beside each other whose sides are alike. */
    private final class Run {
        private final Side side;
        private final int at;
        private int start = -1, low, high, kind, light;
        /** Whether the next cell is on a slope and not on a cliff. */
        boolean gentle;
        private boolean gently;

        Run(Side side, int line) {
            this.side = side;
            at = (side == Side.SOUTH || side == Side.EAST ? line + 1 : line) * cell;
        }

        void add(int along, int low, int high, int kind, int light) {
            if (low >= high) {
                end(along);
                return;
            }
            if (start >= 0 && low == this.low && high == this.high && kind == this.kind && light == this.light && gentle == gently) return;
            end(along);
            start = along;
            this.low = low;
            this.high = high;
            this.kind = kind;
            this.light = light;
            gently = gentle;
        }

        private int color(int kind) { return gently ? mix(colors.side(kind), colors.top(kind)) : colors.side(kind); }

        void end(int along) {
            if (start < 0) return;
            if (kind != FarTile.LAYERED || tile.layers.length == 0) sink.quad(side, start * cell, along * cell, low, high, at, color(Math.max(kind, 0)), light);
            else for (int y = low, end; y < high; y = end) {
                int layer = tile.layer(y);
                for (end = y + 1; end < high && tile.layer(end) == layer; ) end++;
                sink.quad(side, start * cell, along * cell, y, end, at, colors.side(layer), light);
            }
            start = -1;
        }
    }
}
