package subvoid.mod.wiring;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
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
    /** Cells that burn away on each side of a wire's hottest spot. */
    private static final int BURN = 2;
    /** Where a cut wire ends. No machine has a port without a name. */
    private static final PortKey LOOSE = new PortKey(new BlockKey(0, 0, 0), "");
    /** Places to look at for each part of a new wire, and for a look ahead, which happens many times a second. */
    private static final int EFFORT = 120_000, LOOK_EFFORT = 12_000;
    private static final int CHUNK = 16 * Cell.PER_BLOCK;

    public enum Outcome {
        CONNECTED("connected"), SAME_PORT("same_port"), MISMATCH("mismatch"), DUPLICATE("duplicate"), NO_ROUTE("no_route");

        /** Ending of the message shown to the player. */
        public final String key;

        Outcome(String key) { this.key = key; }
    }

    private Wiring() {}

    /**
     * What would come of a new wire.
     *
     * @param route its ends and turns, if it can be made
     * @param loose ends left over from a cut wire, which give way to the new one
     */
    public record Plan(Outcome outcome, List<Cell> route, List<Wire> loose) {
        private Plan(Outcome outcome) { this(outcome, List.of(), List.of()); }
    }

    /** Routes a wire between two ports, by way of any stops. The type is the id of the wire item. */
    public static Outcome connect(ServerLevel level, PortKey a, PortKey b, List<Cell> stops, String type, long capacity) {
        Plan plan = plan(level, a, b, stops, EFFORT);
        if (plan.outcome != Outcome.CONNECTED) return plan.outcome;
        plan.loose.forEach(wire -> remove(level, wire));
        add(level, new Wire(UUID.randomUUID(), type, port(level, a).bus(), a, b, capacity, plan.route));
        return Outcome.CONNECTED;
    }

    /** Works on a client too, for a look ahead. It then takes less effort than the real thing. */
    public static Plan plan(Level level, PortKey a, PortKey b, List<Cell> stops) { return plan(level, a, b, stops, LOOK_EFFORT); }

    private static Plan plan(Level level, PortKey a, PortKey b, List<Cell> stops, int effort) {
        if (a.equals(b)) return new Plan(Outcome.SAME_PORT);
        Port from = port(level, a), to = port(level, b);
        if (from == null || to == null || !from.fits(to)) return new Plan(Outcome.MISMATCH);
        Cell start = from.cell(a.block()), end = to.cell(b.block());
        if (start.distance(end) > WireRouter.MAX_LENGTH) return new Plan(Outcome.NO_ROUTE);
        List<Wire> near = wiresNear(level, CellBox.between(start, end).grow(CHUNK));
        Set<PortKey> ends = Set.of(a, b);
        if (near.stream().anyMatch(w -> ends.equals(new HashSet<>(List.of(w.a(), w.b()))))) return new Plan(Outcome.DUPLICATE);

        List<Wire> loose = near.stream().filter(w -> loose(w) && (ends.contains(w.a()) || ends.contains(w.b()))).toList();
        near = near.stream().filter(w -> !loose.contains(w)).toList();
        List<Cell> path = new ArrayList<>(List.of(start));
        path.addAll(stops);
        path.add(end);
        Optional<List<Cell>> route = WireRouter.route(new WorldSpace(level, near), path, WireRouter.MAX_LENGTH, effort);
        return route.map(cells -> new Plan(Outcome.CONNECTED, cells, loose)).orElseGet(() -> new Plan(Outcome.NO_ROUTE));
    }

    /** The way of an unfinished wire from a port to a place on a surface, or nothing if there is none. */
    public static List<Cell> look(Level level, PortKey a, List<Cell> stops) {
        Port from = port(level, a);
        if (from == null || stops.isEmpty()) return List.of();
        List<Cell> path = new ArrayList<>(List.of(from.cell(a.block())));
        path.addAll(stops);
        return WireRouter.route(new WorldSpace(level, wiresNear(level, CellBox.between(path.getFirst(), path.getLast()).grow(Cell.PER_BLOCK))), path, WireRouter.MAX_LENGTH, LOOK_EFFORT).orElse(List.of());
    }

    /** Removes one wire. Returns whether it was there. */
    public static boolean remove(ServerLevel level, BlockPos near, UUID id) {
        Optional<Wire> wire = wiresNear(level, Convert.cells(near)).stream().filter(w -> w.id().equals(id)).findFirst();
        wire.ifPresent(w -> remove(level, w));
        return wire.isPresent();
    }

    /** Removes the wires on one port of a block, or on all of them if no port is given. Returns how many were removed. */
    public static int cutAt(ServerLevel level, BlockPos pos, @Nullable String port) {
        BlockKey block = Convert.key(pos);
        List<Wire> cut = wiresNear(level, Convert.cells(pos).grow(1)).stream().filter(w -> ends(w.a(), block, port) || ends(w.b(), block, port)).toList();
        cut.forEach(wire -> remove(level, wire));
        return cut.size();
    }

    /** Leads wires next to these blocks around what is now in their way, or cuts them if there is no way around. */
    public static void adapt(ServerLevel level, List<BlockPos> blocks) {
        Set<Wire> suspects = new HashSet<>();
        for (BlockPos pos : blocks) {
            CellBox around = Convert.cells(pos).grow(1);
            for (Wire wire : wiresNear(level, around))
                if (wire.boxes().stream().anyMatch(box -> !box.clip(around).isEmpty())) suspects.add(wire);
        }
        WorldSpace space = new WorldSpace(level, List.of());
        for (Wire wire : suspects) {
            List<Cell> cells = wire.cells();
            if (cells.stream().allMatch(cell -> WireRouter.supported(space, cell))) continue;
            Optional<List<Cell>> way = loose(wire) ? Optional.empty() : WireRouter.mend(new WorldSpace(level, wiresNear(level, CellBox.between(cells.getFirst(), cells.getLast())).stream().filter(w -> !w.equals(wire)).toList()), cells);
            if (way.isEmpty()) cut(level, wire, cell -> !WireRouter.supported(space, cell));
            else {
                remove(level, wire);
                add(level, new Wire(UUID.randomUUID(), wire.type(), wire.bus(), wire.a(), wire.b(), wire.capacity(), way.get()));
            }
        }
    }

    /** Whether a wire runs from these blocks to something else. */
    public static boolean tied(ServerLevel level, List<BlockPos> blocks) {
        Set<BlockKey> moving = keys(blocks);
        return wiresOn(level, moving).stream().anyMatch(w -> !loose(w) && moving.contains(w.a().block()) != moving.contains(w.b().block()));
    }

    /** Whether a wire goes to this port. */
    public static boolean connected(ServerLevel level, BlockPos pos, String port) {
        BlockKey at = Convert.key(pos);
        return wiresOn(level, Set.of(at)).stream().anyMatch(w -> ends(w.a(), at, port) || ends(w.b(), at, port));
    }

    /** Removes the wires that belong to these blocks alone, and returns them. */
    public static List<Wire> take(ServerLevel level, List<BlockPos> blocks) {
        List<Wire> taken = wiresOn(level, keys(blocks));
        taken.forEach(wire -> remove(level, wire));
        return taken;
    }

    private static Set<BlockKey> keys(List<BlockPos> blocks) { return blocks.stream().map(Convert::key).collect(Collectors.toSet()); }

    /** Every wire with an end on one of these blocks. */
    private static List<Wire> wiresOn(ServerLevel level, Set<BlockKey> blocks) {
        Set<Wire> on = new HashSet<>();
        Set<ChunkPos> chunks = new HashSet<>();
        for (BlockKey at : blocks) chunks.addAll(chunks(Convert.cells(Convert.pos(at)).grow(1)));
        for (ChunkPos at : chunks)
            for (Wire wire : level.getChunk(at.x, at.z).getExistingData(WireStorage.WIRES).orElse(List.of()))
                if (!wire.a().port().isEmpty() && blocks.contains(wire.a().block()) || !wire.b().port().isEmpty() && blocks.contains(wire.b().block())) on.add(wire);
        return List.copyOf(on);
    }

    /** Burns a gap into the middle of a wire. */
    static void burn(ServerLevel level, Wire wire) {
        List<Cell> cells = wire.cells();
        Cell middle = cells.get(cells.size() / 2);
        cut(level, wire, cell -> cell.distance(middle) <= BURN);
        double x = (middle.x() + 0.5) / Cell.PER_BLOCK, y = (middle.y() + 0.5) / Cell.PER_BLOCK, z = (middle.z() + 0.5) / Cell.PER_BLOCK;
        level.sendParticles(ParticleTypes.LARGE_SMOKE, x, y, z, 12, 0.1, 0.1, 0.1, 0.01);
        level.playSound(null, x, y, z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.6f, 1.4f);
    }

    /** Takes some cells out of a wire. What is still attached to a machine stays, with a loose end. */
    private static void cut(ServerLevel level, Wire wire, Predicate<Cell> gone) {
        List<Cell> cells = wire.cells();
        int first = 0, last = cells.size() - 1;
        while (first < cells.size() && !gone.test(cells.get(first))) first++;
        if (first == cells.size()) return;
        while (!gone.test(cells.get(last))) last--;
        remove(level, wire);
        if (first > 0 && !wire.a().port().isEmpty()) add(level, new Wire(UUID.randomUUID(), wire.type(), wire.bus(), wire.a(), LOOSE, wire.capacity(), Wire.corners(cells.subList(0, first))));
        if (last < cells.size() - 1 && !wire.b().port().isEmpty())
            add(level, new Wire(UUID.randomUUID(), wire.type(), wire.bus(), LOOSE, wire.b(), wire.capacity(), Wire.corners(cells.subList(last + 1, cells.size()))));
    }

    private static boolean loose(Wire wire) { return wire.a().port().isEmpty() || wire.b().port().isEmpty(); }

    private static boolean ends(PortKey end, BlockKey block, @Nullable String port) {
        return end.block().equals(block) && (port == null || end.port().equals(port));
    }

    private static @Nullable Port port(Level level, PortKey key) {
        if (!(level.getBlockEntity(Convert.pos(key.block())) instanceof MachineBlockEntity machine)) return null;
        return machine.ports().stream().filter(p -> p.name().equals(key.port())).findFirst().orElse(null);
    }

    /** Adds a wire that already has its route. */
    public static void add(ServerLevel level, Wire wire) {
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
    private static List<Wire> wiresNear(Level level, CellBox box) {
        Set<Wire> wires = new HashSet<>();
        for (ChunkPos at : chunks(box)) {
            if (level.hasChunk(at.x, at.z)) wires.addAll(level.getChunk(at.x, at.z).getExistingData(WireStorage.WIRES).orElse(List.of()));
        }
        return List.copyOf(wires);
    }

    private static final class WorldSpace implements WireRouter.Space {
        private final Level level;
        private final Set<Cell> wires = new HashSet<>();

        WorldSpace(Level level, List<Wire> near) {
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
