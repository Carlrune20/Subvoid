package subvoid.sim.light;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class LightFieldTest {
    private static final int GREEN = 0x00FF00, RED = 0xFF0000;
    private static final byte[] DARK = new byte[LightField.BLOCKS];
    private final LightField field = new LightField();
    private final byte[] color = new byte[4 * LightField.BLOCKS], air = new byte[4 * LightField.BLOCKS];
    /** The colors of the whole field, as the game keeps them. */
    private final byte[][] kept = new byte[LightField.WIDE * LightField.HIGH * LightField.WIDE][];

    private void open() { for (int[] at : field.center(0, 0, 0)) field.put(at[0], at[1], at[2], LightField.EMPTY, DARK, List.of()); }

    private int update() {
        int count = 0;
        while (field.changed()) {
            int[] at = field.next(color, air);
            if (at == null) continue;
            kept[(at[1] * LightField.WIDE + at[2]) * LightField.WIDE + at[0]] = color.clone();
            count++;
        }
        return count;
    }

    /** Red, green, blue and level of a block. */
    private int[] at(int x, int y, int z) {
        byte[] section = kept[(Math.floorMod(y >> 4, LightField.HIGH) * LightField.WIDE + Math.floorMod(z >> 4, LightField.WIDE)) * LightField.WIDE + Math.floorMod(x >> 4, LightField.WIDE)];
        int i = 4 * LightField.index(x & 15, y & 15, z & 15);
        return new int[] {section[i] & 255, section[i + 1] & 255, section[i + 2] & 255, (section[i + 3] & 255) / 17};
    }

    private static LightField.Lamp lamp(int x, int y, int z, int level, int color) { return new LightField.Lamp(x, y, z, level, color); }

    @Test
    void losesOneLevelPerBlockAndCrossesSections() {
        open();
        field.put(0, 0, 0, LightField.EMPTY, DARK, List.of(lamp(8, 8, 8, 14, GREEN)));
        update();
        assertEquals(14, at(8, 8, 8)[3]);
        assertEquals(4, at(18, 8, 8)[3]);
        assertEquals(1, at(-5, 8, 8)[3]);
        assertEquals(0, at(-6, 8, 8)[3]);
        assertEquals(4, at(12, 4, 6)[3]);
        assertTrue(at(18, 8, 8)[1] > 50 && at(18, 8, 8)[0] < 5);
    }

    @Test
    void stopsAtWalls() {
        open();
        short[] wall = new short[LightField.BLOCKS];
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) wall[LightField.index(10, y, z)] = LightField.WALL;
        // With a door in it
        wall[LightField.index(10, 0, 8)] = 0;
        field.put(0, 0, 0, wall, DARK, List.of(lamp(8, 0, 8, 10, GREEN)));
        update();
        assertEquals(0, at(10, 3, 8)[3]);
        assertEquals(8, at(10, 0, 8)[3]);
        assertEquals(7, at(11, 0, 8)[3]);
        assertEquals(5, at(11, 2, 8)[3]);
        // The door closes, and light can only go around the ends of the wall
        wall = wall.clone();
        wall[LightField.index(10, 0, 8)] = LightField.WALL;
        field.put(0, 0, 0, wall, DARK, List.of(lamp(8, 0, 8, 10, GREEN)));
        update();
        assertEquals(5, at(11, 0, 8)[3]);
    }

    @Test
    void stopsAtTheSolidSideOfASlab() {
        open();
        short[] slabs = new short[LightField.BLOCKS];
        // No light passes the bottom of these
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) slabs[LightField.index(x, 5, z)] = 1 << 4;
        field.put(0, 0, 0, slabs, DARK, List.of(lamp(8, 6, 8, 6, RED)));
        update();
        assertEquals(5, at(8, 5, 8)[3]);
        assertEquals(0, at(8, 4, 8)[3]);
    }

    @Test
    void mixesColors() {
        open();
        field.put(0, 0, 0, LightField.EMPTY, DARK, List.of(lamp(4, 8, 8, 10, GREEN), lamp(10, 8, 8, 10, RED)));
        update();
        int[] between = at(7, 8, 8);
        assertEquals(between[0], between[1], 2);
        assertTrue(at(4, 8, 8)[1] > 4 * at(4, 8, 8)[0] && at(10, 8, 8)[0] > 4 * at(10, 8, 8)[1]);
    }

    @Test
    void changesOnlyWhatALampReaches() {
        open();
        update();
        field.put(0, 0, 0, LightField.EMPTY, DARK, List.of(lamp(8, 8, 8, 6, GREEN)));
        assertEquals(1, update());
        field.put(0, 0, 0, LightField.EMPTY, DARK, List.of(lamp(8, 8, 8, 6, RED)));
        assertEquals(1, update());
        assertArrayEquals(new int[] {102, 0, 0, 6}, new int[] {at(8, 8, 8)[0], at(8, 8, 8)[1], at(8, 8, 8)[2], at(8, 8, 8)[3]});
        field.put(0, 0, 0, LightField.EMPTY, DARK, List.of(lamp(8, 8, 8, 6, RED)));
        assertEquals(0, update());
        field.put(0, 0, 0, LightField.EMPTY, DARK, List.of());
        assertEquals(1, update());
        assertEquals(0, at(8, 8, 8)[3]);
    }

    @Test
    void movesAlong() {
        open();
        field.put(0, 0, 0, LightField.EMPTY, DARK, List.of(lamp(8, 8, 8, 10, GREEN)));
        update();
        List<int[]> fresh = field.center(1, 0, 0);
        assertEquals(LightField.HIGH * LightField.WIDE, fresh.size());
        assertEquals(6, fresh.getFirst()[0]);
        update();
        assertEquals(10, at(8, 8, 8)[3]);
        assertEquals(0, at(6 * 16 + 8, 8, 8)[3]);
    }

    @Test
    void addsTheLightOfAllLamps() {
        open();
        field.put(0, 0, 0, LightField.EMPTY, DARK, List.of(lamp(4, 8, 8, 12, RED)));
        update();
        // A single usual lamp is as bright as its level
        float one = field.at(7, 8, 8)[4];
        assertEquals(Lumens.ofLevel(9), one, 1e-6);
        field.put(0, 0, 0, LightField.EMPTY, DARK, List.of(lamp(4, 8, 8, 12, RED), lamp(10, 8, 8, 12, RED)));
        update();
        assertEquals(2 * one, field.at(7, 8, 8)[4], 1e-6);
        assertEquals(9, at(7, 8, 8)[3]);
        field.put(0, 0, 0, LightField.EMPTY, DARK, List.of(new LightField.Lamp(4, 8, 8, 12, RED, 3)));
        update();
        assertEquals(3 * one, field.at(7, 8, 8)[4], 1e-6);
    }

    @Test
    void lumensMatchTheLevelsOfMinecraft() {
        for (int level = 1; level <= 15; level++) {
            assertEquals(1, Lumens.strength(Lumens.usual(level), level), 1e-6);
            assertEquals(level / 15f, Lumens.even(Lumens.ofLevel(level)), 1e-6);
        }
        assertEquals(255, Lumens.pack(10_000));
        assertEquals(0, Lumens.pack(0));
    }
}
