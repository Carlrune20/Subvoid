package subvoid.mod.far;

import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import subvoid.mod.Subvoid;
import subvoid.sim.far.FarKey;

/** What server and players tell each other about the far land. */
public final class FarNet {
    private static final StreamCodec<ByteBuf, FarKey> KEY = StreamCodec.composite(ByteBufCodecs.VAR_INT, FarKey::level, ByteBufCodecs.VAR_INT, FarKey::x, ByteBufCodecs.VAR_INT, FarKey::z, FarKey::new);
    /** Squares in one message. */
    public static final int MOST = 512;
    private static final int LARGEST = 1 << 20;

    /**
     * A player needs some squares, the most urgent first, and has no use for others any more.
     */
    public record Ask(List<FarKey> wanted, List<FarKey> gone) implements CustomPacketPayload {
        static final Type<Ask> TYPE = new Type<>(Subvoid.id("far_ask"));

        @Override public Type<Ask> type() { return TYPE; }
    }

    /**
     * One square.
     *
     * @param states the blocks in it, by the numbers that the game gives them on a server
     * @param biomes the biome of each of these blocks, for its color
     * @param cells a {@link subvoid.sim.far.FarTile}
     */
    public record Tile(FarKey key, List<Integer> states, List<Integer> biomes, byte[] cells) implements CustomPacketPayload {
        static final Type<Tile> TYPE = new Type<>(Subvoid.id("far_tile"));

        @Override public Type<Tile> type() { return TYPE; }
    }

    /** Set by the side that draws. */
    public static volatile Consumer<Tile> listener = tile -> {};

    private FarNet() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        var keys = KEY.apply(ByteBufCodecs.list(MOST));
        var numbers = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list());
        registrar.playToServer(Ask.TYPE, StreamCodec.composite(keys, Ask::wanted, keys, Ask::gone, Ask::new), (ask, context) -> FarWorld.ask((ServerPlayer) context.player(), ask));
        registrar.playToClient(Tile.TYPE, StreamCodec.composite(KEY, Tile::key, numbers, Tile::states, numbers, Tile::biomes, ByteBufCodecs.byteArray(LARGEST), Tile::cells, Tile::new), (tile, context) -> listener.accept(tile));
    }
}
