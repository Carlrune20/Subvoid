package subvoid.mod.wiring;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import subvoid.api.Wire;
import subvoid.sim.BusNetwork;

/** The bus network of one dimension, kept in step with its loaded chunks. */
public final class LevelNetwork {
    private static final Map<ServerLevel, LevelNetwork> ALL = new HashMap<>();

    public final BusNetwork bus = new BusNetwork();
    /** Blocks that changed this tick, whose nearby wires may have lost their support. */
    private final Set<BlockPos> changed = new LinkedHashSet<>();

    private LevelNetwork() {}

    public static LevelNetwork of(ServerLevel level) { return ALL.computeIfAbsent(level, l -> new LevelNetwork()); }

    @SubscribeEvent
    static void onTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        LevelNetwork network = ALL.get(level);
        if (network == null) return;
        if (!network.changed.isEmpty()) {
            List<BlockPos> blocks = List.copyOf(network.changed);
            network.changed.clear();
            Wiring.cutUnsupported(level, blocks);
        }
        network.bus.tick();
    }

    @SubscribeEvent
    static void onBlockChange(BlockEvent.NeighborNotifyEvent event) {
        if (event.getLevel() instanceof ServerLevel level) of(level).changed.add(event.getPos().immutable());
    }

    @SubscribeEvent
    static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) for (Wire wire : wires(event.getChunk())) of(level).bus.add(wire);
    }

    @SubscribeEvent
    static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) for (Wire wire : wires(event.getChunk())) of(level).bus.remove(wire.id());
    }

    @SubscribeEvent
    static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) ALL.remove(level);
    }

    private static List<Wire> wires(ChunkAccess chunk) {
        return chunk instanceof LevelChunk full ? full.getExistingData(WireStorage.WIRES).orElse(List.of()) : List.of();
    }
}
