package subvoid.mod.places;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.mod.Subvoid;

/**
 * All ways of an old tunnel as a single {@link Part}. They bend, rise and fall, so they are not made of pieces but dug along curves. The name of the part says which, so that it can be
 * saved like any other piece.
 */
final class Bore {
    private static final String NAME = Tunnel.FOLDER + "/bore:";
    private static final int KEPT = 12;
    /** How far from its middle a way is open, and how thick its walls are. */
    private static final double HALF = 2.45, WALL = 1.2;
    /** How high it is in the middle, and how high it is where people can stand everywhere. */
    private static final int HIGH = 4, LOW = 2;
    /** How long a heap of rubble is, and how high one is that people can crawl over. */
    private static final double LONG = 2.8, CRAWL = 2.5;
    private static final int RIBS = 6;
    private static final double STEP = 0.4;
    private static final Map<String, Part> DRAWN = new LinkedHashMap<>(KEPT, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Part> eldest) { return size() > KEPT; }
    };

    /** What the walls are. */
    enum Style { LINED, ROCK }

    /** A place where the roof came down.
     * @param at blocks from the start
     * @param shut whether nobody gets through
     */
    record Fall(int at, boolean shut) {}

    /** A place on the way.
     * @param floor height of the highest block of the floor, in halves of a block
     * @param along blocks from the start
     */
    record Point(double x, double z, int floor, double along) {}

    /**
     * One way, which starts at the first place toward the second, and comes from the third to the last.
     *
     * @param x four places
     * @param from height of the floor where it starts
     * @param to height of the floor where it ends
     */
    record Curve(int[] x, int[] z, int from, int to, List<Fall> falls) {
        List<Point> points() {
            List<double[]> all = new ArrayList<>();
            int count = 400;
            double length = 0, next = 0;
            for (int i = 0; i <= count; i++) {
                double t = i / (double) count;
                double[] at = {on(x, t), on(z, t), 0};
                if (i > 0) length += Math.hypot(on(x, t - 1.0 / count) - at[0], on(z, t - 1.0 / count) - at[1]);
                at[2] = length;
                if (length < next && i < count) continue;
                next = length + STEP;
                all.add(at);
            }
            double whole = length;
            return all.stream().map(at -> new Point(at[0], at[1], (int) Math.round(2 * Mth.lerp(Mth.smoothstep(at[2] / whole), from, to)), at[2])).toList();
        }

        private static double on(int[] p, double t) {
            double s = 1 - t;
            return s * s * s * p[0] + 3 * s * s * t * p[1] + 3 * s * t * t * p[2] + t * t * t * p[3];
        }

        Curve moved(int dx, int dy, int dz) { return new Curve(Arrays.stream(x).map(i -> i + dx).toArray(), Arrays.stream(z).map(i -> i + dz).toArray(), from + dy, to + dy, falls); }

        private String write() {
            return Arrays.stream(x).mapToObj(String::valueOf).collect(Collectors.joining(",")) + "," + Arrays.stream(z).mapToObj(String::valueOf).collect(Collectors.joining(",")) + "," + from + "," + to
                    + falls.stream().map(fall -> "," + (fall.shut ? -fall.at : fall.at)).collect(Collectors.joining());
        }

        private static Curve read(String text) {
            int[] all = Arrays.stream(text.split(",")).mapToInt(Integer::parseInt).toArray();
            return new Curve(Arrays.copyOf(all, 4), Arrays.copyOfRange(all, 4, 8), all[8], all[9], Arrays.stream(all).skip(10).mapToObj(at -> new Fall(Math.abs(at), at < 0)).toList());
        }
    }

    private Bore() {}

    /** The name for ways that lie in a box of this size. */
    static String name(Style style, int seed, BlockKey size, List<Curve> curves) {
        return NAME + style.ordinal() + ":" + seed + ":" + size.x() + ":" + size.y() + ":" + size.z() + ":" + curves.stream().map(Curve::write).collect(Collectors.joining(";"));
    }

    static boolean is(String name) { return name.startsWith(NAME); }

    static Part get(String name) {
        synchronized (DRAWN) {
            Part known = DRAWN.get(name);
            if (known != null) return known;
        }
        String[] parts = name.substring(NAME.length()).split(":");
        Part part = new Drawing(Style.values()[Integer.parseInt(parts[0])], Integer.parseInt(parts[1]), new BlockKey(Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), Integer.parseInt(parts[4]))).draw(Arrays.stream(parts[5].split(";")).map(Curve::read).toList());
        synchronized (DRAWN) { DRAWN.put(name, part); }
        return part;
    }

    static void forget() { synchronized (DRAWN) { DRAWN.clear(); } }

    /** The highest free block over the floor here, or null if nobody gets there or something beside it is in the way of a wire. */
    static @Nullable BlockKey ceiling(Part part, Point at) {
        BlockKey found = null;
        int x = (int) Math.round(at.x), z = (int) Math.round(at.z);
        for (int y = Math.floorDiv(at.floor, 2) + 1; part.states().get(new BlockKey(x, y, z)) instanceof BlockState state && (found == null || state.isAir()); y++) if (state.isAir()) found = new BlockKey(x, y, z);
        if (found == null) return null;
        for (Direction side : Direction.Plane.HORIZONTAL) if (!(part.states().get(new BlockKey(x + side.getStepX(), found.y(), z + side.getStepZ())) instanceof BlockState beside) || !beside.isAir()) return null;
        return found;
    }

    private static final class Drawing {
        private record Column(double away, Point point) {}

        final Style style;
        final int seed;
        final BlockKey size;
        final Map<BlockKey, BlockState> states = new HashMap<>();

        Drawing(Style style, int seed, BlockKey size) {
            this.style = style;
            this.seed = seed;
            this.size = size;
        }

        Part draw(List<Curve> curves) {
            List<Map<BlockKey, Column>> all = curves.stream().map(this::columns).toList();
            // Where two ways meet, both are open
            for (int i = 0; i < curves.size(); i++) for (Map.Entry<BlockKey, Column> column : all.get(i).entrySet()) open(curves.get(i), column.getKey(), column.getValue());
            for (Map<BlockKey, Column> columns : all) columns.forEach(this::close);
            for (Curve curve : curves) if (style == Style.ROCK) ribs(curve);
            List<Part.Placed> blocks = states.entrySet().stream().map(block -> new Part.Placed(block.getKey(), block.getValue(), null)).toList();
            return new Part(size, blocks, Map.copyOf(states), List.of(), List.of(), List.of(), List.of(), Map.of(), List.of());
        }

        /** The place on the way that is closest to each block of the ground. */
        private Map<BlockKey, Column> columns(Curve curve) {
            Map<BlockKey, Column> columns = new HashMap<>();
            List<Point> points = curve.points();
            int far = (int) Math.ceil(HALF + WALL + 1);
            for (Point point : points) for (int x = (int) Math.floor(point.x) - far; x <= point.x + far; x++) for (int z = (int) Math.floor(point.z) - far; z <= point.z + far; z++) {
                // Nothing goes back into the rooms at both ends
                if (behind(x, z, curve.x[0], curve.z[0], curve.x[1], curve.z[1]) || behind(x, z, curve.x[3], curve.z[3], curve.x[2], curve.z[2])) continue;
                double away = Math.hypot(x - point.x, z - point.z);
                BlockKey at = new BlockKey(x, 0, z);
                Column known = columns.get(at);
                if (away <= half(x, z) + WALL && (known == null || away < known.away)) columns.put(at, new Column(away, point));
            }
            return columns;
        }

        private static boolean behind(int x, int z, int fromX, int fromZ, int toX, int toZ) {
            double length = Math.hypot(toX - fromX, toZ - fromZ), ahead = ((x - fromX) * (toX - fromX) + (z - fromZ) * (toZ - fromZ)) / length;
            return ahead < -0.5 && Math.hypot(x - fromX, z - fromZ) < HALF + WALL + 2;
        }

        /** Nobody made the walls of rock even. */
        private double half(int x, int z) { return style == Style.LINED ? HALF : HALF - 0.35 + 1.1 * rough(x, z); }

        private double rough(int x, int z) {
            double u = x / 3.0, v = z / 3.0;
            int i = Mth.floor(u), j = Mth.floor(v);
            return Mth.lerp2(u - i, v - j, luck(i, 77, j), luck(i + 1, 77, j), luck(i, 77, j + 1), luck(i + 1, 77, j + 1));
        }

        private double luck(int x, int y, int z) { return new Random(BlockPos.asLong(x, y, z) * 31 + seed * 7919L).nextDouble(); }

        private void open(Curve curve, BlockKey at, Column column) {
            int floor = Math.floorDiv(column.point.floor, 2);
            double half = half(at.x(), at.z());
            if (column.away > half) return;
            put(at, floor, floorBlock(at, column));
            boolean raised = Math.floorMod(column.point.floor, 2) == 1;
            double heap = heap(curve, at, column.point.along);
            for (int y = 1; y <= HIGH; y++) {
                if (column.away > (y <= LOW ? half : y < HIGH ? half - 0.3 : half - 1.1)) continue;
                BlockKey here = new BlockKey(at.x(), floor + y, at.z());
                if (heap >= y) put(at, floor + y, rubble(here));
                else if (heap >= y - 0.5) put(at, floor + y, Blocks.COBBLESTONE_SLAB.defaultBlockState());
                else if (y == 1 && raised) put(at, floor + y, (style == Style.LINED ? Blocks.STONE_SLAB : Blocks.COBBLESTONE_SLAB).defaultBlockState());
                else put(at, floor + y, Blocks.AIR.defaultBlockState());
            }
        }

        /** How high rubble lies here, in blocks. */
        private double heap(Curve curve, BlockKey at, double along) {
            double most = 0;
            for (Fall fall : curve.falls) {
                double far = (along - fall.at) / LONG, high = (fall.shut ? 7 : 3.6) * Math.exp(-far * far) + (Math.abs(far) < 1.8 ? 0.9 * luck(at.x(), 5, at.z()) - 0.4 : 0);
                most = Math.max(most, Math.min(high, fall.shut ? HIGH + 1 : CRAWL));
            }
            return most;
        }

        private BlockState rubble(BlockKey at) {
            double luck = luck(at.x(), at.y(), at.z());
            return (luck < 0.35 ? Blocks.COBBLESTONE : luck < 0.6 ? Blocks.STONE : luck < 0.8 ? Blocks.GRAVEL : style == Style.LINED ? block("concrete_formwork") : Blocks.ANDESITE).defaultBlockState();
        }

        private BlockState floorBlock(BlockKey at, Column column) {
            double luck = luck(at.x(), 9, at.z());
            if (style == Style.LINED) return (column.away < 0.55 ? block("steel_grating") : luck < 0.12 ? Blocks.GRAVEL : block("concrete")).defaultBlockState();
            return (luck < 0.45 ? Blocks.GRAVEL : luck < 0.75 ? Blocks.COARSE_DIRT : Blocks.STONE).defaultBlockState();
        }

        private static Block block(String name) { return BuiltInRegistries.BLOCK.get(Subvoid.id(name)); }

        /** Walls, a roof, and something below the floor. */
        private void close(BlockKey at, Column column) {
            int floor = Math.floorDiv(column.point.floor, 2);
            boolean rib = Math.abs(column.point.along % (RIBS + 2) - 1) < 0.5;
            for (int y = 0; y <= HIGH + 1; y++) {
                BlockKey here = new BlockKey(at.x(), floor + y, at.z());
                if (!states.containsKey(here)) put(at, floor + y, wall(here, y, rib));
            }
        }

        private BlockState wall(BlockKey at, int high, boolean rib) {
            double luck = luck(at.x(), at.y(), at.z());
            if (style == Style.LINED) return luck < 0.04 ? Blocks.COBBLESTONE.defaultBlockState() : block(rib ? "reinforced_concrete" : high > LOW ? "raw_cast_concrete" : "tie_hole_concrete").defaultBlockState();
            return (luck < 0.72 ? Blocks.STONE : luck < 0.86 ? Blocks.ANDESITE : Blocks.COBBLESTONE).defaultBlockState();
        }

        /** Steel that holds the rock up. */
        private void ribs(Curve curve) {
            List<Point> points = curve.points();
            double length = points.getLast().along, next = RIBS / 2.0;
            for (int i = 1; i < points.size() - 1; i++) {
                Point at = points.get(i);
                double along = at.along;
                if (along < next || along > length - 2) continue;
                next += RIBS;
                if (curve.falls.stream().anyMatch(fall -> Math.abs(fall.at - along) < 2 * LONG)) continue;
                double dx = points.get(i + 1).x - points.get(i - 1).x, dz = points.get(i + 1).z - points.get(i - 1).z, far = Math.hypot(dx, dz);
                boolean across = Math.abs(dz) > Math.abs(dx);
                BlockState beam = block("steel_i_beam").defaultBlockState().setValue(BlockStateProperties.AXIS, across ? Direction.Axis.X : Direction.Axis.Z);
                int floor = Math.floorDiv(at.floor, 2);
                // Straight across, so that the steel fits together
                for (int side = -1; side <= 1; side += 2) for (int out = 0; out <= 4; out++) {
                    int x = (int) Math.round(at.x) + (across ? side * out : 0), z = (int) Math.round(at.z) + (across ? 0 : side * out);
                    BlockKey top = new BlockKey(x, floor + HIGH - 1, z), beyond = new BlockKey(x + (across ? side : 0), floor + 1, z + (across ? 0 : side));
                    boolean free = free(new BlockKey(x, floor + 1, z));
                    if (!free) break;
                    if (free(new BlockKey(x, floor + HIGH, z))) states.put(new BlockKey(x, floor + HIGH, z), beam);
                    if (free(beyond) || far == 0) continue;
                    for (int y = floor + 1; y < floor + HIGH; y++) if (free(new BlockKey(x, y, z))) states.put(new BlockKey(x, y, z), block("steel_h_column").defaultBlockState());
                    if (free(top)) states.put(top, beam);
                }
            }
        }

        private boolean free(BlockKey at) { return states.get(at) instanceof BlockState state && (state.isAir() || state.is(Blocks.COBBLESTONE_SLAB)); }

        private void put(BlockKey at, int y, BlockState state) {
            BlockKey here = new BlockKey(at.x(), y, at.z());
            // The open part of one way wins over the floor of another
            if (state.isAir() || !(states.get(here) instanceof BlockState known) || !known.isAir()) states.put(here, state);
        }
    }
}
