package subvoid.sim.light;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ReliefTest {
    private static final int GREY = 0xFF808080, LIGHT = 0xFFA0A0A0, NOTHING = 0, SIZE = 8;

    private static int[] plain(int color) {
        int[] pixels = new int[SIZE * SIZE];
        Arrays.fill(pixels, color);
        return pixels;
    }

    private static int across(int normal) { return normal >> 16 & 255; }

    private static int down(int normal) { return normal >> 8 & 255; }

    @Test
    void evenColorIsFlat() { for (int normal : Relief.normals(plain(GREY), SIZE, 1, true)) assertEquals(0xFF8080FF, normal); }

    @Test
    void leansAwayFromBrightPixels() {
        int[] pixels = plain(GREY);
        pixels[3 * SIZE + 3] = LIGHT;
        int[] normals = Relief.normals(pixels, SIZE, 1, true);
        assertTrue(across(normals[3 * SIZE + 2]) < 128, "Left of it, it leans to the left");
        assertTrue(across(normals[3 * SIZE + 4]) > 128);
        assertTrue(down(normals[2 * SIZE + 3]) < 128);
        assertTrue(down(normals[4 * SIZE + 3]) > 128);
        assertEquals(0xFF8080FF, normals[3 * SIZE + 3], "The top itself is level");
    }

    @Test
    void edgesMeetOnlyWhereTheTextureRepeats() {
        int[] pixels = plain(GREY);
        pixels[SIZE - 1] = LIGHT;
        assertTrue(across(Relief.normals(pixels, SIZE, 1, true)[0]) > 128);
        assertEquals(128, across(Relief.normals(pixels, SIZE, 1, false)[0]));
    }

    @Test
    void paintIsFlatterThanSteps() {
        int[] step = plain(GREY), paint = plain(GREY);
        step[SIZE + 1] = 0xFFB4B4B4;
        paint[SIZE + 1] = 0xFFFFC020;
        assertTrue(across(Relief.normals(paint, SIZE, 1, true)[SIZE + 2]) < across(Relief.normals(step, SIZE, 1, true)[SIZE + 2]));
    }

    @Test
    void holesLeaveNoEdge() {
        int[] pixels = plain(GREY);
        pixels[SIZE + 1] = NOTHING;
        for (int normal : Relief.normals(pixels, SIZE, 1, true)) assertEquals(0xFF8080FF, normal);
    }

    @Test
    void wornPixelsShineMore() {
        int[] pixels = plain(GREY);
        pixels[0] = LIGHT;
        int[] shine = Relief.shine(pixels, new Relief.Material(0.6f, 0.5f, 1));
        assertTrue((shine[0] >> 16 & 255) > (shine[1] >> 16 & 255));
        assertEquals(128, shine[0] >> 8 & 255);
        assertThrows(IllegalArgumentException.class, () -> new Relief.Material(1.2f, 0, 1));
    }
}
