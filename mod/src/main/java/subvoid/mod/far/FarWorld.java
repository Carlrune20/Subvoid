package subvoid.mod.far;

import com.mojang.logging.LogUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.ChunkDataEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import subvoid.mod.Subvoid;
import subvoid.sim.far.FarKey;

/**
 * The far land of one dimension: makes squares of it for the players who ask, and new ones when something in them changed. {@code docs/far-land.md} explains it.
 */
public final class FarWorld {
    private static final Logger LOG = LogUtils.getLogger();
    /** Blocks around a player that they can ask for. */
    private static final int FURTHEST = 8192 + 4096;
    private static final int THREADS = Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 1, 4);
    /** Squares that are made at the same time or wait for a thread. The others wait here, where they can still change their order. */
    private static final int AT_ONCE = 2 * THREADS;
    /** New chunks that are looked at in one tick. */
    private static final int LOOKS = 6;
    /** Finished squares that stay, for other players in the same place. */
    private static final int KEPT = 192;
    /** Ticks from a change until the finest squares are sent again. Rougher ones wait twice as long for each level. */
    private static final int PATIENCE = 60;
    private static final Map<ServerLevel, FarWorld> WORLDS = new HashMap<>();

    /** What one player waits for, and has. */
    private static final class Viewer {
        final Set<FarKey> asked = new LinkedHashSet<>(), has = new HashSet<>();
    }

    private final ServerLevel level;
    private final Known known;
    private final Buildings buildings;
    private final Kinds kinds;
    private final ExecutorService makers = Executors.newFixedThreadPool(THREADS, work -> thread(work, "Far land")), keeper = Executors.newSingleThreadExecutor(work -> thread(work, "Far land files"));
    /** Each thread has one, because they remember things from one square to the next. */
    private final ThreadLocal<Maker> maker;
    private final Charts charts;

    // Only for the thread of the server
    private final Map<UUID, Viewer> viewers = new HashMap<>();
    private final Queue<Long> fresh = new ArrayDeque<>();
    private final Map<FarKey, Long> stale = new HashMap<>();
    private final Map<FarKey, List<UUID>> making = new HashMap<>();
    private final Map<FarKey, FarNet.Tile> finished = new LinkedHashMap<>(KEPT, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<FarKey, FarNet.Tile> eldest) { return size() > KEPT; }
    };

    private FarWorld(ServerLevel level) {
        this.level = level;
        kinds = new Kinds(level.registryAccess().registryOrThrow(Registries.BIOME));
        known = new Known(DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT)).resolve(Subvoid.ID + "_far"), kinds);
        buildings = new Buildings(level);
        maker = ThreadLocal.withInitial(() -> new Maker(level, known, buildings, kinds));
        charts = new Charts(level, buildings, kinds, makers);
    }

    private static Thread thread(Runnable work, String name) {
        Thread thread = new Thread(work, name);
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    }

    /** Null where nobody can see far. */
    private static FarWorld of(ServerLevel level) { return WORLDS.get(level); }

    /** What maps of this world show, or null where nobody can see far. */
    static Charts charts(ServerLevel level) { return of(level) == null ? null : of(level).charts; }

    // Changes of the world

    @SubscribeEvent
    static void onLoad(LevelEvent.Load event) { if (event.getLevel() instanceof ServerLevel level && level.dimensionType().hasSkyLight() && !level.dimensionType().hasCeiling()) WORLDS.put(level, new FarWorld(level)); }

    @SubscribeEvent
    static void onSave(LevelEvent.Save event) { if (event.getLevel() instanceof ServerLevel level && of(level) != null) of(level).keeper.execute(of(level).known::save); }

    @SubscribeEvent
    static void onUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level) || of(level) == null) return;
        FarWorld far = WORLDS.remove(level);
        far.makers.shutdownNow();
        far.keeper.shutdown();
        try {
            if (!far.keeper.awaitTermination(1, TimeUnit.MINUTES)) LOG.warn("Far land is still being written");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        far.known.save();
    }

    @SubscribeEvent
    static void onChunk(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || of(level) == null || !(event.getChunk() instanceof LevelChunk)) return;
        FarWorld far = of(level);
        ChunkPos pos = event.getChunk().getPos();
        far.keeper.execute(() -> { if (far.known.get(pos.x, pos.z) == null) level.getServer().execute(() -> far.fresh.add(pos.toLong())); });
    }

    /** The game saves a chunk soon after something in it changed. */
    @SubscribeEvent
    static void onChunkSaved(ChunkDataEvent.Save event) { if (event.getLevel() instanceof ServerLevel level && of(level) != null && event.getChunk() instanceof LevelChunk chunk) of(level).look(chunk); }

    private void look(LevelChunk chunk) {
        Patch patch = Patch.of(level, chunk, kinds);
        ChunkPos pos = chunk.getPos();
        if (!keeper.isShutdown()) keeper.execute(() -> { if (known.put(pos.x, pos.z, patch)) level.getServer().execute(() -> changed(pos)); });
    }

    private void changed(ChunkPos chunk) {
        long now = level.getGameTime();
        for (int step = 0; step <= FarKey.ROUGHEST; step++) {
            // A square also shows the first cells of its neighbors
            int rim = FarKey.FINEST << step;
            Set<FarKey> keys = new HashSet<>();
            for (int x : new int[] {chunk.getMinBlockX() - rim, chunk.getMaxBlockX() + rim}) for (int z : new int[] {chunk.getMinBlockZ() - rim, chunk.getMaxBlockZ() + rim}) keys.add(FarKey.of(step, x, z));
            for (FarKey key : keys) if (finished.containsKey(key) || making.containsKey(key) || viewers.values().stream().anyMatch(viewer -> viewer.has.contains(key))) stale.putIfAbsent(key, now + ((long) PATIENCE << step));
        }
    }

    // Players

    static void ask(ServerPlayer player, FarNet.Ask ask) {
        FarWorld far = of(player.serverLevel());
        if (far == null) return;
        Viewer viewer = far.viewers.computeIfAbsent(player.getUUID(), id -> new Viewer());
        ask.gone().forEach(key -> {
            viewer.has.remove(key);
            viewer.asked.remove(key);
        });
        for (FarKey key : ask.wanted()) if (viewer.asked.size() < FarNet.MOST && key.level() >= 0 && key.level() <= FarKey.ROUGHEST && key.away(player.getX(), player.getZ()) < FURTHEST) viewer.asked.add(key);
    }

    @SubscribeEvent
    static void onTick(LevelTickEvent.Post event) { if (event.getLevel() instanceof ServerLevel level && of(level) != null) of(level).tick(); }

    private void tick() {
        for (int i = 0; i < LOOKS && !fresh.isEmpty(); i++) {
            long pos = fresh.remove();
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(pos), ChunkPos.getZ(pos));
            if (chunk != null) look(chunk);
        }
        // Who left asks again for everything after coming back
        viewers.keySet().removeIf(id -> !(level.getPlayerByUUID(id) instanceof ServerPlayer));
        long now = level.getGameTime();
        for (Iterator<Map.Entry<FarKey, Long>> all = stale.entrySet().iterator(); all.hasNext(); ) {
            var entry = all.next();
            FarKey key = entry.getKey();
            if (entry.getValue() > now || making.containsKey(key)) continue;
            all.remove();
            finished.remove(key);
            for (Viewer viewer : viewers.values()) if (viewer.has.contains(key)) viewer.asked.add(key);
        }
        for (boolean more = true; more; ) {
            more = false;
            // Everyone gets a turn
            for (var entry : viewers.entrySet()) more |= next(entry.getKey(), entry.getValue());
        }
    }

    /** Starts on the next square for a player. Returns whether there may be more to do. */
    private boolean next(UUID id, Viewer viewer) {
        if (viewer.asked.isEmpty()) return false;
        FarKey key = viewer.asked.iterator().next();
        if (finished.containsKey(key)) {
            viewer.asked.remove(key);
            send(List.of(id), finished.get(key));
            return true;
        }
        if (making.containsKey(key)) {
            viewer.asked.remove(key);
            making.get(key).add(id);
            return true;
        }
        if (making.size() >= AT_ONCE) return false;
        viewer.asked.remove(key);
        making.put(key, new ArrayList<>(List.of(id)));
        makers.execute(() -> {
            FarNet.Tile tile = null;
            try {
                tile = maker.get().make(key);
            } catch (RuntimeException e) {
                LOG.warn("Could not make far land at {}", key, e);
            }
            FarNet.Tile made = tile;
            level.getServer().execute(() -> {
                List<UUID> waiting = making.remove(key);
                if (made == null) return;
                finished.put(key, made);
                send(waiting, made);
            });
        });
        return true;
    }

    private void send(Collection<UUID> players, FarNet.Tile tile) {
        for (UUID id : players) {
            if (!(level.getPlayerByUUID(id) instanceof ServerPlayer player) || !viewers.containsKey(id)) continue;
            viewers.get(id).has.add(tile.key());
            PacketDistributor.sendToPlayer(player, tile);
        }
    }
}
