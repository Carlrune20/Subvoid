package subvoid.mod.grid;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.attachment.AttachmentSyncHandler;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.wiring.WireStorage;

/** The high-voltage cables of a world. Every chunk that one crosses has all of it, so that clients can draw it. */
public final class Lines {
    /** Told about a chunk and its cables when they change on a client. Set by client code only. */
    public static BiConsumer<IAttachmentHolder, List<Line>> clientListener = (chunk, lines) -> {};

    private static final Supplier<AttachmentType<List<Line>>> LINES = WireStorage.ATTACHMENTS.register("lines",
            () -> AttachmentType.<List<Line>>builder(() -> List.of()).serialize(Line.CODEC.listOf(), lines -> !lines.isEmpty()).sync(new Sync()).build());

    private Lines() {}

    /** Makes sure that they are there. */
    public static void register() {}

    /** Those that cross a chunk. */
    public static List<Line> in(ChunkAccess chunk) { return chunk.getExistingData(LINES).orElse(List.of()); }

    /** Those that end at a block. */
    public static List<Line> at(Level level, BlockPos pos) { return level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4) ? in(level.getChunkAt(pos)).stream().filter(line -> line.ends(pos)).toList() : List.of(); }

    /** Hangs up a new one. */
    public static void add(ServerLevel level, Line line) {
        change(level, line, true);
        Grid.of(level).hung(line);
    }

    public static void cut(ServerLevel level, Line line) {
        change(level, line, false);
        Grid.of(level).cut(line);
    }

    /** Cuts all that end at a block. Returns how many. */
    public static int cutAt(ServerLevel level, BlockPos pos) {
        List<Line> all = at(level, pos);
        for (Line line : all) cut(level, line);
        if (!all.isEmpty()) level.playSound(null, pos, SoundEvents.LEASH_KNOT_BREAK, SoundSource.BLOCKS, 1, 0.5f);
        return all.size();
    }

    private static void change(ServerLevel level, Line line, boolean there) {
        for (ChunkPos at : line.chunks()) {
            ChunkAccess chunk = level.getChunk(at.x, at.z);
            List<Line> lines = new ArrayList<>(in(chunk));
            lines.removeIf(line::equals);
            if (there) lines.add(line);
            chunk.setData(LINES, List.copyOf(lines));
        }
    }

    /** Puts cables into one chunk while the world is being made. Each chunk that they cross has to get them too. */
    public static void generate(WorldGenLevel level, ChunkPos at, List<Line> lines) {
        List<Line> here = lines.stream().filter(line -> line.chunks().contains(at)).toList();
        if (here.isEmpty()) return;
        ChunkAccess chunk = level.getChunk(at.x, at.z);
        Set<Line> all = new HashSet<>(in(chunk));
        all.addAll(here);
        chunk.setData(LINES, List.copyOf(all));
    }

    /** Blasts cut what hangs close to them. */
    @SubscribeEvent
    static void onExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Vec3 center = event.getExplosion().center();
        double reach = event.getExplosion().radius();
        for (Line line : List.copyOf(in(level.getChunkAt(BlockPos.containing(center))))) if (line.points(0.5).stream().anyMatch(point -> point.distanceTo(center) < reach)) cut(level, line);
    }

    private static final class Sync implements AttachmentSyncHandler<List<Line>> {
        private static final StreamCodec<RegistryFriendlyByteBuf, List<Line>> STREAM = ByteBufCodecs.fromCodecWithRegistries(Line.CODEC.listOf());

        @Override public void write(RegistryFriendlyByteBuf buffer, List<Line> lines, boolean first) { STREAM.encode(buffer, lines); }

        @Override
        public List<Line> read(IAttachmentHolder holder, RegistryFriendlyByteBuf buffer, @Nullable List<Line> before) {
            List<Line> lines = STREAM.decode(buffer);
            if (before != null) clientListener.accept(holder, before);
            clientListener.accept(holder, lines);
            return lines;
        }
    }
}
