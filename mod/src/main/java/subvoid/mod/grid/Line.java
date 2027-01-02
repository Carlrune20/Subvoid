package subvoid.mod.grid;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/**
 * A cable that hangs between the middles of two blocks. It is the same one whichever end comes first.
 *
 * @param sag how far its middle hangs below a straight line, in sixteenths of a block
 * @param bare whether it is the wire on the top of pylons that only catches lightning
 */
public record Line(BlockPos a, BlockPos b, int sag, boolean bare) {
    /** The longest one, in blocks. */
    public static final int REACH = 80;
    private static final double SLACK = 0.045;
    public static final Codec<Line> CODEC = RecordCodecBuilder.create(i -> i.group(BlockPos.CODEC.fieldOf("a").forGetter(Line::a), BlockPos.CODEC.fieldOf("b").forGetter(Line::b), Codec.INT.fieldOf("sag").forGetter(Line::sag),
            Codec.BOOL.optionalFieldOf("bare", false).forGetter(Line::bare)).apply(i, Line::new));

    public Line {
        a = a.immutable();
        b = b.immutable();
        if (a.compareTo(b) > 0) {
            BlockPos first = b;
            b = a;
            a = first;
        }
    }

    /** One that hangs as a cable of its length does. */
    public static Line hang(BlockPos a, BlockPos b) { return new Line(a, b, sag(a, b), false); }

    /** Only the wire against lightning. It is tighter. */
    public static Line bare(BlockPos a, BlockPos b) { return new Line(a, b, sag(a, b) * 2 / 3, true); }

    private static int sag(BlockPos a, BlockPos b) { return Mth.ceil(16 * SLACK * Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ())); }

    public double length() { return Math.sqrt(a.distSqr(b)); }

    public boolean ends(BlockPos at) { return a.equals(at) || b.equals(at); }

    public BlockPos other(BlockPos at) { return a.equals(at) ? b : a; }

    /** After a part of the way from 0 to 1. */
    public Vec3 at(double part) {
        Vec3 straight = a.getCenter().lerp(b.getCenter(), part);
        return straight.add(0, -sag / 4.0 * part * (1 - part), 0);
    }

    /** Points along it that are about this far from each other. */
    public List<Vec3> points(double apart) {
        int pieces = Math.max(1, Mth.ceil(length() / apart));
        return IntStream.rangeClosed(0, pieces).mapToObj(i -> at((double) i / pieces)).toList();
    }

    /** Every chunk that it crosses. */
    public Set<ChunkPos> chunks() {
        Set<ChunkPos> chunks = new HashSet<>();
        for (Vec3 point : points(1)) chunks.add(new ChunkPos(SectionPos.blockToSectionCoord(point.x), SectionPos.blockToSectionCoord(point.z)));
        return chunks;
    }
}
