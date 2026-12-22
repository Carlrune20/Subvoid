package subvoid.mod.wiring;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.attachment.AttachmentType;
import subvoid.api.BlockKey;
import subvoid.blueprint.Area;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;

/** Welded boxes in a world. Every chunk that a box touches holds it, and sends it to clients. */
public final class Welds {
    private static final Codec<Area> AREA = Codec.INT.listOf(6, 6).xmap(l -> Area.between(new BlockKey(l.get(0), l.get(1), l.get(2)), new BlockKey(l.get(3), l.get(4), l.get(5))),
            a -> List.of(a.min().x(), a.min().y(), a.min().z(), a.max().x(), a.max().y(), a.max().z()));
    public static final Codec<List<Area>> CODEC = AREA.listOf();
    private static final Supplier<AttachmentType<List<Area>>> WELDS = WireStorage.ATTACHMENTS.register("welds",
            () -> AttachmentType.<List<Area>>builder(() -> List.of()).serialize(CODEC, welds -> !welds.isEmpty()).sync(ByteBufCodecs.fromCodecWithRegistries(CODEC)).build());

    private Welds() {}

    /** Makes sure that the storage is registered. */
    static void register() {}

    public static List<Area> in(LevelChunk chunk) { return chunk.getExistingData(WELDS).orElse(List.of()); }

    /** The boxes that cover a block. */
    public static List<Area> at(Level level, BlockKey at) { return in(level.getChunk(at.x() >> 4, at.z() >> 4)).stream().filter(g -> g.contains(at)).toList(); }

    /** What moves together with a block. */
    public static Welded welded(Level level, BlockPos first) { return Welded.to(Convert.key(first), at -> at(level, at), at -> !level.getBlockState(Convert.pos(at)).isAir()); }

    public static void add(Level level, Area area) {
        for (LevelChunk chunk : chunks(level, area)) {
            if (in(chunk).contains(area)) continue;
            List<Area> welds = new ArrayList<>(in(chunk));
            welds.add(area);
            chunk.setData(WELDS, List.copyOf(welds));
        }
    }

    public static void remove(Level level, Area area) {
        for (LevelChunk chunk : chunks(level, area)) if (in(chunk).contains(area)) chunk.setData(WELDS, in(chunk).stream().filter(g -> !g.equals(area)).toList());
    }

    private static List<LevelChunk> chunks(Level level, Area area) {
        return ChunkPos.rangeClosed(new ChunkPos(area.min().x() >> 4, area.min().z() >> 4), new ChunkPos(area.max().x() >> 4, area.max().z() >> 4)).map(c -> level.getChunk(c.x, c.z)).toList();
    }
}
