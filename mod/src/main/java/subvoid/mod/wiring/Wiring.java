package subvoid.mod.wiring;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Cell;
import subvoid.api.CellBox;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.Span;
import subvoid.api.Wire;
import subvoid.blueprint.WireRouter;
import subvoid.mod.Convert;
import subvoid.mod.content.MachineBlockEntity;

/** Adds and removes wires in a world. */
public final class Wiring {
    /** Cells that burn away on each side of a wire's hottest spot. */
    private static final int BURN = 2;
    /** The same for a wire that was torn long ago. */
    private static final int TORN = 9;
    /** Where a cut wire ends. No machine has a port without a name. */
    private static final PortKey LOOSE = new PortKey(new BlockKey(0, 0, 0), "");
    /** Places to look at for each part of a new wire, and for a look ahead, which happens many times a second. */
    private static final int EFFORT = 120_000, LOOK_EFFORT = 20_000;
    /** How far outside a wire a look still counts as looking at it, in blocks. */
    public static final double MARGIN = 0.06;
    private static final int CHUNK = 16 * Cell.PER_BLOCK;

    public enum Outcome {
        CONNECTED("connected"), SAME_PORT("same_port"), MISMATCH("mismatch"), DUPLICATE("duplicate"), NO_ROUTE("no_route");

        /** Ending of the message shown to the player. */
        public final String key;

        Outcome(String key) { this.key = key; }
    }

    public static final WireRouter.Way NOWHERE = new WireRouter.Way(List.of(), List.of());

    private Wiring() {}

    /**
     * What would come of a new wire.
     *
     * @param route its ends, its turns and the parts that hang, if it can be made
     * @param loose ends left over from a cut wire, which give way to the new one
     */
    public record Plan(Outcome outcome, WireRouter.Way route, List<Wire> loose) {
        private Plan(Outcome outcome) { this(outcome, NOWHERE, List.of()); }
    }

    /** Routes a wire between two ports along surfaces, by way of any stops. The type is the id of the wire item. */
    public static Outcome connect(ServerLevel level, PortKey a, PortKey b, List<Cell> stops, String type, long capacity) {
        return connect(level, a, b, stops.stream().map(stop -> new WireRouter.Stop(stop, false)).toList(), false, type, capacity);
    }

    /** @param hang whether the last part hangs in the air */
    public static Outcome connect(ServerLevel level, PortKey a, PortKey b, List<WireRouter.Stop> stops, boolean hang, String type, long capacity) {
        // What a look ahead has shown is what a player gets.
        Plan plan = plan(level, a, b, stops, hang, LOOK_EFFORT);
        if (plan.outcome == Outcome.NO_ROUTE) plan = plan(level, a, b, stops, hang, EFFORT);
        if (plan.outcome != Outcome.CONNECTED) return plan.outcome;
        plan.loose.forEach(wire -> remove(level, wire));
        add(level, new Wire(UUID.randomUUID(), type, port(level, a).bus(), a, b, capacity, plan.route.corners(), plan.route.spans()));
        return Outcome.CONNECTED;
    }

    /** Works on a client too, for a look ahead. It then takes less effort than the real thing. */
    public static Plan plan(Level level, PortKey a, PortKey b, List<WireRouter.Stop> stops, boolean hang) { return plan(level, a, b, stops, hang, LOOK_EFFORT); }

    private static Plan plan(Level level, PortKey a, PortKey b, List<WireRouter.Stop> stops, boolean hang, int effort) {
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
        List<WireRouter.Stop> path = new ArrayList<>(stops);
        path.add(new WireRouter.Stop(end, hang));
        WorldSpace space = new WorldSpace(level, near);
        space.avoid(level, a);
        space.avoid(level, b);
        return WireRouter.lay(space, start, path, WireRouter.MAX_LENGTH, effort).map(way -> new Plan(Outcome.CONNECTED, way, loose)).orElseGet(() -> new Plan(Outcome.NO_ROUTE));
    }

    /** The way of an unfinished wire from a port to a place on a surface, or nothing if there is none. */
    public static WireRouter.Way look(Level level, PortKey a, List<WireRouter.Stop> stops) {
        Port from = port(level, a);
        if (from == null || stops.isEmpty()) return NOWHERE;
        Cell start = from.cell(a.block());
        WorldSpace space = new WorldSpace(level, wiresNear(level, CellBox.between(start, stops.getLast().cell()).grow(Cell.PER_BLOCK)));
        space.avoid(level, a);
        return WireRouter.lay(space, start, stops, WireRouter.MAX_LENGTH, LOOK_EFFORT).orElse(NOWHERE);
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
            boolean[] sound = WireRouter.sound(space, cells, wire.spans());
            Set<Cell> bad = IntStream.range(0, sound.length).filter(i -> !sound[i]).mapToObj(cells::get).collect(Collectors.toSet());
            if (bad.isEmpty()) continue;
            Optional<WireRouter.Way> way = loose(wire) ? Optional.empty() : WireRouter.mend(new WorldSpace(level, wiresNear(level, CellBox.between(cells.getFirst(), cells.getLast())).stream().filter(w -> !w.equals(wire)).toList()), cells, wire.spans());
            if (way.isEmpty()) cut(level, wire, bad::contains);
            else {
                remove(level, wire);
                add(level, new Wire(UUID.randomUUID(), wire.type(), wire.bus(), wire.a(), wire.b(), wire.capacity(), way.get().corners(), way.get().spans()));
            }
        }
    }

    /** A wire that someone looks at, and a block that it passes there. */
    public record Seen(Wire wire, BlockPos block, double distance) {}

    /** The first wire on a line of sight, or null. */
    public static @Nullable Seen seen(Level level, Vec3 eye, Vec3 end) {
        Seen first = null;
        for (Wire wire : wiresNear(level, cells(new AABB(eye, end).inflate(1))))
            for (CellBox box : wire.boxes()) {
                AABB at = blocks(box);
                Vec3 point = at.inflate(MARGIN).clip(eye, end).orElse(null);
                if (point == null || first != null && point.distanceTo(eye) >= first.distance) continue;
                first = new Seen(wire, BlockPos.containing(Math.clamp(point.x, at.minX, at.maxX - 0.01), Math.clamp(point.y, at.minY, at.maxY - 0.01), Math.clamp(point.z, at.minZ, at.maxZ - 0.01)), point.distanceTo(eye));
            }
        return first;
    }

    /** A box of cells, in blocks. */
    public static AABB blocks(CellBox box) {
        double size = Cell.PER_BLOCK;
        return new AABB(box.x0() / size, box.y0() / size, box.z0() / size, box.x1() / size, box.y1() / size, box.z1() / size);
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

    /**
     * Moves the ports of a machine and leads its wires to them. Nothing changes if one of the wires finds no way there. What is
     * left of a cut wire goes away.
     */
    public static boolean follow(ServerLevel level, BlockPos pos, Runnable move, Runnable back) {
        List<Wire> before = take(level, List.of(pos));
        move.run();
        for (Wire wire : before) {
            if (loose(wire) || connect(level, wire.a(), wire.b(), List.of(), wire.type(), wire.capacity()) == Outcome.CONNECTED) continue;
            take(level, List.of(pos));
            back.run();
            before.forEach(old -> add(level, old));
            return false;
        }
        return true;
    }

    /** Whether no block is in the way of a wire here. */
    public static boolean free(Level level, Cell cell) { return !new WorldSpace(level, List.of()).solid(cell); }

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

    /** What is left of a wire that lies on surfaces, after someone tore a piece out of its middle. */
    public static List<Wire> torn(Wire wire) {
        List<Cell> cells = wire.cells();
        int first = Math.max(1, cells.size() / 2 - TORN), last = Math.min(cells.size() - 1, cells.size() / 2 + TORN);
        UUID id = wire.id();
        return List.of(new Wire(id, wire.type(), wire.bus(), wire.a(), LOOSE, wire.capacity(), Wire.corners(cells.subList(0, first))),
                new Wire(new UUID(~id.getMostSignificantBits(), id.getLeastSignificantBits()), wire.type(), wire.bus(), LOOSE, wire.b(), wire.capacity(), Wire.corners(cells.subList(last, cells.size()))));
    }

    /** Takes some cells out of a wire, and all of a part that hangs. What is still attached to a machine stays, with a loose end. */
    private static void cut(ServerLevel level, Wire wire, Predicate<Cell> gone) {
        List<Cell> cells = wire.cells();
        int first = 0, last = cells.size() - 1;
        while (first < cells.size() && !gone.test(cells.get(first))) first++;
        if (first == cells.size()) return;
        while (!gone.test(cells.get(last))) last--;
        List<Span> before = new ArrayList<>(), after = new ArrayList<>();
        int start = 0;
        for (Span span : wire.spans()) {
            int from = Wire.find(cells, span.from(), start), to = Wire.find(cells, span.to(), from);
            start = to;
            if (to < first) before.add(span);
            else if (from > last) after.add(span);
            else {
                first = Math.min(first, from + 1);
                last = Math.max(last, to - 1);
            }
        }
        remove(level, wire);
        if (first > 0 && !wire.a().port().isEmpty()) add(level, new Wire(UUID.randomUUID(), wire.type(), wire.bus(), wire.a(), LOOSE, wire.capacity(), Wire.corners(cells.subList(0, first)), before));
        if (last < cells.size() - 1 && !wire.b().port().isEmpty())
            add(level, new Wire(UUID.randomUUID(), wire.type(), wire.bus(), LOOSE, wire.b(), wire.capacity(), Wire.corners(cells.subList(last + 1, cells.size())), after));
    }

    /** The wires that hang somewhere near a box, in blocks. */
    static List<Wire> hanging(Level level, AABB box) {
        CellBox cells = cells(box);
        return wiresNear(level, cells).stream().filter(wire -> wire.spans().stream().anyMatch(span -> !span.bounds().clip(cells).isEmpty())).toList();
    }

    /** The cells that a box touches, in blocks. */
    static CellBox cells(AABB box) {
        return new CellBox(Mth.floor(box.minX * Cell.PER_BLOCK), Mth.floor(box.minY * Cell.PER_BLOCK), Mth.floor(box.minZ * Cell.PER_BLOCK),
                Mth.ceil(box.maxX * Cell.PER_BLOCK), Mth.ceil(box.maxY * Cell.PER_BLOCK), Mth.ceil(box.maxZ * Cell.PER_BLOCK));
    }

    /** Breaks what hangs in a box. */
    static void snap(ServerLevel level, AABB box) {
        CellBox cells = cells(box);
        for (Wire wire : hanging(level, box)) for (Span span : wire.spans()) {
            if (span.cells().stream().noneMatch(cell -> !CellBox.between(cell, cell).clip(cells).isEmpty())) continue;
            Set<Cell> way = new HashSet<>(span.cells());
            way.remove(span.from());
            way.remove(span.to());
            cut(level, wire, way::contains);
            double[] middle = span.at(0.5);
            level.playSound(null, middle[0] / Cell.PER_BLOCK, middle[1] / Cell.PER_BLOCK, middle[2] / Cell.PER_BLOCK, SoundEvents.LEASH_KNOT_BREAK, SoundSource.BLOCKS, 0.8f, 0.8f);
            break;
        }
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

    /** A wire of a site that turns about its lowest corner and goes here. No two wires in a world have the same id. */
    public static Wire moved(Wire wire, UUID id, int quarters, BlockKey origin) {
        return new Wire(id, wire.type(), wire.bus(), moved(wire.a(), quarters, origin), moved(wire.b(), quarters, origin), wire.capacity(), wire.corners().stream().map(cell -> cell.turned(quarters).plus(origin)).toList());
    }

    private static PortKey moved(PortKey port, int quarters, BlockKey origin) { return new PortKey(port.block().turned(quarters).plus(origin), port.port()); }

    /** Puts wires into one chunk while the world is being made. Each chunk that they reach has to get them too, with the same ids. */
    public static void generate(WorldGenLevel level, ChunkPos at, List<Wire> wires) {
        List<Wire> here = wires.stream().filter(wire -> chunks(wire).contains(at)).toList();
        if (here.isEmpty()) return;
        ChunkAccess chunk = level.getChunk(at.x, at.z);
        List<Wire> all = new ArrayList<>(chunk.getData(WireStorage.WIRES));
        all.addAll(here);
        chunk.setData(WireStorage.WIRES, List.copyOf(all));
        // A command can also place a building in chunks that are already there
        if (level instanceof ServerLevel server) here.forEach(LevelNetwork.of(server).bus::add);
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
        private final Set<Cell> wires = new HashSet<>(), ports = new HashSet<>();

        WorldSpace(Level level, List<Wire> near) {
            this.level = level;
            near.forEach(wire -> wires.addAll(wire.cells()));
        }

        /** Keeps the other ports of a machine free for their own wires. */
        void avoid(Level level, PortKey end) {
            if (level.getBlockEntity(Convert.pos(end.block())) instanceof MachineBlockEntity machine)
                machine.ports().stream().filter(port -> !port.name().equals(end.port())).forEach(port -> ports.add(port.cell(end.block())));
        }

        @Override
        public boolean reserved(Cell cell) { return ports.contains(cell); }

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
