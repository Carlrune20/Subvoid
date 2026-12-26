package subvoid.mod.places;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;

/**
 * Levels under a {@link Street}. Everything stands on a grid of cells, each {@link #CELL} wide, and has a doorway in the middle of every side, so any room fits anywhere and
 * can be turned. Doorways that lead nowhere get a wall.
 *
 * <p>Each level has corridors from the stairs that come from above to those that go on, with branches, and rooms beside them. A big hall fills four cells of the last two levels.
 * People come in on its walkway and find another way out at the bottom.
 *
 * <p>Every level has its own power and data, because one wire could not carry all of it.
 *
 * @param folder where its pieces are, which ends in {@code _deep}
 * @param levels from the highest to the lowest
 * @param locked the level whose stairs down have a locked door
 */
record Deep(String folder, List<Level> levels, int locked) {
    /**
     * @param style what the corridors look like
     * @param corridors at least how many cells are corridors, if there is room for them
     * @param must rooms that are always there
     * @param may what the others can be
     * @param rooms how many there are in all
     */
    record Level(String style, int corridors, List<String> must, List<String> may, int rooms) {}

    /** A lot with stairs to the first level. Its lowest floor is that of the level. */
    static final String DESCENT = "descent";
    private static final String HALL = "hall";
    static final int CELL = 16, LEVEL = 10;
    private static final int TRIES = 1000;
    /** How far the first level may reach out from under the building. The ground there falls away only a little. */
    private static final int EDGE = 6;
    /** Of a hundred. */
    private static final int LOOP = 35, SECOND_DOOR = 30, DOOR = 60, BLANK = 40;
    private static final Map<String, Integer> HUBS = Map.of("clean", 3, "tunnel", 4);
    private static final int ARMS = 4, NOOKS = 5;

    /** @param x and z count cells from the one with the way in */
    private record Cell(int x, int z) {
        /** The first is north, and each is a quarter further. */
        Cell next(int side) { return new Cell(x + (side == 1 ? 1 : side == 3 ? -1 : 0), z + (side == 0 ? -1 : side == 2 ? 1 : 0)); }

        boolean beside(Cell other) { return Math.abs(x - other.x) + Math.abs(z - other.z) == 1; }
    }

    /** A way between two cells, in both directions. */
    private record Way(Cell a, Cell b) {
        boolean joins(Cell one, Cell other) { return a.equals(one) && b.equals(other) || a.equals(other) && b.equals(one); }
    }

    /** One level while it is planned. */
    private static final class Sheet {
        final Set<Cell> corridors = new LinkedHashSet<>(), hall = new LinkedHashSet<>();
        final Map<Cell, String> rooms = new LinkedHashMap<>();
        /** Those that carry the wires, without a loop, and all others. */
        final List<Way> wired = new ArrayList<>(), open = new ArrayList<>();
        @Nullable Cell up, down;

        boolean free(Cell cell) { return !corridors.contains(cell) && !hall.contains(cell) && !rooms.containsKey(cell) && !cell.equals(up) && !cell.equals(down); }

        boolean joined(Cell a, Cell b) { return wired.stream().anyMatch(way -> way.joins(a, b)) || open.stream().anyMatch(way -> way.joins(a, b)); }
    }

    /** If a piece is one of a level. */
    static boolean under(String part) { return part.contains("_deep/"); }

    /** Whose wires a piece has, counted down from 1, or 0 above the ground. A hall and stairs fill two levels and belong to the upper one. */
    static int level(Plan.Spot spot) {
        if (!under(spot.part())) return 0;
        return -spot.at().y() / LEVEL - (spot.part().endsWith("/" + HALL) || spot.part().contains("/stairs") ? 1 : 0);
    }

    /**
     * @param at the lowest corner of the lot with the way in, as it stands in the building
     * @param size how much ground the building takes
     */
    void dig(Plan.Builder b, BlockKey at, BlockKey size, RandomSource random) {
        for (int i = 0; i < TRIES; i++) {
            List<Sheet> sheets = sheets(at, size, random);
            if (sheets == null) continue;
            build(b, sheets, at, random);
            return;
        }
        throw new IllegalStateException("No room for the levels of " + folder + " under " + size);
    }

    /** Null if something did not fit. */
    private @Nullable List<Sheet> sheets(BlockKey at, BlockKey size, RandomSource random) {
        List<Sheet> sheets = new ArrayList<>();
        Cell up = new Cell(0, 0);
        List<Cell> hall = List.of();
        int last = levels.size() - 1;
        for (int i = 0; i <= last; i++) {
            // Near the ground it stays under the building, because the land beside it can be lower
            int wider = i == 0 ? EDGE : CELL;
            Predicate<Cell> inside = cell -> at.x() + cell.x * CELL >= -wider && at.x() + (cell.x + 1) * CELL <= size.x() + wider && at.z() + cell.z * CELL >= -wider && at.z() + (cell.z + 1) * CELL <= size.z() + wider;
            Sheet sheet = new Sheet();
            sheet.up = up;
            List<Cell> all = new ArrayList<>();
            for (int x = -size.x() / CELL - 1; x <= size.x() / CELL + 1; x++) for (int z = -size.z() / CELL - 1; z <= size.z() / CELL + 1; z++) if (inside.test(new Cell(x, z))) all.add(new Cell(x, z));
            if (i == last - 1) {
                hall = hall(all, up, random);
                if (hall.isEmpty()) return null;
            }
            if (i >= last - 1) sheet.hall.addAll(hall);
            if (i < last) {
                Set<Cell> taken = sheet.hall;
                Cell from = up;
                List<Cell> far = all.stream().filter(cell -> !taken.contains(cell) && Math.abs(cell.x - from.x) + Math.abs(cell.z - from.z) >= 2).toList();
                if (far.isEmpty()) return null;
                sheet.down = far.get(random.nextInt(far.size()));
            }
            if (!corridors(sheet, levels.get(i), inside, i == last - 1, random) || !rooms(sheet, levels.get(i), inside, random)) return null;
            if (i == last) hallDoor(sheet, random);
            sheets.add(sheet);
            up = sheet.down;
        }
        return sheets;
    }

    /** Four cells for the big hall. */
    private static List<Cell> hall(List<Cell> all, Cell up, RandomSource random) {
        List<List<Cell>> squares = all.stream().map(cell -> List.of(cell, new Cell(cell.x + 1, cell.z), new Cell(cell.x, cell.z + 1), new Cell(cell.x + 1, cell.z + 1))).filter(square -> all.containsAll(square) && !square.contains(up)).toList();
        return squares.isEmpty() ? List.of() : squares.get(random.nextInt(squares.size()));
    }

    private static boolean corridors(Sheet sheet, Level level, Predicate<Cell> inside, boolean toHall, RandomSource random) {
        // Only one way leaves the stairs from above. Its wires belong to the level above, so they could not join two parts of this one
        Cell first = any(sides(sheet.up).stream().filter(inside).filter(sheet::free).toList(), random);
        if (first == null) return false;
        sheet.corridors.add(first);
        sheet.open.add(new Way(sheet.up, first));
        if (sheet.down != null && !lead(sheet, List.of(sheet.down), inside, random)) return false;
        if (toHall && !lead(sheet, sheet.hall, inside, random)) return false;
        while (sheet.corridors.size() < level.corridors) {
            // Rather on from where a corridor is alone than beside others, so that there are no big blocks of corridors
            List<Way> ways = sheet.corridors.stream().flatMap(from -> sides(from).stream().filter(inside).filter(sheet::free).map(to -> new Way(from, to))).toList();
            List<Way> thin = ways.stream().filter(way -> sides(way.b).stream().filter(sheet.corridors::contains).count() == 1).toList();
            Way way = any(thin.isEmpty() ? ways : thin, random);
            if (way == null) break;
            sheet.corridors.add(way.b);
            sheet.wired.add(way);
        }
        List<Cell> all = List.copyOf(sheet.corridors);
        for (int i = 0; i < all.size(); i++) for (int j = 0; j < i; j++) if (all.get(i).beside(all.get(j)) && !sheet.joined(all.get(i), all.get(j)) && random.nextInt(100) < LOOP) sheet.open.add(new Way(all.get(i), all.get(j)));
        return true;
    }

    /** Leads corridors from those that are there to one of these cells. */
    private static boolean lead(Sheet sheet, Collection<Cell> goals, Predicate<Cell> inside, RandomSource random) {
        Map<Cell, Cell> before = new HashMap<>();
        Deque<Cell> next = new ArrayDeque<>(shuffled(sheet.corridors, random));
        Set<Cell> seen = new HashSet<>(next);
        while (!next.isEmpty()) {
            Cell cell = next.remove();
            for (Cell side : shuffled(sides(cell), random)) {
                if (goals.contains(side)) {
                    sheet.wired.add(new Way(cell, side));
                    for (Cell at = cell; before.containsKey(at); at = before.get(at)) {
                        sheet.corridors.add(at);
                        sheet.wired.add(new Way(before.get(at), at));
                    }
                    return true;
                }
                if (!inside.test(side) || !sheet.free(side) || !seen.add(side)) continue;
                before.put(side, cell);
                next.add(side);
            }
        }
        return false;
    }

    private static boolean rooms(Sheet sheet, Level level, Predicate<Cell> inside, RandomSource random) {
        List<String> others = Plan.shuffled(level.may, random), names = new ArrayList<>(level.must);
        while (names.size() < level.rooms) names.add(others.get((names.size() - level.must.size()) % others.size()));
        List<Cell> places = shuffled(sheet.corridors.stream().flatMap(cell -> sides(cell).stream()).distinct().filter(inside).filter(sheet::free).toList(), random);
        if (places.size() < level.must.size()) return false;
        for (int i = 0; i < Math.min(places.size(), names.size()); i++) {
            Cell place = places.get(i);
            sheet.rooms.put(place, names.get(i));
            List<Cell> beside = shuffled(sides(place).stream().filter(sheet.corridors::contains).toList(), random);
            sheet.wired.add(new Way(beside.getFirst(), place));
            if (beside.size() > 1 && random.nextInt(100) < SECOND_DOOR) sheet.open.add(new Way(beside.get(1), place));
        }
        return true;
    }

    /** The way out at the bottom of the hall. Its lights belong to the level above. */
    private static void hallDoor(Sheet sheet, RandomSource random) {
        Way way = any(sheet.corridors.stream().flatMap(cell -> sides(cell).stream().filter(sheet.hall::contains).map(side -> new Way(cell, side))).toList(), random);
        if (way != null) sheet.open.add(way);
    }

    private void build(Plan.Builder b, List<Sheet> sheets, BlockKey corner, RandomSource random) {
        int above = b.last(folder.replace("_deep", "") + "/" + DESCENT);
        for (int i = 0; i < sheets.size(); i++) {
            Sheet sheet = sheets.get(i);
            Level level = levels.get(i);
            int floor = corner.y() - (i + 1) * LEVEL;
            Map<Cell, Integer> numbers = new HashMap<>();
            for (Cell cell : sheet.corridors) {
                BlockKey origin = origin(corner, cell, floor);
                numbers.put(cell, b.put(name(level.style, "hub", 1 + random.nextInt(HUBS.get(level.style))), turned(origin, CELL, 4, 4, 0, 0), 0));
                for (int side = 0; side < 4; side++) {
                    boolean open = sheet.joined(cell, cell.next(side));
                    b.put(open ? name(level.style, "arm", 1 + random.nextInt(ARMS)) : name(level.style, "nook", random.nextInt(100) < BLANK ? 1 : 2 + random.nextInt(NOOKS - 1)), turned(origin, CELL, 4, 0, 0, side), side);
                }
            }
            for (Map.Entry<Cell, String> room : sheet.rooms.entrySet()) {
                int turn = random.nextInt(4);
                numbers.put(room.getKey(), b.put(folder + "/" + room.getValue(), turned(origin(corner, room.getKey(), floor), CELL, 0, 0, 0, turn), turn));
                doorways(b, sheet, room.getKey(), corner, floor, true, random);
            }
            if (sheet.down != null) {
                int turn = random.nextInt(4);
                numbers.put(sheet.down, b.put(folder + (i == locked ? "/stairs_lock" : "/stairs"), turned(origin(corner, sheet.down, floor - LEVEL), CELL, 0, 0, 0, turn), turn));
                doorways(b, sheet, sheet.down, corner, floor, false, random);
            }
            if (i == sheets.size() - 2) hall(b, sheet, corner, floor - LEVEL).forEach(numbers::put);
            doorways(b, sheet, sheet.up, corner, floor, false, random);
            for (Cell cell : sheet.hall) doorways(b, sheet, cell, corner, floor, false, random);
            for (Way way : sheet.wired) b.join(numbers.get(way.a), numbers.get(way.b), null);
            // The way in is the first that is open
            b.joinBelow(above, numbers.get(sheet.open.getFirst().b));
            if (sheet.down != null) above = numbers.get(sheet.down);
        }
    }

    /** Puts the hall so that the wall with its wires, which is drawn in the south, is where the corridor comes in. */
    private Map<Cell, Integer> hall(Plan.Builder b, Sheet sheet, BlockKey corner, int floor) {
        Way way = sheet.wired.stream().filter(each -> sheet.hall.contains(each.b)).findFirst().orElseThrow();
        int side = 0;
        while (!way.b.next(side).equals(way.a)) side++;
        int turn = (side + 2) % 4;
        Cell first = new Cell(sheet.hall.stream().mapToInt(Cell::x).min().orElseThrow(), sheet.hall.stream().mapToInt(Cell::z).min().orElseThrow());
        int number = b.put(folder + "/" + HALL, turned(origin(corner, first, floor), 2 * CELL, 0, 0, 0, turn), turn);
        Map<Cell, Integer> numbers = new HashMap<>();
        sheet.hall.forEach(cell -> numbers.put(cell, number));
        return numbers;
    }

    /** Doors where something goes on, and walls where nothing does. */
    private void doorways(Plan.Builder b, Sheet sheet, Cell cell, BlockKey corner, int floor, boolean doors, RandomSource random) {
        for (int side = 0; side < 4; side++) {
            Cell next = cell.next(side);
            if (sheet.hall.contains(cell) && sheet.hall.contains(next)) continue;
            boolean open = sheet.joined(cell, next);
            if (open && (!doors || random.nextInt(100) >= DOOR)) continue;
            b.put(folder + (open ? "/door" : random.nextBoolean() ? "/plug_wall" : "/plug_shut"), turned(origin(corner, cell, floor), CELL, 7, 0, 1, side), side);
        }
    }

    private String name(String style, String kind, int number) { return folder + "/" + kind + "_" + style + "_" + number; }

    private static BlockKey origin(BlockKey corner, Cell cell, int floor) { return new BlockKey(corner.x() + cell.x * CELL, floor, corner.z() + cell.z * CELL); }

    /** Where something in a square goes if the whole square turns. */
    private static BlockKey turned(BlockKey origin, int width, int x, int z, int up, int quarters) {
        int far = width - 1;
        BlockKey in = switch (quarters) {
            case 0 -> new BlockKey(x, up, z);
            case 1 -> new BlockKey(far - z, up, x);
            case 2 -> new BlockKey(far - x, up, far - z);
            default -> new BlockKey(z, up, far - x);
        };
        return in.plus(origin);
    }

    private static List<Cell> sides(Cell cell) { return List.of(cell.next(0), cell.next(1), cell.next(2), cell.next(3)); }

    private static <T> @Nullable T any(List<T> from, RandomSource random) { return from.isEmpty() ? null : from.get(random.nextInt(from.size())); }

    private static List<Cell> shuffled(Collection<Cell> cells, RandomSource random) {
        List<Cell> all = new ArrayList<>(cells), mixed = new ArrayList<>();
        while (!all.isEmpty()) mixed.add(all.remove(random.nextInt(all.size())));
        return mixed;
    }
}
