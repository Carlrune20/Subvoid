package subvoid.mod.content;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import subvoid.mod.Subvoid;

/**
 * Sends the light of a chunk again soon after its first lamps went on. The game works out light beside everything else, so players can get a
 * new chunk before that is done. Whoever has the chunk then never hears of it, and rooms stay dark although their lamps are on.
 */
@EventBusSubscriber(modid = Subvoid.ID)
final class FreshLight {
    /** Ticks after the first lamp of a chunk when its light goes out again. After the last one, players work out all changes themselves. */
    private static final int[] AGAIN = {20, 100, 300};

    /** @param sent how many times its light went out */
    private record Lit(long since, int sent) {}

    private static final Map<ServerLevel, Map<ChunkPos, Lit>> LEVELS = new WeakHashMap<>();

    private FreshLight() {}

    /** A lamp changed. Its light reaches into the chunks around it. */
    static void changed(ServerLevel level, BlockPos pos) {
        Map<ChunkPos, Lit> chunks = LEVELS.computeIfAbsent(level, l -> new HashMap<>());
        ChunkPos.rangeClosed(new ChunkPos(pos), 1).forEach(chunk -> chunks.putIfAbsent(chunk, new Lit(level.getGameTime(), 0)));
    }

    @SubscribeEvent
    static void onTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !LEVELS.containsKey(level)) return;
        LEVELS.get(level).replaceAll((chunk, lit) -> {
            if (lit.sent == AGAIN.length || level.getGameTime() < lit.since + AGAIN[lit.sent]) return lit;
            send(level, chunk);
            return new Lit(lit.since, lit.sent + 1);
        });
    }

    private static void send(ServerLevel level, ChunkPos chunk) {
        var light = level.getChunkSource().getLightEngine();
        light.waitForPendingTasks(chunk.x, chunk.z).thenRunAsync(() -> {
            var players = level.getChunkSource().chunkMap.getPlayers(chunk, false);
            if (players.isEmpty()) return;
            ClientboundLightUpdatePacket packet = new ClientboundLightUpdatePacket(chunk, light, null, null);
            players.forEach(player -> player.connection.send(packet));
        }, level.getServer());
    }

    @SubscribeEvent
    static void onUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && LEVELS.containsKey(level)) LEVELS.get(level).remove(event.getChunk().getPos());
    }
}
