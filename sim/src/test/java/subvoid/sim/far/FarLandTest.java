package subvoid.sim.far;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import subvoid.sim.far.FarMesh.Side;

class FarLandTest {
    private record Quad(Side side, int a0, int a1, int b0, int b1, int c, int color) {}

    private static final FarMesh.Colors COLORS = new FarMesh.Colors() {
        @Override public int top(int kind) { return 100 + kind; }

        @Override public int side(int kind) { return 200 + kind; }
    };

    private static FarTile flat(int height) {
        FarTile tile = new FarTile();
        java.util.Arrays.fill(tile.top, (short) height);
        return tile;
    }

    private static List<Quad> mesh(FarTile tile) {
        List<Quad> quads = new ArrayList<>();
        FarMesh.build(tile, 2, COLORS, (side, a0, a1, b0, b1, c, color, light) -> quads.add(new Quad(side, a0, a1, b0, b1, c, color)));
        return quads;
    }

    /** Leaves out the sides that go into the ground at the edge. */
    private static List<Quad> inside(FarTile tile) { return mesh(tile).stream().filter(quad -> quad.side == Side.UP || quad.side == Side.DOWN || quad.c > 0 && quad.c < 128).toList(); }

    @Test
    void flatGroundIsOneSide() { assertEquals(List.of(new Quad(Side.UP, 0, 128, 0, 128, 10, 100)), inside(flat(10))); }

    @Test
    void edgesGoIntoTheGround() { assertEquals(4, mesh(flat(10)).stream().filter(quad -> quad.side != Side.UP && quad.b0 == 4 && quad.b1 == 10).count()); }

    @Test
    void towerHasFourSidesAndTop() {
        FarTile tile = flat(10);
        int i = FarTile.at(5, 7);
        tile.top[i] = 30;
        tile.kind[i] = tile.side[i] = 1;
        List<Quad> quads = inside(tile);
        assertTrue(quads.containsAll(List.of(new Quad(Side.UP, 10, 12, 14, 16, 30, 101), new Quad(Side.WEST, 14, 16, 10, 30, 10, 201), new Quad(Side.EAST, 14, 16, 10, 30, 12, 201), new Quad(Side.NORTH, 10, 12, 10, 30, 14, 201), new Quad(Side.SOUTH, 10, 12, 10, 30, 16, 201))), quads::toString);
        assertEquals(64 * 64 * 4, quads.stream().filter(quad -> quad.side == Side.UP).mapToInt(quad -> (quad.a1 - quad.a0) * (quad.b1 - quad.b0)).sum());
    }

    @Test
    void neighborsShareTheSidesOfCrowns() {
        FarTile tile = flat(10);
        for (int z = 7; z < 9; z++) {
            int i = FarTile.at(5, z);
            tile.roof[i] = 20;
            tile.under[i] = 14;
            tile.roofKind[i] = 2;
        }
        List<Quad> quads = inside(tile);
        assertTrue(quads.contains(new Quad(Side.WEST, 14, 18, 14, 20, 10, 202)), quads::toString);
        assertTrue(quads.contains(new Quad(Side.DOWN, 10, 12, 14, 18, 14, 102)), quads::toString);
        // None between the two
        assertEquals(1, quads.stream().filter(quad -> quad.side == Side.SOUTH).count());
    }

    @Test
    void cliffsShowTheirLayers() {
        FarTile tile = flat(10);
        tile.layers = new short[] {3, 3, 3, 4, 4, 5};
        tile.lowest = 10;
        int i = FarTile.at(5, 7);
        tile.top[i] = 18;
        tile.side[i] = FarTile.LAYERED;
        assertEquals(List.of(new Quad(Side.WEST, 14, 16, 10, 13, 10, 203), new Quad(Side.WEST, 14, 16, 13, 15, 10, 204), new Quad(Side.WEST, 14, 16, 15, 18, 10, 205)), inside(tile).stream().filter(quad -> quad.side == Side.WEST).toList());
    }

    @Test
    void unknownCellsAreEmpty() {
        assertEquals(List.of(), mesh(new FarTile()));
        FarTile half = new FarTile();
        for (int x = 0; x < 32; x++) for (int z = 0; z < 64; z++) half.top[FarTile.at(x, z)] = 5;
        assertEquals(1, mesh(half).stream().filter(quad -> quad.side == Side.UP).count());
    }

    @Test
    void tilesComeBackAsTheyWere() throws IOException {
        Random random = new Random(1);
        FarTile tile = new FarTile();
        for (int i = 0; i < FarTile.CELLS; i++) {
            if (random.nextInt(9) == 0) continue;
            tile.top[i] = (short) (random.nextInt(448) - 128);
            tile.kind[i] = (short) random.nextInt(300);
            tile.side[i] = random.nextBoolean() ? FarTile.LAYERED : (short) random.nextInt(300);
            tile.light[i] = (byte) random.nextInt(16);
            if (random.nextBoolean()) tile.roof[i] = (short) (tile.top[i] + 9);
        }
        tile.layers = new short[] {1, 2, 300};
        tile.lowest = -128;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        tile.write(new DataOutputStream(out));
        FarTile back = FarTile.read(new DataInputStream(new ByteArrayInputStream(out.toByteArray())));
        assertArrayEquals(tile.top, back.top);
        assertArrayEquals(tile.kind, back.kind);
        assertArrayEquals(tile.side, back.side);
        assertArrayEquals(tile.roof, back.roof);
        assertArrayEquals(tile.light, back.light);
        assertArrayEquals(tile.layers, back.layers);
        assertEquals(tile.lowest, back.lowest);
    }

    /** Which places around the camera are covered, and how often. */
    private static void covered(FarView view, Set<FarKey> there) {
        List<FarKey> drawn = new ArrayList<>();
        view.drawn(there::contains, drawn::add);
        for (int x = -3900; x < 3900; x += 130) for (int z = -3900; z < 3900; z += 130) {
            if (Math.hypot(x, z) > 3900) continue;
            double blockX = view.blockX() + x, blockZ = view.blockZ() + z;
            assertEquals(1, drawn.stream().filter(key -> key.away(blockX, blockZ) == 0).count(), () -> "at " + blockX + " " + blockZ);
        }
    }

    @Test
    void everythingInReachIsDrawnOnce() {
        FarView view = new FarView(1234.5, -777.25, 4096, 128);
        List<FarKey> wanted = new ArrayList<>();
        view.wanted(wanted::add);
        assertEquals(wanted.size(), new HashSet<>(wanted).size());
        assertTrue(wanted.size() < 600, () -> wanted.size() + " squares");
        covered(view, new HashSet<>(wanted));
        // While they arrive, rough ones stand in for the others
        for (int some : new int[] {30, 100, 200, 300}) covered(view, new HashSet<>(wanted.subList(0, Math.min(some, wanted.size()))));
    }

    @Test
    void closeLandIsFiner() {
        FarView view = new FarView(0, 0, 4096, 128);
        List<FarKey> wanted = new ArrayList<>(), drawn = new ArrayList<>();
        view.wanted(wanted::add);
        view.drawn(wanted::contains, drawn::add);
        for (FarKey key : drawn) if (key.level() > 0) assertTrue(key.away(0, 0) >= 64 * key.cell(), key::toString);
        assertFalse(drawn.stream().filter(key -> key.level() == 0).toList().isEmpty());
    }

    @Test
    void squaresFitIntoEachOther() {
        FarKey key = FarKey.of(3, -5000, 7000);
        assertEquals(0, key.away(-5000, 7000));
        for (int i = 0; i < 4; i++) assertEquals(key, key.child(i).parent());
    }
}
