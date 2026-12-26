package subvoid.sim.light;

/**
 * Works out from a painted texture how its surface reflects light: which way every pixel leans, and how smooth and shiny it is.
 * What it writes has the layout that most texture packs use for this, called LabPBR, so that files from such packs fit in its place.
 */
public final class Relief {
    /** Colors that differ a lot are paint on an even surface, such as warning stripes, and not a step in it. */
    private static final float PAINT = 5, STEEPEST = 0.22f, SLOPE = 2.2f;
    private static final float VARIES = 0.55f;

    /**
     * What something is made of.
     *
     * @param smooth 0 is matte and 1 is a mirror
     * @param shine how much light it mirrors when seen from the front: about 0.04 for paint, stone and plastic, 0.5 and more for bare metal
     * @param relief how deep the grooves are, usually 1
     */
    public record Material(float smooth, float shine, float relief) {
        public Material {
            if (!(smooth >= 0 && smooth <= 1 && shine >= 0 && shine <= 0.9f && relief >= 0)) throw new IllegalArgumentException("Smoothness goes from 0 to 1, shine from 0 to 0.9");
        }
    }

    private Relief() {}

    /**
     * Which way each pixel leans, as red to the right and green down, with 128 for straight.
     *
     * @param pixels the texture as 0xAARRGGBB, row by row
     * @param repeats whether its edges meet, because it covers a whole side of a block
     */
    public static int[] normals(int[] pixels, int width, float relief, boolean repeats) {
        int height = pixels.length / width;
        int[] normals = new int[pixels.length];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int here = pixels[y * width + x];
            float across = 0, down = 0;
            if (here >>> 24 > 0) {
                across = step(pixels[y * width + beside(x, -1, width, repeats)], here) + step(here, pixels[y * width + beside(x, 1, width, repeats)]);
                down = step(pixels[beside(y, -1, height, repeats) * width + x], here) + step(here, pixels[beside(y, 1, height, repeats) * width + x]);
            }
            // Bright pixels are high, so the surface leans away from them
            float nx = -across * SLOPE * relief, ny = -down * SLOPE * relief, length = (float) Math.sqrt(nx * nx + ny * ny + 1);
            normals[y * width + x] = 0xFF0000FF | to255(nx / length * 0.5f + 0.5f) << 16 | to255(ny / length * 0.5f + 0.5f) << 8;
        }
        return normals;
    }

    private static int beside(int at, int by, int size, boolean repeats) { return repeats ? Math.floorMod(at + by, size) : Math.clamp(at + by, 0, size - 1); }

    /** How much higher the second pixel is than the first. */
    private static float step(int from, int to) {
        if (from >>> 24 == 0 || to >>> 24 == 0) return 0;
        float difference = brightness(to) - brightness(from), paint = 0;
        for (int shift = 0; shift <= 16; shift += 8) paint = Math.max(paint, Math.abs(channel(to, shift) - channel(from, shift) - difference));
        return Math.clamp(difference, -STEEPEST, STEEPEST) * (float) Math.exp(-PAINT * paint);
    }

    /**
     * How smooth each pixel is, in red, and how shiny, in green. Pixels brighter than the rest are worn edges and scratches, which shine more,
     * and dark ones are grooves and dirt.
     */
    public static int[] shine(int[] pixels, Material material) {
        float sum = 0;
        int count = 0;
        for (int pixel : pixels) if (pixel >>> 24 > 0) {
            sum += brightness(pixel);
            count++;
        }
        float usual = count == 0 ? 0 : sum / count;
        int[] shine = new int[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            float more = Math.clamp((brightness(pixels[i]) - usual) * VARIES, -0.15f, 0.12f) * Math.min(material.smooth * 2, 1);
            shine[i] = 0xFF000000 | to255(material.smooth + more) << 16 | to255(material.shine) << 8;
        }
        return shine;
    }

    static float brightness(int pixel) { return 0.299f * channel(pixel, 16) + 0.587f * channel(pixel, 8) + 0.114f * channel(pixel, 0); }

    private static float channel(int pixel, int shift) { return (pixel >> shift & 255) / 255f; }

    private static int to255(float value) { return Math.round(Math.clamp(value, 0, 1) * 255); }
}
