package subvoid.mod.content;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Chain;
import subvoid.mod.Convert;

/** The chains that end in one block. */
public final class Chains {
    /** The setting of a site. */
    static final String SETTING = "chain";
    private static final String TAG = "chains";
    private static final int LOOK_TICKS = 20;
    /** How far apart the places are where a chain looks for something in its way, in blocks. */
    private static final double STEP = 0.2;
    /** How far out of line two wheels can be. Those in gearboxes are not in the middle of their block. */
    private static final double SLACK = 0.25;

    /** The other end, from here. */
    public record End(BlockPos way, int wheel) {}

    private final Map<Integer, End> ends = new TreeMap<>();

    /** The far end of the chain on this wheel, or null. */
    public @Nullable End end(int wheel) { return ends.get(wheel); }

    public boolean on(int wheel) { return ends.containsKey(wheel); }

    /** The wheels here whose chains are looked after and drawn from this end. */
    public List<Integer> first() { return ends.keySet().stream().filter(this::first).toList(); }

    private boolean first(int wheel) {
        End end = ends.get(wheel);
        int side = end.way.compareTo(BlockPos.ZERO);
        return side > 0 || side == 0 && wheel < end.wheel;
    }

    /** What the network has to know. Wheels without teeth are left out. */
    static List<Chain.Link> links(Chained machine) {
        List<Chain.Link> links = new ArrayList<>();
        machine.chains().ends.forEach((wheel, end) -> {
            LooseGear gear = machine.wheel(wheel);
            if (gear != null && !gear.stripped()) links.add(new Chain.Link(wheel, machine.port(wheel), Convert.key(end.way), end.wheel, gear.gear.size().teeth));
        });
        return links;
    }

    /** What keeps a chain from starting at this wheel, or nothing. The words are the ends of messages. */
    static String fault(@Nullable Chained machine, int wheel) {
        if (machine == null || machine.wheel(wheel) == null) return "no_wheel";
        return machine.chains().on(wheel) ? "taken" : "";
    }

    /** What keeps a chain from going from one wheel to the other, or nothing. */
    public static String fault(Level level, @Nullable Chained a, int from, @Nullable Chained b, int to) {
        String fault = fault(a, from);
        if (fault.isEmpty()) fault = fault(b, to);
        return fault.isEmpty() ? way(level, a, from, b, to) : fault;
    }

    /** The same for a chain that may be there already. */
    private static String way(Level level, Chained a, int from, Chained b, int to) {
        Direction.Axis axle = a.axle(from);
        BlockPos way = b.getBlockPos().subtract(a.getBlockPos());
        Vec3 along = Vec3.atLowerCornerOf(way).add(b.hub(to)).subtract(a.hub(from));
        if (b.axle(to) != axle || way.get(axle) != 0 || Math.abs(along.get(axle)) > SLACK) return "not_parallel";
        if (way.distSqr(BlockPos.ZERO) > Chain.REACH * Chain.REACH) return "too_far";
        double first = a.wheel(from).radius(), second = b.wheel(to).radius(), length = along.with(axle, 0).length();
        if (length < first + second + 0.02) return "too_close";
        if (way.equals(BlockPos.ZERO)) return a.crowded(from, to) ? "blocked" : "";
        for (Half half : halves(a, from, b, to)) if (a.closed(half.start, half.end) || b.closed(half.end.subtract(Vec3.atLowerCornerOf(way)), half.start.subtract(Vec3.atLowerCornerOf(way)))) return "panel";
        int steps = (int) Math.ceil(length / STEP);
        for (int i = 0; i <= steps; i++) for (Half half : halves(a, from, b, to)) {
            Vec3 point = Vec3.atLowerCornerOf(a.getBlockPos()).add(half.start.lerp(half.end, (double) i / steps));
            BlockPos at = BlockPos.containing(point);
            if (at.equals(a.getBlockPos()) || at.equals(b.getBlockPos()) || !level.isLoaded(at)) continue;
            Vec3 inside = point.subtract(Vec3.atLowerCornerOf(at));
            if (level.getBlockState(at).getCollisionShape(level, at).toAabbs().stream().anyMatch(box -> box.contains(inside))) return "blocked";
        }
        return "";
    }

    /** One side of a chain, in blocks from the corner of the block where it starts. */
    private record Half(Vec3 start, Vec3 end) {}

    /** The two halves touch the wheels on the outside. */
    private static List<Half> halves(Chained a, int from, Chained b, int to) {
        Direction.Axis axle = a.axle(from);
        Vec3 start = a.hub(from), end = Vec3.atLowerCornerOf(b.getBlockPos().subtract(a.getBlockPos())).add(b.hub(to)), out = end.subtract(start).with(axle, 0).normalize().cross(Vec3.ZERO.with(axle, 1));
        double first = a.wheel(from).radius(), second = b.wheel(to).radius();
        return Stream.of(1, -1).map(side -> new Half(start.add(out.scale(side * first)), end.add(out.scale(side * second)))).toList();
    }

    /** Whether a new panel on this machine would be in the way of one of its chains. */
    static boolean cut(Level level, Chained machine) {
        return machine.chains().ends.entrySet().stream().anyMatch(e -> partner(level, machine, e.getKey()) instanceof Chained other && way(level, machine, e.getKey(), other, e.getValue().wheel).equals("panel"));
    }

    /** Puts a chain on two wheels that have room for it. */
    public static void tie(Chained a, int from, Chained b, int to) {
        BlockPos way = b.getBlockPos().subtract(a.getBlockPos());
        a.chains().ends.put(from, new End(way, to));
        b.chains().ends.put(to, new End(BlockPos.ZERO.subtract(way), from));
        a.rechained();
        if (b != a) b.rechained();
    }

    /** The machine at the other end, or null if it is gone or not there at the moment. */
    private static @Nullable Chained partner(Level level, Chained machine, int wheel) {
        End end = machine.chains().ends.get(wheel);
        BlockPos at = machine.getBlockPos().offset(end.way);
        return level.isLoaded(at) && level.getBlockEntity(at) instanceof Chained other && new End(BlockPos.ZERO.subtract(end.way), wheel).equals(other.chains().ends.get(end.wheel)) ? other : null;
    }

    /** Takes the chain off a wheel and off the one at its other end. */
    static void untie(Level level, Chained machine, int wheel) {
        Chained other = partner(level, machine, wheel);
        End end = machine.chains().ends.remove(wheel);
        if (other != null) {
            other.chains().ends.remove(end.wheel);
            if (other != machine) other.rechained();
        }
        machine.rechained();
    }

    /** Takes off every chain here, and drops it. */
    static void drop(Level level, Chained machine) {
        Map<Integer, End> ends = machine.chains().ends;
        // One that ties two wheels in here takes both off the list.
        while (!ends.isEmpty()) snap(level, machine, ends.keySet().iterator().next());
    }

    private static void snap(Level level, Chained machine, int wheel) {
        untie(level, machine, wheel);
        Block.popResource(level, machine.getBlockPos(), Content.CHAIN.toStack());
    }

    /** Snaps chains that lost a wheel or have something in their way. */
    static void inspect(Level level, Chained machine) {
        Map<Integer, End> ends = machine.chains().ends;
        for (int wheel : List.copyOf(ends.keySet())) {
            End end = ends.get(wheel);
            if (end == null || !level.isLoaded(machine.getBlockPos().offset(end.way))) continue;
            Chained other = partner(level, machine, wheel);
            if (other == null) {
                ends.remove(wheel);
                machine.rechained();
            } else if (machine.chains().first(wheel) && (machine.wheel(wheel) == null || other.wheel(end.wheel) == null || !way(level, machine, wheel, other, end.wheel).isEmpty())) snap(level, machine, wheel);
        }
    }

    /** Call each tick, once the machine has the wheels that its site gives it. */
    static void run(MachineBlockEntity machine) {
        Level level = machine.getLevel();
        Chained here = (Chained) machine;
        if (level.getGameTime() % LOOK_TICKS == 0) inspect(level, here);
        if (machine.setting(SETTING).isEmpty()) return;
        List<Chain.Plan> plans;
        try {
            plans = Chain.parse(machine.setting(SETTING));
        } catch (IllegalArgumentException e) {
            // The block editor warns about these.
            plans = List.of();
        }
        for (Chain.Plan plan : plans) {
            BlockPos at = machine.getBlockPos().offset(Convert.pos(plan.way()));
            // The other end may be waiting for its wheels.
            if (!level.isLoaded(at) || level.getBlockEntity(at) instanceof MachineBlockEntity other && !(other.setting("gear") + other.setting("gears")).isEmpty()) return;
        }
        machine.take(SETTING);
        for (Chain.Plan plan : plans) {
            int from = here.named(plan.from());
            if (level.getBlockEntity(machine.getBlockPos().offset(Convert.pos(plan.way()))) instanceof Chained other && here.wheel(from) != null && other.wheel(other.named(plan.to())) != null) {
                int to = other.named(plan.to());
                // A site does not have to say which panels are off for its chains.
                if (here != other) for (Half half : halves(here, from, other, to)) {
                    Vec3 there = Vec3.atLowerCornerOf(Convert.pos(plan.way()));
                    here.open(half.start, half.end);
                    other.open(half.end.subtract(there), half.start.subtract(there));
                }
                if (fault(level, here, from, other, to).isEmpty()) tie(here, from, other, to);
            }
        }
    }

    /** Whether a chain ties what is here to a block that is not among these. */
    static boolean tied(Level level, BlockPos at, Collection<BlockPos> blocks) {
        return level.getBlockEntity(at) instanceof Chained machine && machine.chains().ends.values().stream().anyMatch(end -> !blocks.contains(at.offset(end.way)));
    }

    // Saving

    void write(CompoundTag tag) {
        if (ends.isEmpty()) return;
        ListTag list = new ListTag();
        ends.forEach((wheel, end) -> {
            CompoundTag each = new CompoundTag();
            each.putInt("wheel", wheel);
            each.putLong("way", end.way.asLong());
            each.putInt("to", end.wheel);
            list.add(each);
        });
        tag.put(TAG, list);
    }

    void read(CompoundTag tag) {
        ends.clear();
        each(tag, chain -> ends.put(chain.getInt("wheel"), new End(BlockPos.of(chain.getLong("way")), chain.getInt("to"))));
    }

    private static void each(CompoundTag tag, Consumer<CompoundTag> action) { for (Tag each : tag.getList(TAG, Tag.TAG_COMPOUND)) action.accept((CompoundTag) each); }

    /** What a machine remembers, after a turn. See {@link Turn}. */
    static CompoundTag turned(CompoundTag data, Direction axis, int quarters) {
        if (!data.contains(TAG)) return data;
        CompoundTag turned = data.copy();
        each(turned, chain -> chain.putLong("way", Turn.block(BlockPos.of(chain.getLong("way")), axis, quarters).asLong()));
        return turned;
    }
}
