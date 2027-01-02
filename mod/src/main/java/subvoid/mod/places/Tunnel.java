package subvoid.mod.places;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.IntBinaryOperator;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Wire;
import subvoid.mod.Convert;
import subvoid.mod.content.Router;
import subvoid.mod.wiring.Wiring;

/**
 * Old tunnels that nobody lists anymore, where other worlds have caves. Two or three shafts lead down to them. Below, ways that bend and fall join rooms, and some end where the roof came down.
 *
 * <p>There is no light. A generator without fuel hangs on one line with all lamps, and somewhere the line is torn.
 */
public final class Tunnel extends Structure {
    public static final MapCodec<Tunnel> CODEC = simpleCodec(Tunnel::new);
    static final String FOLDER = "tunnel";
    /** Blocks of ground over everything, at least. */
    static final int COVER = 7;

    private static final List<String> SIDES = List.of("north", "east", "south", "west");
    private static final int[] DX = {0, 1, 0, -1}, DZ = {-1, 0, 1, 0};
    private static final String POWER = "power";
    private static final List<String> MUST = List.of(POWER, "quarters", "store"), MAY = List.of("crossing", "cistern", "works"), HEADS = List.of("head_vent", "head_shed", "head_pit");

    private static final int TRIES = 60;
    /** How far from the middle rooms can be, and how far from one to the next. Minecraft only looks for a place within eight chunks of its middle. */
    private static final int REACH = 50, NEAR = 27, FAR = 40;
    /** How close a way may come to a room that it does not lead to, and to another way. */
    private static final int AROUND = 5, BESIDE = 9;
    /** Blocks up for each block ahead. Steps are half a block high. */
    private static final double STEEP = 0.17;
    /** How sharp a way may turn, in blocks from the middle of the bend. */
    private static final double BEND = 7;
    /** Blocks from the floor of a way to the top of its roof. */
    private static final int TALL = 5;
    private static final int FLIGHT = 3, FEWEST = 4, MOST = 15, SHAFT = 7, HEAD = 7, UNEVEN = 6, DEEPEST = -112;
    private static final int LAMPS = 11;
    /** Of a hundred: how many tunnels have a third shaft, how many doors without a way have one that ends, how many ways are half buried, and how many tunnels have a second torn wire. */
    private static final int THIRD = 40, ENDS = 75, BURIED = 30, TORN = 35;

    public Tunnel(StructureSettings settings) { super(settings); }

    @Override public StructureType<?> type() { return Places.TUNNEL.get(); }

    /** Which way a door of a room leads, and where the way begins. */
    private record Mouth(int side, int x, int z, int below) {
        int[] ahead(int far) { return new int[] {x + DX[side] * far, z + DZ[side] * far}; }
    }

    /** A room, or the foot of a shaft. */
    private static final class Room {
        final String part;
        final int x, z, quarters;
        final List<Mouth> doors = new ArrayList<>(), used = new ArrayList<>();
        final BoundingBox box;
        final boolean shaft;
        /** How far the doors are over its lowest block. */
        final int sunk;
        /** Height of the floor at its doors. */
        int floor;
        int flights;

        Room(String part, int x, int z, int quarters) {
            this.part = part;
            this.x = x;
            this.z = z;
            this.quarters = quarters;
            shaft = part.equals("shaft_foot");
            Part drawn = Part.get(FOLDER + "/" + part);
            BlockKey size = drawn.size();
            Plan.Spot spot = spot(0);
            for (Part.Mark gap : drawn.gaps()) {
                BlockKey at = spot.in(gap.at());
                int side = (SIDES.indexOf(gap.name()) + quarters) % 4;
                // The first block outside
                doors.add(new Mouth(side, at.x() + DX[side], at.z() + DZ[side], gap.at().y() - 1));
            }
            sunk = doors.getFirst().below;
            box = PartPiece.box(Convert.pos(spot.at()), size, quarters);
        }

        Plan.Spot spot(int y) {
            BlockKey size = Part.get(FOLDER + "/" + part).size();
            boolean turned = quarters % 2 == 1;
            return new Plan.Spot(FOLDER + "/" + part, Deep.turned(x - (turned ? size.z() : size.x()) / 2, y, z - (turned ? size.x() : size.z()) / 2, size, quarters), quarters);
        }

        int top() { return Part.get(FOLDER + "/" + part).size().y() - 1 - sunk; }
    }

    /** A way between two rooms, or one that ends, and then the second is null. */
    private record Way(Room from, @Nullable Room to, int[] x, int[] z, List<Bore.Point> points) {
        double length() { return points.getLast().along(); }

        Bore.Curve curve(int end, List<Bore.Fall> falls) { return new Bore.Curve(x, z, from.floor, to == null ? end : to.floor, falls); }
    }

    /** What stands over a shaft. */
    private record Head(Plan.Spot spot, BoundingBox box) {}

    /** All of it. Places count from the corner, and heights are those of the world. */
    record Layout(BlockPos corner, Plan plan, List<BoundingBox> heads) {}

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        RandomSource random = context.random();
        Layout layout = layout(Siting.ground(context), context.chunkPos().getMiddleBlockX(), context.chunkPos().getMiddleBlockZ(), context.chunkGenerator().getSeaLevel(), random);
        if (layout == null) return Optional.empty();
        long seed = random.nextLong();
        return Optional.of(new GenerationStub(layout.heads.getFirst().getCenter().atY(layout.heads.getFirst().minY()), builder -> pieces(layout, RandomSource.create(seed)).forEach(builder::addPiece)));
    }

    /** All pieces, with the ground around each shaft before what stands there. */
    static List<StructurePiece> pieces(Layout layout, RandomSource random) {
        BlockKey corner = Convert.key(layout.corner);
        RandomSource wiring = RandomSource.create(random.nextLong());
        List<Wire> wires = Outline.wanted() ? List.of() : Joiner.join(layout.plan, wiring).stream().map(wire -> Wiring.moved(wire, wire.id(), 0, corner)).toList();
        int wall = random.nextInt(PartPiece.WALLS.size()), region = Router.region(layout.corner);
        long seed = random.nextLong();
        List<StructurePiece> pieces = new ArrayList<>();
        for (Plan.Spot spot : layout.plan.spots()) pieces.add(new PartPiece(spot.part(), Convert.pos(spot.at().plus(corner)), spot.quarters(), wall, seed, layout.plan.strength(), 0, region, Atlas.NOWHERE));
        BoundingBox all = BoundingBox.encapsulatingBoxes(pieces.stream().map(StructurePiece::getBoundingBox)::iterator).orElseThrow();
        for (int i = layout.heads.size() - 1; i >= 0; i--) {
            BoundingBox head = layout.heads.get(i);
            // The first one has the wires, so it has to reach everything
            pieces.addFirst(new GroundPiece(head, head.minY(), false, i == 0 ? wires : List.of(), i == 0 ? all : head));
        }
        return pieces;
    }

    /** @param ground height of the highest block of ground
     * @return null if nothing fits here */
    static @Nullable Layout layout(IntBinaryOperator ground, int middleX, int middleZ, int water, RandomSource random) {
        for (int i = 0; i < TRIES; i++) {
            Layout layout = new Planner(ground, middleX, middleZ, water, random).plan();
            if (layout != null) return layout;
        }
        return null;
    }

    private static final class Planner {
        final IntBinaryOperator ground;
        final int middleX, middleZ, water;
        final RandomSource random;
        final List<Room> rooms = new ArrayList<>();
        final List<Way> ways = new ArrayList<>();
        final List<Head> heads = new ArrayList<>();

        Planner(IntBinaryOperator ground, int middleX, int middleZ, int water, RandomSource random) {
            this.ground = ground;
            this.middleX = middleX;
            this.middleZ = middleZ;
            this.water = water;
            this.random = random;
        }

        private record Spot(String part, int x, int z) {}

        @Nullable Layout plan() {
            // The order of the rooms is random, and both ends are shafts
            List<String> names = new ArrayList<>(MUST);
            names.addAll(Plan.shuffled(MAY, random).subList(0, 1 + random.nextInt(2)));
            names = new ArrayList<>(Plan.shuffled(names, random));
            names.addFirst("shaft_foot");
            names.addLast("shaft_foot");
            List<Spot> spots = walk(names);
            if (spots == null) return null;
            for (int i = 0; i < spots.size(); i++) if (!stand(spots.get(i), i > 0 ? spots.get(i - 1) : null, i + 1 < spots.size() ? spots.get(i + 1) : null)) return null;
            for (int i = 1; i < rooms.size(); i++) if (!join(rooms.get(i - 1), i == 1 ? 0 : 1, rooms.get(i), 0)) return null;
            if (random.nextInt(100) < THIRD) third();
            int main = ways.size();
            for (Room room : List.copyOf(rooms)) for (Mouth door : room.doors) if (!room.used.contains(door) && random.nextInt(100) < ENDS) end(room, door);
            if (!sink() || !rise()) return null;
            return build(main);
        }

        /** Where the rooms are, one after the other, in a line that bends. */
        private @Nullable List<Spot> walk(List<String> names) {
            List<Spot> spots = new ArrayList<>();
            double heading = random.nextDouble() * 2 * Math.PI;
            double x = -Math.cos(heading) * REACH * 0.9, z = -Math.sin(heading) * REACH * 0.9;
            heading += (random.nextDouble() - 0.5) * 1.6;
            for (String name : names) {
                Spot at = new Spot(name, middleX + (int) Math.round(x), middleZ + (int) Math.round(z));
                if (Math.abs(x) > REACH || Math.abs(z) > REACH || spots.stream().anyMatch(other -> Math.hypot(other.x - at.x, other.z - at.z) < NEAR - 1)) return null;
                spots.add(at);
                double far = NEAR + random.nextInt(FAR - NEAR - 3);
                heading += (random.nextDouble() - 0.5) * 1.9;
                x += Math.cos(heading) * far;
                z += Math.sin(heading) * far;
            }
            return spots;
        }

        /** Turns a room so that its doors lead to where the ways go. They are the first ones in its list after that. */
        private boolean stand(Spot at, @Nullable Spot before, @Nullable Spot after) {
            Room best = null;
            Mouth in = null, out = null;
            double most = 0.3;
            int turn = random.nextInt(4);
            for (int i = 0; i < 4; i++) {
                Room room = new Room(at.part, at.x, at.z, (turn + i) % 4);
                for (Mouth a : room.doors) for (Mouth b : room.doors) {
                    if (before != null && after != null && a == b) continue;
                    double one = before == null ? 1 : toward(a, at, before), other = after == null ? 1 : toward(b, at, after), score = Math.min(one, other) + 0.2 * (one + other);
                    if (score <= most) continue;
                    most = score;
                    best = room;
                    in = a;
                    out = b;
                }
            }
            if (best == null) return false;
            if (before != null) best.used.add(in);
            if (after != null) best.used.add(out);
            rooms.add(best);
            return true;
        }

        private static double toward(Mouth door, Spot from, Spot to) { return (DX[door.side] * (to.x - from.x) + DZ[door.side] * (to.z - from.z)) / Math.hypot(to.x - from.x, to.z - from.z); }

        /** @param a which of its used doors it is */
        private boolean join(Room from, int a, Room to, int b) {
            Mouth out = from.used.get(a), in = to.used.get(b);
            int handle = (int) Math.clamp(0.42 * Math.hypot(out.x - in.x, out.z - in.z), 5, 15);
            return add(from, to, out, out.ahead(handle), in.ahead(handle), new int[] {in.x, in.z});
        }

        private boolean add(Room from, @Nullable Room to, Mouth out, int[] second, int[] third, int[] last) {
            int[] x = {out.x, second[0], third[0], last[0]}, z = {out.z, second[1], third[1], last[1]};
            Way way = new Way(from, to, x, z, new Bore.Curve(x, z, 0, 0, List.of()).points());
            if (way.length() < 8 || !clear(way)) return false;
            ways.add(way);
            return true;
        }

        /** Whether a way bends gently and comes close to nothing but its own rooms. */
        private boolean clear(Way way) {
            List<Bore.Point> points = way.points;
            for (int i = 4; i < points.size() - 4; i += 2) {
                Bore.Point a = points.get(i - 4), b = points.get(i), c = points.get(i + 4);
                double turn = Math.abs(Math.atan2((b.x() - a.x()) * (c.z() - b.z()) - (b.z() - a.z()) * (c.x() - b.x()), (b.x() - a.x()) * (c.x() - b.x()) + (b.z() - a.z()) * (c.z() - b.z())));
                if (turn > (c.along() - a.along()) / 2 / BEND) return false;
            }
            for (Bore.Point point : points) {
                for (Room room : rooms) {
                    boolean own = room == way.from && point.along() < AROUND || room == way.to && point.along() > way.length() - AROUND;
                    int around = room == way.from || room == way.to ? 3 : AROUND;
                    BoundingBox box = room.box;
                    if (!own && point.x() > box.minX() - around && point.x() < box.maxX() + around && point.z() > box.minZ() - around && point.z() < box.maxZ() + around) return false;
                }
                for (Way other : ways) for (int i = 0; i < other.points.size(); i += 4) if (Math.hypot(other.points.get(i).x() - point.x(), other.points.get(i).z() - point.z()) < BESIDE) return false;
            }
            return true;
        }

        /** One more shaft at a door that leads nowhere yet. */
        private void third() {
            for (Room room : Plan.shuffled(rooms, random)) for (Mouth door : room.doors) {
                if (room.used.contains(door) || room.shaft) continue;
                for (int i = 0; i < 8; i++) {
                    int far = NEAR - 4 + random.nextInt(14), aside = random.nextInt(25) - 12;
                    int x = door.x + DX[door.side] * far + DZ[door.side] * aside, z = door.z + DZ[door.side] * far + DX[door.side] * aside;
                    if (Math.abs(x - middleX) > REACH || Math.abs(z - middleZ) > REACH || rooms.stream().anyMatch(other -> Math.hypot(other.x - x, other.z - z) < NEAR - 1)) continue;
                    int size = rooms.size();
                    if (!stand(new Spot("shaft_foot", x, z), new Spot("", door.x, door.z), null)) continue;
                    Room foot = rooms.getLast();
                    // Another way may already be where it would stand
                    BoundingBox box = foot.box.inflatedBy(AROUND);
                    boolean free = ways.stream().flatMap(way -> way.points.stream()).noneMatch(point -> box.isInside((int) point.x(), box.minY(), (int) point.z()));
                    room.used.add(door);
                    if (free && join(room, room.used.size() - 1, foot, 0)) return;
                    room.used.remove(door);
                    while (rooms.size() > size) rooms.removeLast();
                }
            }
        }

        /** A way that ends under rubble. */
        private void end(Room room, Mouth door) {
            if (room.shaft) return;
            for (int i = 0; i < 6; i++) {
                int far = 14 + random.nextInt(12), aside = random.nextInt(far) - far / 2;
                int[] last = {door.x + DX[door.side] * far + DZ[door.side] * aside, door.z + DZ[door.side] * far + DX[door.side] * aside};
                if (!add(room, null, door, door.ahead(far / 2), new int[] {last[0] - DX[door.side] * 5 - DZ[door.side] * aside / 4, last[1] - DZ[door.side] * 5 - DX[door.side] * aside / 4}, last)) continue;
                room.used.add(door);
                return;
            }
        }

        /** Brings everything so far down that there is ground over it, without a way that is too steep. */
        private boolean sink() {
            for (Room room : rooms) {
                int low = Integer.MAX_VALUE;
                for (int x = room.box.minX() - 2; x <= room.box.maxX() + 2; x += 4) for (int z = room.box.minZ() - 2; z <= room.box.maxZ() + 2; z += 4) low = Math.min(low, ground.applyAsInt(x, z));
                room.floor = low - COVER - Math.max(room.top(), TALL);
            }
            for (int i = 0; i < 2 * rooms.size(); i++) for (Way way : ways) {
                int slope = (int) (way.length() * STEEP);
                if (way.to != null) {
                    way.from.floor = Math.min(way.from.floor, way.to.floor + slope);
                    way.to.floor = Math.min(way.to.floor, way.from.floor + slope);
                }
                List<Bore.Point> points = way.curve(way.from.floor, List.of()).points();
                int over = points.stream().mapToInt(point -> Math.ceilDiv(point.floor(), 2) + TALL + COVER - ground.applyAsInt((int) Math.round(point.x()), (int) Math.round(point.z()))).max().orElse(0);
                if (over <= 0) continue;
                way.from.floor -= over;
                if (way.to != null) way.to.floor -= over;
            }
            for (Way way : ways) {
                if (way.to != null && Math.abs(way.from.floor - way.to.floor) > way.length() * STEEP + 1) return false;
                if (way.curve(way.from.floor, List.of()).points().stream().anyMatch(point -> Math.ceilDiv(point.floor(), 2) + TALL + COVER > ground.applyAsInt((int) Math.round(point.x()), (int) Math.round(point.z())))) return false;
            }
            return rooms.stream().allMatch(room -> room.floor - room.sunk > DEEPEST);
        }

        /** Puts something over each shaft, on ground that is level enough. */
        private boolean rise() {
            List<String> kinds = Plan.shuffled(HEADS, random);
            for (Room foot : rooms) {
                if (!foot.shaft) continue;
                String part = Ruin.FOLDER + "/" + kinds.get(heads.size() % kinds.size());
                int quarters = random.nextInt(4);
                BlockKey at = new BlockKey(-HEAD, 0, -HEAD).turned(quarters);
                BoundingBox box = PartPiece.box(new BlockPos(foot.x + at.x(), 0, foot.z + at.z()), Part.get(part).size(), quarters);
                List<Integer> heights = new ArrayList<>();
                for (int x = box.minX() - 1; x <= box.maxX() + 1; x += 4) for (int z = box.minZ() - 1; z <= box.maxZ() + 1; z += 4) heights.add(ground.applyAsInt(x, z));
                heights.sort(null);
                if (heights.getFirst() < water + 2 || heights.getLast() - heights.getFirst() > UNEVEN) return false;
                foot.flights = Math.round((heights.get(heights.size() / 2) - foot.floor) / (float) FLIGHT);
                if (foot.flights < FEWEST || foot.flights > MOST) return false;
                int floor = foot.floor + FLIGHT * foot.flights;
                if (heads.stream().anyMatch(head -> head.box.inflatedBy(2 * GroundPiece.SLOPE, 400, 2 * GroundPiece.SLOPE).intersects(box))) return false;
                heads.add(new Head(new Plan.Spot(part, new BlockKey(foot.x + at.x(), floor, foot.z + at.z()), quarters), box.moved(0, floor, 0)));
            }
            return true;
        }

        private Layout build(int main) {
            Plan.Builder b = new Plan.Builder(FOLDER);
            List<BoundingBox> all = new ArrayList<>();
            rooms.forEach(room -> all.add(room.box));
            heads.forEach(head -> all.add(head.box));
            for (Way way : ways) for (Bore.Point point : way.points) all.add(new BoundingBox(new BlockPos((int) point.x(), 0, (int) point.z())).inflatedBy(6));
            BoundingBox whole = BoundingBox.encapsulatingBoxes(all).orElseThrow();
            int west = whole.minX(), north = whole.minZ(), bottom = rooms.stream().mapToInt(room -> room.floor).min().orElseThrow() - 4, top = rooms.stream().mapToInt(room -> room.floor).max().orElseThrow() + TALL + 2;
            List<Bore.Curve> curves = new ArrayList<>();
            for (int i = 0; i < ways.size(); i++) {
                Way way = ways.get(i);
                int length = (int) way.length(), end = way.from.floor - random.nextInt(3);
                List<Bore.Fall> falls = way.to == null ? List.of(new Bore.Fall(length - 2, true)) : length > 24 && random.nextInt(100) < BURIED ? List.of(new Bore.Fall(length / 3 + random.nextInt(length / 3), false)) : List.of();
                curves.add(way.curve(end, falls).moved(-west, -bottom, -north));
            }
            Bore.Style style = Bore.Style.values()[random.nextInt(Bore.Style.values().length)];
            String bore = Bore.name(style, random.nextInt(1_000_000), new BlockKey(whole.getXSpan(), top - bottom, whole.getZSpan()), curves);
            b.put(bore, new BlockKey(0, bottom, 0), 0);
            int[] numbers = new int[rooms.size()];
            for (int i = 0; i < numbers.length; i++) {
                Room room = rooms.get(i);
                Plan.Spot spot = room.spot(room.floor - room.sunk);
                numbers[i] = b.put(spot.part(), shifted(spot.at(), west, north), spot.quarters());
                for (Mouth door : room.doors) if (!room.used.contains(door)) plug(b, room, door, west, north);
                if (room.shaft) shaft(b, room, west, north);
            }
            for (Head head : heads) b.put(head.spot.part(), shifted(head.spot.at(), west, north), head.spot.quarters());
            // The floor over a shaft belongs on top of that of the building
            for (Room room : rooms) if (room.shaft) b.put(FOLDER + "/shaft_top", centered(room, room.floor + FLIGHT * room.flights, room.quarters + room.flights - 1, west, north), (room.quarters + room.flights - 1) % 4);
            lamps(b, bore, curves, bottom, numbers, main);
            return new Layout(new BlockPos(west, 0, north), b.plan(Puzzle.EASIEST, new BlockKey(whole.getXSpan(), 400, whole.getZSpan())), heads.stream().map(Head::box).toList());
        }

        private static BlockKey shifted(BlockKey at, int west, int north) { return new BlockKey(at.x() - west, at.y(), at.z() - north); }

        private static BlockKey centered(Room room, int y, int quarters, int west, int north) { return Deep.turned(room.x - SHAFT / 2 - west, y, room.z - SHAFT / 2 - north, new BlockKey(SHAFT, 1, SHAFT), quarters % 4); }

        private void plug(Plan.Builder b, Room room, Mouth door, int west, int north) {
            boolean flat = door.side % 2 == 0;
            int x = door.x - DX[door.side], z = door.z - DZ[door.side];
            b.put(FOLDER + "/plug", Deep.turned(x - (flat ? 1 : 0) - west, room.floor + 1, z - (flat ? 0 : 1) - north, new BlockKey(3, 3, 1), flat ? 0 : 1), flat ? 0 : 1);
        }

        /** Each flight of stairs is a quarter turn further than the one below it. The first is in the piece of the foot. */
        private void shaft(Plan.Builder b, Room foot, int west, int north) {
            for (int i = 1; i < foot.flights; i++) b.put(FOLDER + "/shaft_flight", centered(foot, foot.floor + 1 + FLIGHT * i, foot.quarters + i, west, north), (foot.quarters + i) % 4);
        }

        /** One line with all lamps, from the first shaft to the last, and what else hangs on it. */
        private void lamps(Plan.Builder b, String bore, List<Bore.Curve> curves, int bottom, int[] numbers, int main) {
            Part drawn = Part.get(bore);
            List<int[]> line = new ArrayList<>();
            for (int i = 0; i < ways.size(); i++) {
                Way way = ways.get(i);
                int before = numbers[rooms.indexOf(way.from)];
                Bore.Curve curve = curves.get(i);
                List<Bore.Point> points = curve.points();
                double length = points.getLast().along(), stop = way.to == null ? length - 9 : length - 4;
                int count = (int) Math.max(1, Math.round((stop - 4) / LAMPS));
                for (int j = 0; j < count; j++) {
                    double along = 4 + (stop - 4) * (j + 0.5) / count;
                    if (curve.falls().stream().anyMatch(fall -> Math.abs(fall.at() - along) < 4)) continue;
                    Bore.Point at = points.stream().filter(point -> point.along() >= along).findFirst().orElseThrow();
                    BlockKey ceiling = Bore.ceiling(drawn, at);
                    if (ceiling == null) continue;
                    boolean flat = Math.abs(points.getLast().x() - points.getFirst().x()) > Math.abs(points.getLast().z() - points.getFirst().z());
                    int lamp = b.put(FOLDER + "/lamp", new BlockKey(ceiling.x(), ceiling.y() + bottom, ceiling.z()), flat ? 1 : 0);
                    line.add(new int[] {before, lamp, i});
                    before = lamp;
                }
                if (way.to != null) line.add(new int[] {before, numbers[rooms.indexOf(way.to)], i});
                else if (length > 16) {
                    Bore.Point at = points.stream().filter(point -> point.along() >= length - 8).findFirst().orElseThrow();
                    b.put(FOLDER + "/find", new BlockKey((int) Math.round(at.x()), Math.ceilDiv(at.floor(), 2) + 1 + bottom, (int) Math.round(at.z())), random.nextInt(4));
                }
            }
            // Only between rooms, so that it matters
            List<Integer> torn = Plan.shuffled(IntStream.range(0, line.size()).filter(i -> line.get(i)[2] < main && ways.get(line.get(i)[2]).to != null).boxed().toList(), random).subList(0, random.nextInt(100) < TORN ? 2 : 1);
            for (int i = 0; i < line.size(); i++) b.join(line.get(i)[0], line.get(i)[1], torn.contains(i));
        }
    }
}
