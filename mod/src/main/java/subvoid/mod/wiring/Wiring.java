package subvoid.mod.wiring;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Cell;
import subvoid.api.CellBox;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.Wire;
import subvoid.blueprint.WireRouter;
import subvoid.mod.Convert;
import subvoid.mod.content.MachineBlockEntity;

/** Adds and removes wires in a world. */
public final class Wiring {
    /** Longest wire, in cells. */
    public static final int MAX_LENGTH = 32 * Cell.PER_BLOCK;
    private static final int CHUNK = 16 * Cell.PER_BLOCK;

    public enum Outcome {
        CONNECTED("connected"), SAME_PORT("same_port"), MISMATCH("mismatch"), DUPLICATE("duplicate"), NO_ROUTE("no_route");

        /** Ending of the message shown to the player. */
        public final String key;

        Outcome(String key) { this.key = key; }
    }

    private Wiring() {}

    /** Routes a wire between two ports, by way of any stops. */
    public static Outcome connect(ServerLevel level, PortKey a, PortKey b, List<Cell> stops, long capacity) {
        if (a.equals(b)) return Outcome.SAME_PORT;
        Port from = port(level, a), to = port(level, b);
        if (from == null || to == null || !from.fits(to)) return Outcome.MISMATCH;
        Cell start = from.cell(a.block()), end = to.cell(b.block());
        if (start.distance(end) > MAX_LENGTH) return Outcome.NO_ROUTE;
        List<Wire> near = wiresNear(level, CellBox.between(start, end).grow(CHUNK));
        Set<PortKey> ends = Set.of(a, b);
        if (near.stream().anyMatch(w -> ends.equals(new HashSet<>(List.of(w.a(), w.b()))))) return Outcome.DUPLICATE;

        List<Cell> path = new ArrayList<>(List.of(start));
        path.addAll(stops);
        path.add(end);
        Optional<List<Cell>> route = WireRouter.route(new WorldSpace(level, near), path, MAX_LENGTH);
        if (route.isEmpty()) return Outcome.NO_ROUTE;
        add(level, new Wire(UUID.randomUUID(), from.bus(), a, b, capacity, route.get()));
        return Outcome.CONNECTED;
    }

    /** Removes the wires on one port of a block, or on all of them if no port is given. Returns how many were removed. */
    public static int cutAt(ServerLevel level, BlockPos pos, @Nullable String port) {
        BlockKey block = Convert.key(pos);
        List<Wire> cut = wiresNear(level, Convert.cells(pos).grow(1)).stream().filter(w -> ends(w.a(), block, port) || ends(w.b(), block, port)).toList();
        cut.forEach(wire -> remove(level, wire));
        return cut.size();
    }

    /** Removes wires next to these blocks that no longer have a surface to hold them, or have a block in their way. */
    static void cutUnsupported(ServerLevel level, List<BlockPos> blocks) {
        Set<Wire> suspects = new HashSet<>();
        for (BlockPos pos : blocks) {
            CellBox around = Convert.cells(pos).grow(1);
            for (Wire wire : wiresNear(level, around))
                if (wire.boxes().stream().anyMatch(box -> !box.clip(around).isEmpty())) suspects.add(wire);
        }
        WorldSpace space = new WorldSpace(level, List.of());
        for (Wire wire : suspects) if (!wire.cells().stream().allMatch(cell -> WireRouter.supported(space, cell))) remove(level, wire);
    }

    private static boolean ends(PortKey end, BlockKey block, @Nullable String port) {
        return end.block().equals(block) && (port == null || end.port().equals(port));
    }

    private static @Nullable Port port(ServerLevel level, PortKey key) {
        if (!(level.getBlockEntity(Convert.pos(key.block())) instanceof MachineBlockEntity machine)) return null;
        return machine.ports().stream().filter(p -> p.name().equals(key.port())).findFirst().orElse(null);
    }

    private static void add(ServerLevel level, Wire wire) {
        for (ChunkPos at : chunks(wire)) {
            LevelChunk chunk = level.getChunk(at.x, at.z);
            List<Wire> wires = new ArrayList<>(chunk.getData(WireStorage.WIRES));
            wires.add(wire);
            chunk.setData(WireStorage.WIRES, List.copyOf(wires));
            LevelNetwork.of(level).bus.add(wire);
        }
    }

    private static void remove(ServerLevel level, Wire wire) {
        for (ChunkPos at : chunks(wire)) {
            LevelChunk chunk = level.getChunk(at.x, at.z);
            List<Wire> wires = chunk.getData(WireStorage.WIRES);
            List<Wire> kept = wires.stream().filter(w -> !w.id().equals(wire.id())).toList();
            if (kept.size() == wires.size()) continue;
            chunk.setData(WireStorage.WIRES, kept);
            LevelNetwork.of(level).bus.remove(wire.id());
        }
    }

    private static Set<ChunkPos> chunks(Wire wire) {
        Set<ChunkPos> chunks = new HashSet<>();
        for (CellBox box : wire.boxes()) chunks.addAll(chunks(box));
        return chunks;
    }

    private static List<ChunkPos> chunks(CellBox box) {
        return ChunkPos.rangeClosed(new ChunkPos(Math.floorDiv(box.x0(), CHUNK), Math.floorDiv(box.z0(), CHUNK)),
                new ChunkPos(Math.floorDiv(box.x1() - 1, CHUNK), Math.floorDiv(box.z1() - 1, CHUNK))).toList();
    }

    /** Wires in the loaded chunks that a box touches. */
    private static List<Wire> wiresNear(ServerLevel level, CellBox box) {
        Set<Wire> wires = new HashSet<>();
        for (ChunkPos at : chunks(box)) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(at.x, at.z);
            if (chunk != null) wires.addAll(chunk.getExistingData(WireStorage.WIRES).orElse(List.of()));
        }
        return List.copyOf(wires);
    }

    private static final class WorldSpace implements WireRouter.Space {
        private final ServerLevel level;
        private final Set<Cell> wires = new HashSet<>();

        WorldSpace(ServerLevel level, List<Wire> near) {
            this.level = level;
            near.forEach(wire -> wires.addAll(wire.cells()));
        }

        @Override
        public boolean solid(Cell cell) {
            BlockPos pos = Convert.pos(cell.block());
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) return false;
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) return false;
            if (state.isCollisionShapeFullBlock(level, pos)) return true;
            double x = middle(cell.x()), y = middle(cell.y()), z = middle(cell.z());
            for (AABB box : shape.toAabbs()) if (box.contains(x, y, z)) return true;
            return false;
        }

        @Override
        public boolean taken(Cell cell) { return wires.contains(cell); }

        private static double middle(int cell) { return (Math.floorMod(cell, Cell.PER_BLOCK) + 0.5) / Cell.PER_BLOCK; }
    }
}
