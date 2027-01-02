package subvoid.mod.places;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.mod.content.Lights;

/**
 * One level under the ground while it is planned. A wide corridor winds from the stairs that come from above to those that go on, with open squares on its way. From it a
 * narrower one goes to each {@link Zone}, and the rooms of the zone gather around its end. Some rooms are behind other rooms.
 *
 * <p>All rooms stand at even places, and are a multiple of four blocks wide with a doorway in the middle of each side, so that every corridor can lead to every door.
 */
final class Level {
    /** Rooms that belong together.
     * @param light the color of the lamps in its corridors
     * @param must rooms that are always there
     * @param may what the others can be
     * @param rooms how many there are in all
     */
    record Zone(String light, List<String> must, List<String> may, int rooms) {}

    /**
     * @param style what the corridors look like
     * @param wild how much the corridors wind, from 0 for long straight ones to 1
     * @param light the color of the lamps along the wide corridor
     * @param bright how bright its lamps are compared to how the pieces are drawn, in percent. What a lamp cannot do by itself its bulb does
     * @param apart walking distance that a lamp in a corridor is for
     * @param small little rooms that fill what is left, each at most once
     */
    record Design(String style, double wild, String light, int bright, int apart, List<Zone> zones, List<String> small) {
        /** How bright a lamp of a piece is on this level, in percent. */
        int light(int own) { return Math.clamp((long) own * bright / 100, 1, 100); }

        /** How strong the bulb of such a lamp has to be, in percent. */
        int bulb(int own) { return Math.max(own * bright / 100, 100); }

        /** Whether some of its lamps are off, see {@link Lights.Light#SPARE}. */
        boolean gloomy() { return bright <= 100; }
    }

    /** One of the doorways of a room.
     * @param x the first of its two blocks in the wall
     * @param side where the wall is, clockwise from the north
     */
    record Door(int x, int z, int side) {
        /** One of its two blocks, that many blocks out of the room. */
        Spot at(int which, int out) {
            boolean flat = side % 2 == 0;
            return new Spot(x + (flat ? which : 0) + DX[side] * out, z + (flat ? 0 : which) + DZ[side] * out);
        }

        /** If this is the other side of the same doorway, in a room next to it. */
        boolean meets(Door other) { return (side + 2) % 4 == other.side && at(0, 1).equals(other.at(0, 0)); }
    }

    /** A block on the ground. */
    record Spot(int x, int z) {
        Spot next(int side) { return new Spot(x + DX[side], z + DZ[side]); }

        int far(Spot other) { return Math.abs(x - other.x) + Math.abs(z - other.z); }
    }

    /** @param turn a quarter turn if it lies along a corridor to the south, so that its wires come out where the corridor goes on
     * @param before the lamp that it gets its power from, or -1 */
    record Lamp(Spot at, String color, int turn, int before) {}

    /** Something in a widening of a corridor, across one, or in the middle of a square. */
    record Prop(String part, int x, int z, int turn) {}

    static final class Room {
        final String part;
        final int x, z, wide, deep, turn;
        final List<Door> doors = new ArrayList<>();
        final Set<Door> open = new HashSet<>();
        /** Whether it is a part of a piece that starts in the level above. */
        boolean there;
        /** The room that one comes through, or null if there is a corridor at the first door. */
        @Nullable Room before;
        @Nullable Door first;

        Room(String part, int x, int z, int wide, int deep, int turn) {
            this.part = part;
            this.x = x;
            this.z = z;
            this.wide = wide;
            this.deep = deep;
            this.turn = turn;
            // Something as big as a hall has two on each side
            for (int side = 0; side < 4; side++) {
                int length = side % 2 == 0 ? wide : deep, count = length / BIG;
                for (int i = 0; i < Math.max(1, count); i++) {
                    int along = count < 2 ? length / 2 - 1 : i * BIG + BIG / 2 - 1;
                    doors.add(new Door(x + (side % 2 == 0 ? along : side == 1 ? wide - 1 : 0), z + (side % 2 == 1 ? along : side == 2 ? deep - 1 : 0), side));
                }
            }
        }

        boolean has(Spot at) { return at.x >= x && at.z >= z && at.x < x + wide && at.z < z + deep; }

        Spot middle() { return new Spot(x + wide / 2, z + deep / 2); }
    }

    private static final int[] DX = {0, 1, 0, -1}, DZ = {-1, 0, 1, 0};
    private static final byte FREE = 0, FULL = 1, WIDE = 2, NARROW = 3;
    /** How wide corridors are, how large a square is, and what stands in its middle. */
    private static final int BROAD = 6, SLIM = 4, SQUARE = 12, MIDDLE = 4;
    /** How wide a cell of a hall is, where the next door is. */
    private static final int BIG = 16;
    /** Every place for a corridor or a room is a multiple of this from the first. */
    private static final int STEP = 2;
    private static final int TRIES = 40;
    /** The shortest and longest way to a zone, and how far apart zones like to be. */
    private static final int NEAR = 12, FAR = 34;
    /** Of a hundred. */
    private static final int BEHIND = 35, SECOND_DOOR = 40, LOOPS = 60;
    /** What a corridor around all of a room with windows is worth, in blocks that it may be farther away. */
    private static final double VIEW = 40;
    private static final int SQUARES = 2, ALCOVES = 7, ALCOVE_WIDE = 4, ALCOVE_DEEP = 2;
    /** Blast doors on each level in corridors of one width, how long a piece with one is, and how far apart they are. */
    private static final int GATES = 2, GATE_LONG = 6, GATES_APART = 16;
    /** The height of a room that leaves space for what is over a gate. */
    private static final int LOW = 7;
    private static final String GATE = "gate_";
    private static final List<String> GATE_KINDS = List.of("armor", "steel");

    private final String folder;
    private final int west, north, wide, deep;
    private final Design design;
    private final RandomSource random;
    private final byte[][] ground;
    private final double[][] noise;
    /** How many blocks north and west of each one are not free, and how many of them are full. */
    private int[][] used, full;
    final List<Room> rooms = new ArrayList<>();
    final List<Lamp> lamps = new ArrayList<>();
    final List<Prop> props = new ArrayList<>();
    /** Blocks of the floor that keep their shape. */
    private final Set<Spot> kept = new HashSet<>(), widened = new HashSet<>(), gated = new HashSet<>();
    private final Map<Spot, String> lights = new HashMap<>();
    private Spot start;

    /** @param folder where the pieces are
     * @param west the lowest corner that anything can have. It is an even number of blocks from the stairs */
    Level(String folder, int west, int north, int wide, int deep, Design design, RandomSource random) {
        this.folder = folder;
        this.west = west;
        this.north = north;
        this.wide = wide;
        this.deep = deep;
        this.design = design;
        this.random = random;
        ground = new byte[deep][wide];
        noise = new double[deep / STEP / 5 + 3][wide / STEP / 5 + 3];
        for (double[] row : noise) for (int i = 0; i < row.length; i++) row[i] = random.nextDouble();
    }

    /** Something that is there before the corridors, like stairs. */
    Room put(String part, int x, int z, int wide, int deep, int turn) {
        Room room = new Room(part, x, z, wide, deep, turn);
        rooms.add(room);
        for (int i = z; i < z + deep; i++) for (int j = x; j < x + wide; j++) ground[i - north][j - west] = FULL;
        used = null;
        return room;
    }

    /** Free ground of this size, or null.
     * @param from what it must not be close to
     * @param around blocks that have to be free around it */
    @Nullable Spot place(int wide, int deep, @Nullable Spot from, int far, int around) {
        for (int i = 0; i < TRIES; i++) {
            Spot at = new Spot(west + STEP * random.nextInt(this.wide / STEP), north + STEP * random.nextInt(this.deep / STEP));
            if (free(at.x - around, at.z - around, wide + 2 * around, deep + 2 * around) && (from == null || new Spot(at.x + wide / 2, at.z + deep / 2).far(from) >= far)) return at;
        }
        return null;
    }

    /**
     * Digs all corridors and puts all rooms beside them.
     *
     * @param up the stairs from above
     * @param goals what the wide corridor has to lead to, in this order
     * @return false if something did not fit
     */
    boolean dig(Room up, List<Room> goals) {
        Door door = up.doors.stream().filter(each -> !starts(each, BROAD).isEmpty()).skip(random.nextInt(2)).findFirst().orElse(null);
        if (door == null) return false;
        open(up, door);
        start = door.at(0, 1);
        List<Spot> from = starts(door, BROAD);
        for (Room goal : goals) {
            // By way of a square, so that it is not the shortest one
            Spot square = square(from.getFirst(), goal);
            if (square != null) {
                List<Spot> path = route(from, BROAD, square::equals);
                if (path != null) {
                    carve(path, BROAD, WIDE);
                    from = List.of(path.getLast());
                    square(path.getLast());
                }
            }
            List<Spot> path = route(from, BROAD, at -> goal.doors.stream().anyMatch(each -> covers(at, BROAD, each)));
            if (path == null) return false;
            carve(path, BROAD, WIDE);
            Spot end = path.getLast();
            open(goal, goal.doors.stream().filter(each -> covers(end, BROAD, each)).findFirst().orElseThrow());
            from = inside(BROAD, WIDE);
        }
        List<Spot> middles = new ArrayList<>();
        for (Zone zone : design.zones) middles.add(branch(middles));
        if (random.nextInt(100) < LOOPS) loop();
        for (int i = 0; i < design.zones.size(); i++) for (String part : design.zones.get(i).must) if (!room(part, middles.get(i))) return false;
        for (int i = 0; i < design.zones.size(); i++) {
            Zone zone = design.zones.get(i);
            List<String> others = Plan.shuffled(zone.may, random);
            for (int j = zone.must.size(); j < zone.rooms; j++) room(others.get((j - zone.must.size()) % others.size()), middles.get(i));
        }
        for (String part : Plan.shuffled(design.small, random)) room(part, middles.get(random.nextInt(middles.size())));
        for (int i = 0; i < design.zones.size(); i++) lights.put(middles.get(i), design.zones.get(i).light);
        doors();
        gates("gate_", BROAD, WIDE);
        gates("gate_slim_", SLIM, NARROW);
        kept.addAll(gated);
        alcoves();
        round();
        lamps();
        return true;
    }

    int west() { return west; }

    int north() { return north; }

    // --- corridors

    /** A place for a square, away from the shortest way to a goal but not far. */
    private @Nullable Spot square(Spot from, Room goal) {
        Spot to = goal.middle();
        int direct = from.far(to);
        for (int i = 0; i < TRIES; i++) {
            Spot at = new Spot(west + STEP * random.nextInt(wide / STEP), north + STEP * random.nextInt(deep / STEP));
            int around = (SQUARE - BROAD) / 2 / STEP * STEP;
            if (at.far(from) >= NEAR && at.far(from) + at.far(to) < direct + FAR && brush(at, BROAD) && free(at.x - around, at.z - around, SQUARE, SQUARE)) return at;
        }
        return null;
    }

    /** Opens the ground around a place of the wide corridor. */
    private void square(Spot at) {
        int around = (SQUARE - BROAD) / 2 / STEP * STEP, x = at.x - around, z = at.z - around;
        if (count(full(), x, z, SQUARE, SQUARE) > 0) return;
        carve(List.of(new Spot(x, z)), SQUARE, WIDE);
        int in = (SQUARE - MIDDLE) / 2;
        props.add(new Prop("square_" + design.style + "_" + (1 + random.nextInt(SQUARES)), x + in, z + in, random.nextInt(4)));
    }

    /** Leads a narrow corridor from the others to where a zone will be, which is not close to those before. */
    private Spot branch(List<Spot> others) {
        List<Spot> from = inside(SLIM, WIDE);
        Spot best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < TRIES; i++) {
            Spot at = new Spot(west + STEP * random.nextInt(wide / STEP), north + STEP * random.nextInt(deep / STEP));
            if (!brush(at, SLIM) || !free(at.x - SLIM, at.z - SLIM, 3 * SLIM, 3 * SLIM)) continue;
            int away = from.stream().mapToInt(at::far).min().orElse(0);
            if (away < NEAR || away > FAR) continue;
            double score = others.stream().mapToInt(at::far).min().orElse(FAR) + random.nextInt(NEAR);
            if (score <= most) continue;
            most = score;
            best = at;
        }
        List<Spot> path = best == null ? null : route(from, SLIM, best::equals);
        if (path == null) return from.stream().max(Comparator.comparingInt(at -> others.stream().mapToInt(at::far).min().orElse(0))).orElse(start);
        carve(path, SLIM, NARROW);
        return best;
    }

    /** Joins two corridors that are close, but far to walk. */
    private void loop() {
        List<Spot> all = new ArrayList<>(inside(SLIM, WIDE));
        all.addAll(inside(SLIM, NARROW));
        for (int i = 0; i < TRIES; i++) {
            Spot from = all.get(random.nextInt(all.size()));
            Map<Spot, Integer> walk = walk(from, Integer.MAX_VALUE);
            Spot to = all.stream().filter(at -> at.far(from) < FAR && walk.getOrDefault(at, 0) > 2 * FAR).findFirst().orElse(null);
            if (to == null) continue;
            List<Spot> path = route(List.of(from), SLIM, to::equals);
            if (path == null || path.size() * STEP > 2 * FAR) continue;
            carve(path, SLIM, NARROW);
            return;
        }
    }

    private boolean brush(Spot at, int size) { return within(at.x, at.z, size, size, 1) && count(full(), at.x, at.z, size, size) == 0; }

    private static boolean covers(Spot at, int size, Door door) {
        Spot a = door.at(0, 1), b = door.at(1, 1);
        return a.x >= at.x && b.x < at.x + size && a.z >= at.z && b.z < at.z + size;
    }

    /** All places where a corridor of this width comes to a door. */
    private List<Spot> starts(Door door, int size) {
        List<Spot> all = new ArrayList<>();
        Spot out = door.at(0, 1);
        for (int x = even(out.x - size, west); x <= out.x; x += STEP) for (int z = even(out.z - size, north); z <= out.z; z += STEP) {
            Spot at = new Spot(x, z);
            if (covers(at, size, door) && brush(at, size)) all.add(at);
        }
        return all;
    }

    private static int even(int at, int from) { return at + Math.floorMod(from - at, STEP); }

    /** All places of a corridor that are at least this wide. */
    private List<Spot> inside(int size, byte kind) {
        List<Spot> all = new ArrayList<>();
        for (int z = north; z + size <= north + deep; z += STEP) for (int x = west; x + size <= west + wide; x += STEP) {
            boolean in = true;
            for (int i = 0; in && i < size * size; i++) in = kind(x + i % size, z + i / size) == kind;
            if (in) all.add(new Spot(x, z));
        }
        return all;
    }

    private record Step(int place, int side, double cost) {}

    /** The best way for a corridor of this width, or null. */
    private @Nullable List<Spot> route(List<Spot> from, int size, Predicate<Spot> goal) {
        int columns = wide / STEP, rows = deep / STEP;
        double[] costs = new double[columns * rows * 4];
        int[] before = new int[costs.length];
        Arrays.fill(costs, Double.POSITIVE_INFINITY);
        Arrays.fill(before, -1);
        PriorityQueue<Step> next = new PriorityQueue<>(Comparator.comparingDouble(Step::cost));
        for (Spot at : from) for (int side = 0; side < 4; side++) {
            int place = (at.z - north) / STEP * columns + (at.x - west) / STEP;
            costs[place * 4 + side] = 0;
            next.add(new Step(place, side, 0));
        }
        double turn = 14 - 11 * design.wild;
        while (!next.isEmpty()) {
            Step step = next.remove();
            int state = step.place * 4 + step.side;
            if (step.cost > costs[state]) continue;
            Spot at = new Spot(west + step.place % columns * STEP, north + step.place / columns * STEP);
            if (goal.test(at)) {
                List<Spot> path = new ArrayList<>();
                for (int i = state; i >= 0; i = before[i]) path.add(new Spot(west + i / 4 % columns * STEP, north + i / 4 / columns * STEP));
                return path.reversed();
            }
            for (int side = 0; side < 4; side++) {
                if (side == (step.side + 2) % 4) continue;
                Spot to = new Spot(at.x + DX[side] * STEP, at.z + DZ[side] * STEP);
                if (!brush(to, size)) continue;
                boolean there = kind(to.x + size / 2, to.z + size / 2) != FREE;
                double cost = step.cost + (there ? 0.7 : 1 + 6 * design.wild * noise(to)) + (side == step.side ? 0 : turn);
                int place = (to.z - north) / STEP * columns + (to.x - west) / STEP;
                if (cost >= costs[place * 4 + side]) continue;
                costs[place * 4 + side] = cost;
                before[place * 4 + side] = state;
                next.add(new Step(place, side, cost));
            }
        }
        return null;
    }

    /** From 0 to 1, and similar for places close to each other. Corridors wind around the high ones. */
    private double noise(Spot at) {
        double x = (at.x - west) / STEP / 5.0, z = (at.z - north) / STEP / 5.0;
        int i = (int) x, j = (int) z;
        double u = x - i, v = z - j;
        return (noise[j][i] * (1 - u) + noise[j][i + 1] * u) * (1 - v) + (noise[j + 1][i] * (1 - u) + noise[j + 1][i + 1] * u) * v;
    }

    private void carve(List<Spot> path, int size, byte kind) {
        for (Spot at : path) for (int i = 0; i < size * size; i++) {
            int x = at.x + i % size - west, z = at.z + i / size - north;
            if (ground[z][x] != WIDE) ground[z][x] = kind;
        }
        used = null;
    }

    // --- rooms

    /** Puts a room beside a corridor or behind another room, as close to its zone as there is room. */
    private boolean room(String name, Spot middle) {
        String part = folder + "/" + name;
        BlockKey size = Part.get(part).size();
        boolean windows = Part.get(part).windows();
        record Choice(Room room, Door door, @Nullable Room before, double score) {}
        Choice best = null;
        boolean behind = random.nextInt(100) < BEHIND;
        for (int turned = 0; turned < (size.x() == size.z() ? 1 : 2); turned++) {
            int across = turned == 0 ? size.x() : size.z(), down = turned == 0 ? size.z() : size.x(), turn = turned + 2 * random.nextInt(2);
            for (int z = north; z + down <= north + deep; z += STEP) for (int x = west; x + across <= west + wide; x += STEP) {
                if (!free(x, z, across, down)) continue;
                int touching = count(used(), x - 1, z - 1, across + 2, down + 2);
                if (touching == 0) continue;
                Spot at = new Spot(x + across / 2, z + down / 2);
                double score = 16.0 * touching / (across + down) - at.far(middle) + random.nextInt(8);
                // What has windows wants to see a corridor
                if (windows) score += VIEW * (touching - count(full(), x - 1, z - 1, across + 2, down + 2)) / (across + down);
                if (best != null && score <= best.score) continue;
                Room room = new Room(part, x, z, across, down, turn);
                Door door = null;
                Room before = null;
                for (Door each : Plan.shuffled(room.doors, random)) {
                    if (floor(each.at(0, 1)) && floor(each.at(1, 1))) {
                        door = each;
                        before = null;
                        break;
                    }
                    if (!behind) continue;
                    for (Room other : rooms) if (!Deep.way(other.part) && other.doors.stream().anyMatch(each::meets)) {
                        door = each;
                        before = other;
                    }
                }
                if (door != null) best = new Choice(room, door, before, score);
            }
        }
        if (best == null) return false;
        Room room = put(part, best.room.x, best.room.z, best.room.wide, best.room.deep, best.room.turn);
        open(room, best.door);
        room.before = best.before;
        if (best.before != null) for (Door door : best.before.doors) if (door.meets(best.door)) best.before.open.add(door);
        return true;
    }

    private static void open(Room room, Door door) {
        room.open.add(door);
        room.first = door;
    }

    /** Some rooms have more than one way in. */
    private void doors() {
        for (Room room : rooms) for (Door door : room.doors) {
            if (floor(door.at(0, 1)) && floor(door.at(1, 1)) && !Deep.way(room.part) && random.nextInt(100) < SECOND_DOOR) room.open.add(door);
            if (!room.open.contains(door)) continue;
            for (int out = 1; out <= 2; out++) for (int i = 0; i < 2; i++) kept.add(door.at(i, out));
        }
    }

    // --- what makes a corridor look less like a box

    /** Puts blast doors across straight stretches of the corridors that are this wide, with room to walk up to them. */
    private void gates(String name, int size, byte kind) {
        for (int i = 0, made = 0; i < 50 * TRIES && made < GATES; i++) {
            Spot at = new Spot(west + random.nextInt(wide), north + random.nextInt(deep));
            boolean flat = random.nextBoolean();
            if (!straight(at, flat, size, kind) || props.stream().anyMatch(prop -> prop.part.startsWith(GATE) && at.far(new Spot(prop.x, prop.z)) < GATES_APART)) continue;
            for (int along = 0; along < GATE_LONG; along++) for (int across = 0; across < size; across++) gated.add(across(at, flat, along, across));
            Spot corner = across(at, flat, 0, -1);
            props.add(new Prop(name + GATE_KINDS.get(random.nextInt(GATE_KINDS.size())), corner.x, corner.z, (flat ? 1 : 0) + 2 * random.nextInt(2)));
            made++;
        }
        kept.addAll(gated);
    }

    /** If only a corridor is here, with a wall on both sides and no doors. What pulls a gate up needs the space over the walls, where a hall would be too high. */
    private boolean straight(Spot at, boolean flat, int size, byte kind) {
        for (int along = -1; along <= GATE_LONG; along++) for (int across = -1; across <= size; across++) {
            Spot spot = across(at, flat, along, across);
            boolean wall = across < 0 || across == size;
            if (wall ? floor(spot) || rooms.stream().anyMatch(room -> room.has(spot) && (room.there || Part.get(room.part).size().y() > LOW)) : kind(spot.x, spot.z) != kind || kept.contains(spot)) return false;
        }
        return true;
    }

    /** A place in a corridor that goes east if it is flat, and south if not. */
    private static Spot across(Spot at, boolean flat, int along, int across) { return new Spot(at.x + (flat ? along : across), at.z + (flat ? across : along)); }

    private void alcoves() {
        List<Spot> all = new ArrayList<>();
        for (int z = north; z < north + deep; z++) for (int x = west; x < west + wide; x++) if (floor(new Spot(x, z))) all.add(new Spot(x, z));
        List<String> kinds = Plan.shuffled(IntStream.rangeClosed(1, ALCOVES).mapToObj(i -> "alcove_" + i).toList(), random);
        for (int i = 0, made = 0; i < 6 * TRIES && made < ALCOVES; i++) {
            Spot at = all.get(random.nextInt(all.size()));
            int side = random.nextInt(4);
            boolean flat = side % 2 == 0;
            int across = flat ? ALCOVE_WIDE : ALCOVE_DEEP, down = flat ? ALCOVE_DEEP : ALCOVE_WIDE;
            // The corner of what gets dug, on the other side of the wall from where someone stands
            int x = at.x + (side == 1 ? 1 : side == 3 ? -ALCOVE_DEEP : 0), z = at.z + (side == 2 ? 1 : side == 0 ? -ALCOVE_DEEP : 0);
            if (!within(x, z, across, down, 1) || !free(x, z, across, down)) continue;
            boolean good = true;
            for (int j = 0; j < ALCOVE_WIDE; j++) {
                Spot front = new Spot(at.x + (flat ? j : 0), at.z + (flat ? 0 : j)), back = new Spot(front.x + DX[side] * (ALCOVE_DEEP + 1), front.z + DZ[side] * (ALCOVE_DEEP + 1));
                good &= floor(front) && !kept.contains(front) && !floor(back);
            }
            for (int j = 1; j <= ALCOVE_DEEP; j++) for (int end : new int[] {-1, ALCOVE_WIDE})
                good &= !floor(new Spot(at.x + (flat ? end : DX[side] * j), at.z + (flat ? DZ[side] * j : end)));
            if (!good) continue;
            for (int j = z; j < z + down; j++) for (int k = x; k < x + across; k++) {
                ground[j - north][k - west] = NARROW;
                widened.add(new Spot(k, j));
            }
            used = null;
            props.add(new Prop(kinds.get(made++), x, z, side));
        }
    }

    /** Cuts the corners. */
    private void round() {
        for (int i = 0; i < 2; i++) {
            List<Spot> corners = new ArrayList<>();
            for (int z = north; z < north + deep; z++) for (int x = west; x < west + wide; x++) {
                Spot at = new Spot(x, z);
                if (!floor(at) || kept.contains(at) || widened.contains(at)) continue;
                int walls = 0;
                for (int side = 0; side < 4; side++) if (!floor(at.next(side))) walls |= 1 << side;
                // Two sides that are not across from each other
                if (Integer.bitCount(walls) == 2 && walls != 0b0101 && walls != 0b1010) corners.add(at);
            }
            for (Spot at : corners) ground[at.z - north][at.x - west] = FREE;
        }
        used = null;
    }

    /** Lamps so that no place is far from one. Each is close to the one that it gets its power from. */
    private void lamps() {
        // Gates, and what stands in a square, and beside that, where wires could not come out of a lamp
        Set<Spot> middles = new HashSet<>(gated);
        for (Prop prop : props) if (prop.part.startsWith("square")) for (int x = -1; x <= MIDDLE; x++) for (int z = -1; z <= MIDDLE; z++) middles.add(new Spot(prop.x + x, prop.z + z));
        Map<Spot, Integer> all = walk(start, Integer.MAX_VALUE);
        // Light reaches into the widenings, and what stands there would be in the way of a lamp
        Set<Spot> lit = new HashSet<>(widened);
        for (Spot dark : all.keySet()) {
            if (lit.contains(dark)) continue;
            int far = all.get(dark);
            Spot best = dark;
            int most = -1;
            for (int z = dark.z - 4; z <= dark.z + 4; z++) for (int x = dark.x - 4; x <= dark.x + 4; x++) {
                Spot at = new Spot(x, z);
                int walk = all.getOrDefault(at, Integer.MAX_VALUE), score = 8 * room(at) + walk - far;
                if (walk > far + 6 || walk < far - 2 || middles.contains(at) || widened.contains(at) || score <= most) continue;
                most = score;
                best = at;
            }
            lit.add(dark);
            Spot found = best;
            if (!lamps.isEmpty() && (middles.contains(found) || room(found) == 0 || lamps.stream().anyMatch(lamp -> lamp.at.far(found) < design.apart))) continue;
            int before = -1;
            Map<Spot, Integer> near = walk(best, 4 * design.apart);
            for (int i = 0, least = Integer.MAX_VALUE; i < lamps.size(); i++) {
                int walk = near.getOrDefault(lamps.get(i).at, Integer.MAX_VALUE);
                if (walk >= least) continue;
                least = walk;
                before = i;
            }
            near.forEach((at, walk) -> { if (walk <= design.apart) lit.add(at); });
            Spot at = best;
            boolean main = kind(at.x, at.z) == WIDE;
            lamps.add(new Lamp(at, main ? design.light : lights.entrySet().stream().min(Comparator.comparingInt(zone -> zone.getKey().far(at))).map(Map.Entry::getValue).orElse(design.light), run(at, 1) + run(at, 3) >= run(at, 0) + run(at, 2) ? 0 : 1, before));
        }
    }

    /** How far one can go in a direction. */
    private int run(Spot at, int side) {
        int far = 0;
        for (Spot next = at.next(side); floor(next) && far < 2 * design.apart; next = next.next(side)) far++;
        return far;
    }

    /** How far the walls are, up to 3. */
    private int room(Spot at) {
        for (int far = 1; far <= 3; far++) for (int x = -far; x <= far; x++) for (int z = -far; z <= far; z++) if (!floor(new Spot(at.x + x, at.z + z))) return far - 1;
        return 3;
    }

    /** The lamp that is closest to walk to from a door. */
    int lamp(Door door) {
        Map<Spot, Integer> walk = walk(door.at(0, 1), Integer.MAX_VALUE);
        int best = 0;
        for (int i = 1; i < lamps.size(); i++) if (walk.getOrDefault(lamps.get(i).at, Integer.MAX_VALUE) < walk.getOrDefault(lamps.get(best).at, Integer.MAX_VALUE)) best = i;
        return best;
    }

    /** How far each place in the corridors is to walk, the closest first. */
    private Map<Spot, Integer> walk(Spot from, int farthest) {
        Map<Spot, Integer> far = new LinkedHashMap<>();
        far.put(from, 0);
        Deque<Spot> next = new ArrayDeque<>(List.of(from));
        while (!next.isEmpty()) {
            Spot at = next.remove();
            int steps = far.get(at) + 1;
            if (steps > farthest) continue;
            for (int side = 0; side < 4; side++) if (floor(at.next(side)) && far.putIfAbsent(at.next(side), steps) == null) next.add(at.next(side));
        }
        return far;
    }

    /** The shape of all corridors for a {@link Passage}. The first row is one block north and west of the lowest corner. */
    List<String> floor() {
        List<String> rows = new ArrayList<>();
        for (int z = -1; z <= deep; z++) {
            StringBuilder row = new StringBuilder();
            for (int x = -1; x <= wide; x++) {
                Spot at = new Spot(west + x, north + z);
                boolean edge = x < 0 || z < 0 || x == wide || z == deep;
                row.append(edge ? Passage.NOTHING : switch (ground[z][x]) {
                    case FULL -> Passage.ROOM;
                    case WIDE -> beside(at) ? Passage.WIDE_LAMP : Passage.WIDE;
                    case NARROW -> beside(at) ? Passage.NARROW_LAMP : Passage.NARROW;
                    default -> Passage.NOTHING;
                });
            }
            rows.add(row.toString());
        }
        return rows;
    }

    private boolean beside(Spot at) { return lamps.stream().anyMatch(lamp -> Math.abs(lamp.at.x - at.x) <= 1 && Math.abs(lamp.at.z - at.z) <= 1); }

    // --- the ground

    private byte kind(int x, int z) { return x < west || z < north || x >= west + wide || z >= north + deep ? FULL : ground[z - north][x - west]; }

    /** If a corridor is here. */
    boolean walked(Spot at) { return floor(at); }

    private boolean floor(Spot at) { return kind(at.x, at.z) >= WIDE; }

    private boolean within(int x, int z, int across, int down, int edge) { return x - edge >= west && z - edge >= north && x + across + edge <= west + wide && z + down + edge <= north + deep; }

    private boolean free(int x, int z, int across, int down) { return within(x, z, across, down, 0) && count(used(), x, z, across, down) == 0; }

    private int[][] used() {
        if (used == null) sum();
        return used;
    }

    private int[][] full() {
        if (used == null) sum();
        return full;
    }

    private void sum() {
        used = new int[deep + 1][wide + 1];
        full = new int[deep + 1][wide + 1];
        for (int z = 0; z < deep; z++) for (int x = 0; x < wide; x++) {
            used[z + 1][x + 1] = used[z][x + 1] + used[z + 1][x] - used[z][x] + (ground[z][x] == FREE ? 0 : 1);
            full[z + 1][x + 1] = full[z][x + 1] + full[z + 1][x] - full[z][x] + (ground[z][x] == FULL ? 1 : 0);
        }
    }

    /** How many of these blocks a sum has. */
    private int count(int[][] sum, int x, int z, int across, int down) {
        int left = Math.clamp(x - west, 0, wide), right = Math.clamp(x + across - west, 0, wide), top = Math.clamp(z - north, 0, deep), bottom = Math.clamp(z + down - north, 0, deep);
        return sum[bottom][right] - sum[top][right] - sum[bottom][left] + sum[top][left];
    }
}
