package subvoid.sim.far;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Arrays;

/**
 * The land in one square, as cells with a height each. A cell can have a roof above its ground, such as the crown of a tree. Around the square is one more row
 * of cells, so that both sides of an edge know how high the other one is.
 *
 * <p>Heights are those of surfaces: the top of a block at 63 is 64. What something is made of is a number in a list that comes with the tile.
 */
public final class FarTile {
    /** Cells along a side, without and with the row around them. */
    public static final int SIDE = 64, WIDE = SIDE + 2, CELLS = WIDE * WIDE;
    /** Height of a cell that nobody knows, and of a roof that is not there. */
    public static final short NONE = Short.MIN_VALUE;
    /** What the side of a cell is made of if that depends on the height, as in {@link #layers}. */
    public static final short LAYERED = -1;

    public final short[] top = new short[CELLS], kind = new short[CELLS], side = new short[CELLS];
    /** Top and bottom of the roof, and what it is made of. */
    public final short[] roof = new short[CELLS], under = new short[CELLS], roofKind = new short[CELLS];
    /** How bright lamps make the cell, from 0 to 15. */
    public final byte[] light = new byte[CELLS];
    /** What cliffs with layers are made of at each height from {@link #lowest} on. Empty without any. */
    public short[] layers = {};
    public int lowest;

    public FarTile() {
        Arrays.fill(top, NONE);
        Arrays.fill(roof, NONE);
    }

    /** Where a cell is in the lists. Both numbers go from -1 to {@link #SIDE}. */
    public static int at(int x, int z) { return (x + 1) * WIDE + z + 1; }

    public boolean known(int i) { return top[i] != NONE; }

    public boolean roofed(int i) { return roof[i] != NONE; }

    /** What the side of a layered cell is made of at a height. */
    int layer(int y) { return layers[Math.clamp(y - lowest, 0, layers.length - 1)]; }

    /** Neighbours are often alike, so only the differences are written. They pack well. */
    public void write(DataOutput out) throws IOException {
        for (short[] list : lists()) {
            int before = 0;
            for (short value : list) {
                int step = (short) (value - before);
                if (step >= -127 && step <= 127) out.writeByte(step);
                else {
                    out.writeByte(-128);
                    out.writeShort(value);
                }
                before = value;
            }
        }
        out.write(light);
        out.writeShort(lowest);
        out.writeShort(layers.length);
        for (short layer : layers) out.writeShort(layer);
    }

    public static FarTile read(DataInput in) throws IOException {
        FarTile tile = new FarTile();
        for (short[] list : tile.lists()) {
            int before = 0;
            for (int i = 0; i < CELLS; i++) {
                byte step = in.readByte();
                before = list[i] = step == -128 ? in.readShort() : (short) (before + step);
            }
        }
        in.readFully(tile.light);
        tile.lowest = in.readShort();
        tile.layers = new short[in.readUnsignedShort()];
        for (int i = 0; i < tile.layers.length; i++) tile.layers[i] = in.readShort();
        return tile;
    }

    private short[][] lists() { return new short[][] {top, kind, side, roof, under, roofKind}; }
}
