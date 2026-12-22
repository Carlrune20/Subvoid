package spike;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Wire routes stored on a chunk. Coordinates count 1/8-block cells: x and z from the chunk corner, y from the world's zero. */
public record Wires(List<Segment> segments) {
    public static final Wires NONE = new Wires(List.of());
    public static final Codec<Wires> CODEC = Segment.CODEC.listOf().xmap(Wires::new, Wires::segments);
    public static final StreamCodec<RegistryFriendlyByteBuf, Wires> STREAM_CODEC =
            ByteBufCodecs.fromCodecWithRegistries(CODEC);

    /** An axis-aligned box of cells. The maximum is exclusive. */
    public record Segment(int x0, int y0, int z0, int x1, int y1, int z1, boolean red) {
        static final Codec<Segment> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("x0").forGetter(Segment::x0), Codec.INT.fieldOf("y0").forGetter(Segment::y0),
                Codec.INT.fieldOf("z0").forGetter(Segment::z0), Codec.INT.fieldOf("x1").forGetter(Segment::x1),
                Codec.INT.fieldOf("y1").forGetter(Segment::y1), Codec.INT.fieldOf("z1").forGetter(Segment::z1),
                Codec.BOOL.fieldOf("red").forGetter(Segment::red)).apply(i, Segment::new));
    }

    /** The parts of these wires inside one 16-block section, with y counted from the section floor. */
    public List<Segment> inSection(int sectionY) {
        int floor = sectionY * 128;
        List<Segment> found = new ArrayList<>();
        for (Segment s : segments) {
            int y0 = Math.max(s.y0 - floor, 0), y1 = Math.min(s.y1 - floor, 128);
            if (y0 < y1) found.add(new Segment(s.x0, y0, s.z0, s.x1, y1, s.z1, s.red));
        }
        return found;
    }
}
