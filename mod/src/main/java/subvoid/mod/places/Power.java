package subvoid.mod.places;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.grid.Line;

/**
 * The high-voltage grid of one group: a yard beside each of its sites, and lines of pylons that join them by the shortest way. Like the {@link Atlas}, it knows all of it without a chunk.
 */
public final class Power {
    /** @param at the middle of its foot, where the legs begin. @param feet the height of the ground under each leg */
    public record Tower(Pylon pylon, BlockPos at, int[] feet) {
        BoundingBox box() { return new BoundingBox(at.getX() - Pylon.REACH, Arrays.stream(feet).min().orElseThrow() - DEEP, at.getZ() - Pylon.REACH, at.getX() + Pylon.REACH, at.getY() + 40 + Pylon.TALLEST, at.getZ() + Pylon.REACH); }
    }

    /** @param at the middle of its slab */
    public record Station(long site, Yard yard, BlockPos at) {
        public BlockPos transformer() { return at.offset(yard.transformer()); }
        BoundingBox box() { return new BoundingBox(at.getX() - Yard.REACH, at.getY(), at.getZ() - Yard.REACH, at.getX() + Yard.REACH, at.getY() + Yard.HEIGHT, at.getZ() + Yard.REACH); }
    }

    /** How far a footing goes into the ground. Rooms under it are deeper. */
    static final int DEEP = 3;
    /** Blocks between the wall of a site and the middle of its yard or its first pylon, which keeps them off the slope around it. */
    private static final int OUT = GroundPiece.SLOPE + Yard.REACH + 2;
    /** From the middle of a yard to its pylon. */
    private static final int BESIDE = 20;
    /** Blocks that lines keep from sites, and the usual way between two pylons. */
    private static final int KEEP = 12, APART = 56;
    /** Room under a cable, in blocks, and how often it looks. */
    private static final int ROOM = 7, LOOK = 6;
    /** Ground that rises more than this under a yard gives way to another place. */
    private static final int STEEP = 7;

    private final Atlas atlas;
    private final List<BoundingBox> sites;
    private final Map<Long, Station> stations = new HashMap<>();
    private final Map<Long, Tower> hubs = new HashMap<>();
    private final List<Tower> towers = new ArrayList<>();
    private final List<Line> lines = new ArrayList<>();
    private final Map<BlockPos, List<Line>> ends = new HashMap<>();
    private final Map<BlockPos, Integer> heights = new HashMap<>();

    Power(Atlas atlas, Atlas.Group group, List<BoundingBox> sites) {
        this.atlas = atlas;
        this.sites = sites;
        Pylon.Kind kind = (group.seed() & 1) == 0 ? Pylon.Kind.PORTAL : Pylon.Kind.DOUBLE;
        for (Atlas.Site site : group.sites()) settle(site, kind);
        connect(kind);
        for (Line line : lines) for (BlockPos end : List.of(line.a(), line.b())) ends.computeIfAbsent(end, at -> new ArrayList<>()).add(line);
    }

    public List<Tower> towers() { return towers; }
    public List<Line> lines() { return lines; }
    public java.util.Collection<Station> stations() { return stations.values(); }
    public @Nullable Station station(long site) { return stations.get(site); }

    /** The cables that end at a clamp. */
    public List<Line> at(BlockPos clamp) { return ends.getOrDefault(clamp, List.of()); }

    private int ground(int x, int z) { return heights.computeIfAbsent(new BlockPos(x, 0, z), at -> atlas.height(x, z)); }

    private int[] feet(int x, int z) { return new int[] {ground(x - Pylon.HALF, z - Pylon.HALF), ground(x + Pylon.HALF, z - Pylon.HALF), ground(x - Pylon.HALF, z + Pylon.HALF), ground(x + Pylon.HALF, z + Pylon.HALF)}; }

    private Tower tower(Pylon.Kind kind, int x, int z, int extra, boolean turned) {
        int[] feet = feet(x, z);
        Pylon pylon = Pylon.of(kind, extra);
        // The footings look out of the ground, and out of the water
        int floor = Math.max(Arrays.stream(feet).max().orElseThrow(), atlas.water()) + 2;
        return new Tower(turned ? pylon.turned() : pylon, new BlockPos(x, floor, z), feet);
    }

    // Where a site is joined

    private record Spot(Direction out, int along, double cost) {}

    /** A yard outside of the wall with a pylon beside it. Places in front of a gate and on a slope are worse. */
    private void settle(Atlas.Site site, Pylon.Kind kind) {
        BoundingBox box = site.ground();
        Station best = null;
        Tower hub = null;
        double least = Double.MAX_VALUE;
        for (Direction out : Direction.Plane.HORIZONTAL) {
            Direction along = out.getClockWise();
            int half = (out.getAxis() == Direction.Axis.X ? box.getZSpan() : box.getXSpan()) / 2, far = (out.getAxis() == Direction.Axis.X ? box.getXSpan() : box.getZSpan()) / 2 + OUT;
            BlockPos middle = box.getCenter().atY(0);
            for (int side = -1; side <= 1; side += 2) for (int shift = Math.max(half - 24, 12); shift <= half + 12; shift += 6) {
                BlockPos yard = middle.relative(out, far).relative(along, side * shift);
                // The pylon is farther from the gate, or farther out
                for (Direction to : List.of(side > 0 ? along : along.getOpposite(), out)) {
                    BlockPos pylon = yard.relative(to, BESIDE);
                    if (blocked(yard, Yard.REACH + GroundPiece.SLOPE) || blocked(pylon, Pylon.REACH + 3)) continue;
                    int[] heights = IntStream.rangeClosed(-1, 1).flatMap(dx -> IntStream.rangeClosed(-1, 1).map(dz -> ground(yard.getX() + 6 * dx, yard.getZ() + 6 * dz))).sorted().toArray(), feet = feet(pylon.getX(), pylon.getZ());
                    int rise = heights[8] - heights[0], slope = Arrays.stream(feet).max().orElseThrow() - Arrays.stream(feet).min().orElseThrow(), low = Math.min(heights[0], Arrays.stream(feet).min().orElseThrow());
                    double cost = rise * (rise > STEEP ? 10 : 1) + slope + 0.3 * Math.abs(heights[4] - site.center().getY()) + Math.max(0, atlas.water() + 1 - low) * 20 + (to == out ? 2 : 0);
                    if (cost >= least) continue;
                    least = cost;
                    best = new Station(site.id(), Yard.of(turn(to)), yard.atY(Math.max(heights[4], atlas.water() + 1)));
                    hub = tower(kind, pylon.getX(), pylon.getZ(), 0, to.getAxis() == Direction.Axis.X);
                }
            }
        }
        if (best == null) return;
        stations.put(site.id(), best);
        hubs.put(site.id(), hub);
    }

    private static Rotation turn(Direction north) {
        return switch (north) {
            case EAST -> Rotation.CLOCKWISE_90;
            case SOUTH -> Rotation.CLOCKWISE_180;
            case WEST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    private boolean blocked(BlockPos at, int reach) { return sites.stream().anyMatch(box -> box.intersects(at.getX() - reach, at.getZ() - reach, at.getX() + reach, at.getZ() + reach)); }

    // Lines between them

    private void connect(Pylon.Kind kind) {
        List<Long> open = new ArrayList<>(hubs.keySet().stream().sorted().toList()), joined = new ArrayList<>();
        if (open.isEmpty()) return;
        joined.add(open.removeFirst());
        List<List<BlockPos>> ways = new ArrayList<>();
        while (!open.isEmpty()) {
            long from = 0, to = 0;
            double least = Double.MAX_VALUE;
            for (long a : joined) for (long b : open) {
                double far = Math.sqrt(hubs.get(a).at.distSqr(hubs.get(b).at));
                if (far >= least) continue;
                least = far;
                from = a;
                to = b;
            }
            open.remove(to);
            joined.add(to);
            ways.add(way(hubs.get(from).at.atY(0), hubs.get(to).at.atY(0)));
        }
        Map<BlockPos, Tower> standing = new HashMap<>();
        for (Tower hub : hubs.values()) standing.put(hub.at.atY(0), hub);
        for (List<BlockPos> way : ways) line(kind, way, standing);
        towers.addAll(standing.values());
        stations.forEach((site, station) -> {
            Tower hub = hubs.get(site);
            hub = standing.get(hub.at.atY(0));
            List<BlockPos> from = sorted(hub, hub.at, station.at);
            for (int i = 0; i < from.size(); i++) lines.add(Line.hang(from.get(i), sorted(station).get(i * 3 / from.size())));
            for (Line line : station.yard.lines()) lines.add(new Line(line.a().offset(station.at), line.b().offset(station.at), line.sag(), false));
        });
    }

    /** The clamps of a yard, from the left to the right of someone who walks there from its pylon. */
    private List<BlockPos> sorted(Station station) {
        Tower hub = hubs.get(station.site);
        return sort(station.yard.clamps().stream().map(station.at::offset).toList(), hub.at, station.at);
    }

    private static List<BlockPos> sorted(Tower tower, BlockPos from, BlockPos to) { return sort(tower.pylon.clamps().stream().map(tower.at::offset).toList(), from, to); }

    private static List<BlockPos> sort(List<BlockPos> clamps, BlockPos from, BlockPos to) {
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        return clamps.stream().sorted(Comparator.comparingDouble(at -> at.getX() * dz - at.getZ() * dx)).toList();
    }

    /** The pylons and cables along a way. */
    private void line(Pylon.Kind kind, List<BlockPos> way, Map<BlockPos, Tower> standing) {
        List<BlockPos> places = new ArrayList<>(List.of(way.getFirst()));
        for (int i = 1; i < way.size(); i++) {
            BlockPos a = way.get(i - 1), b = way.get(i);
            int pieces = Mth.ceil(Math.sqrt(a.distSqr(b)) / APART);
            for (int k = 1; k < pieces; k++) places.add(level(a, b, (double) k / pieces));
            places.add(b);
        }
        int[] extra = new int[places.size()];
        Tower[] row = new Tower[places.size()];
        for (int i = 0; i < row.length; i++) row[i] = stand(kind, places, i, 0, standing);
        // Longer legs where a cable would come too close to the ground
        for (boolean again = true; again;) {
            again = false;
            for (int i = 1; i < row.length; i++) {
                if (room(row[i - 1], row[i]) >= ROOM) continue;
                int low = row[i - 1].at.getY() + extra[i - 1] <= row[i].at.getY() + extra[i] && extra[i - 1] < Pylon.TALLEST && !fixed(places.get(i - 1), standing) ? i - 1 : i;
                if (extra[low] >= Pylon.TALLEST || fixed(places.get(low), standing)) low = low == i ? i - 1 : i;
                if (extra[low] >= Pylon.TALLEST || fixed(places.get(low), standing)) continue;
                extra[low] += Pylon.STEP;
                row[low] = stand(kind, places, low, extra[low], standing);
                again = true;
            }
        }
        for (int i = 0; i < row.length; i++) standing.putIfAbsent(places.get(i), row[i]);
        for (int i = 1; i < row.length; i++) {
            Tower a = row[i - 1], b = row[i];
            List<BlockPos> from = sorted(a, a.at, b.at), to = sorted(b, a.at, b.at);
            for (int k = 0; k < from.size(); k++) lines.add(Line.hang(from.get(k), to.get(k)));
            List<BlockPos> left = sort(a.pylon.peaks().stream().map(a.at::offset).toList(), a.at, b.at), right = sort(b.pylon.peaks().stream().map(b.at::offset).toList(), a.at, b.at);
            for (int k = 0; k < left.size(); k++) lines.add(Line.bare(left.get(k), right.get(k)));
        }
    }

    /** Pylons beside a site stand before the lines do. */
    private static boolean fixed(BlockPos at, Map<BlockPos, Tower> standing) { return standing.containsKey(at); }

    private Tower stand(Pylon.Kind kind, List<BlockPos> places, int i, int extra, Map<BlockPos, Tower> standing) {
        Tower there = standing.get(places.get(i));
        if (there != null) return there;
        BlockPos before = places.get(Math.max(0, i - 1)), after = places.get(Math.min(places.size() - 1, i + 1)), at = places.get(i);
        // The arms go across the line
        boolean turned = Math.abs(after.getX() - before.getX()) > Math.abs(after.getZ() - before.getZ());
        return tower(kind, at.getX(), at.getZ(), extra, turned);
    }

    /** The most level place around a point of the way. */
    private BlockPos level(BlockPos a, BlockPos b, double part) {
        double length = Math.sqrt(a.distSqr(b)), dx = (b.getX() - a.getX()) / length, dz = (b.getZ() - a.getZ()) / length;
        BlockPos best = null;
        double least = Double.MAX_VALUE;
        for (int shift = -6; shift <= 6; shift += 3) {
            BlockPos at = new BlockPos(Mth.floor(a.getX() + part * (b.getX() - a.getX()) + shift * dx), 0, Mth.floor(a.getZ() + part * (b.getZ() - a.getZ()) + shift * dz));
            int[] feet = feet(at.getX(), at.getZ());
            int high = Arrays.stream(feet).max().orElseThrow(), low = Arrays.stream(feet).min().orElseThrow();
            double cost = high - low + 0.1 * Math.abs(shift) + 2 * Math.max(0, atlas.water() - low) - 0.3 * high;
            if (cost >= least) continue;
            least = cost;
            best = at;
        }
        return best;
    }

    /** The least height of a cable above the ground between two pylons. */
    private int room(Tower a, Tower b) {
        BlockPos from = a.at.above(a.pylon.height()), to = b.at.above(b.pylon.height());
        Line line = Line.hang(from, to);
        return line.points(LOOK).stream().mapToInt(point -> Mth.floor(point.y) - ground(Mth.floor(point.x), Mth.floor(point.z))).min().orElseThrow();
    }

    /** The shortest way around all sites, over their corners. */
    private List<BlockPos> way(BlockPos from, BlockPos to) {
        List<BoundingBox> near = sites.stream().filter(box -> box.intersects(Math.min(from.getX(), to.getX()) - 200, Math.min(from.getZ(), to.getZ()) - 200, Math.max(from.getX(), to.getX()) + 200, Math.max(from.getZ(), to.getZ()) + 200)).toList();
        List<BlockPos> places = new ArrayList<>(List.of(from, to));
        int out = KEEP + 3;
        for (BoundingBox box : near) for (int x : new int[] {box.minX() - out, box.maxX() + out}) for (int z : new int[] {box.minZ() - out, box.maxZ() + out}) {
            BlockPos corner = new BlockPos(x, 0, z);
            if (!blocked(corner, KEEP)) places.add(corner);
        }
        double[] far = new double[places.size()];
        Arrays.fill(far, Double.MAX_VALUE);
        int[] back = new int[far.length];
        boolean[] done = new boolean[far.length];
        far[0] = 0;
        for (int round = 0; round < far.length; round++) {
            int next = -1;
            for (int i = 0; i < far.length; i++) if (!done[i] && far[i] < Double.MAX_VALUE && (next < 0 || far[i] < far[next])) next = i;
            if (next < 0 || next == 1) break;
            done[next] = true;
            for (int i = 1; i < far.length; i++) {
                if (done[i]) continue;
                double through = far[next] + Math.sqrt(places.get(next).distSqr(places.get(i))) + 30;
                if (through >= far[i] || !clear(places.get(next), places.get(i), near)) continue;
                far[i] = through;
                back[i] = next;
            }
        }
        if (far[1] == Double.MAX_VALUE) return List.of(from, to);
        List<BlockPos> way = new ArrayList<>();
        for (int at = 1; at != 0; at = back[at]) way.addFirst(places.get(at));
        way.addFirst(from);
        return way;
    }

    private static boolean clear(BlockPos a, BlockPos b, List<BoundingBox> boxes) {
        int steps = Mth.ceil(Math.sqrt(a.distSqr(b)) / 4);
        for (int i = 1; i < steps; i++) {
            double x = Mth.lerp((double) i / steps, a.getX(), b.getX()), z = Mth.lerp((double) i / steps, a.getZ(), b.getZ());
            for (BoundingBox box : boxes) if (x > box.minX() - KEEP && x < box.maxX() + KEEP && z > box.minZ() - KEEP && z < box.maxZ() + KEEP) return false;
        }
        return true;
    }
}
