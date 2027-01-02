package subvoid.sim.chart;

import java.util.Arrays;

/**
 * A picture on the screen of a computer, as small colored squares behind its letters. It is stretched over the whole screen.
 *
 * @param cells row by row from the top left: the number of a {@link Ground} in the upper four bits, and how bright it is in the others
 */
public record Picture(int wide, int high, byte[] cells) {
    /** No screen has a larger one. */
    public static final int LARGEST = 1 << 16;
    /** The brightness at which a ground has its own color. The brightest is {@code 15}. */
    public static final int EVEN = 9;

    public Picture {
        if (wide < 1 || high < 1 || wide * high > LARGEST || cells.length != wide * high) throw new IllegalArgumentException(wide + " by " + high + " with " + cells.length);
    }

    /** @param bright from 0 to 15, and what is beyond that is cut off */
    public static byte cell(Ground ground, int bright) { return (byte) (ground.ordinal() << 4 | Math.clamp(bright, 0, 15)); }

    public static Ground ground(byte cell) { return Ground.ALL[cell >> 4 & 15]; }

    /** The color of a square, as red, green and blue. */
    public static int color(byte cell) {
        int rgb = ground(cell).rgb;
        double bright = (cell & 15) / (double) EVEN;
        return part(rgb >> 16 & 255, bright) << 16 | part(rgb >> 8 & 255, bright) << 8 | part(rgb & 255, bright);
    }

    private static int part(int color, double bright) { return Math.clamp(Math.round(color * (0.25 + 0.75 * bright)), 0, 255); }

    @Override
    public boolean equals(Object other) { return other instanceof Picture picture && picture.wide == wide && picture.high == high && Arrays.equals(picture.cells, cells); }

    @Override public int hashCode() { return 31 * wide + Arrays.hashCode(cells); }
}
