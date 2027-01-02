package subvoid.mod.places;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.mod.content.Building;

/**
 * Levels under a {@link Street}, see {@link Level} for what one looks like. A big hall is as high as the last two. People come in on its walkway and find another way out at
 * the bottom.
 *
 * <p>Every level has its own power and data, because one wire could not carry all of it.
 *
 * @param folder where its pieces are, which ends in {@code _deep}
 * @param levels from the highest to the lowest
 * @param locked the level whose stairs down have a locked door
 */
record Deep(String folder, List<Level.Design> levels, int locked) {
    /** A lot with stairs to the first level. Its lowest floor is that of the level. */
    static final String DESCENT = "descent";
    static final String HALL = "hall";
    /** Lifts from one level to the next, besides the stairs. The level with the locked door never has any. */
    private static final List<String> LIFTS = List.of("lift", "cage");
    private static final String STAIRS_DOWN = "stairs", STAIRS_LOCK = "stairs_lock";
    static final int LEVEL = 10;
    private static final int STAIRS = 16, TRIES = 40;
    /** How far the first level may reach out from under the building, and how far the others. The ground there falls away only a little. */
    private static final int EDGE = 6, WIDER = 26;
    /** How far apart the stairs of a level are, and how much room is left around a hall for corridors. */
    private static final int APART = 30, AROUND = 8;
    /** How many levels of a hundred have a second lift. All of them have one if there is room. */
    private static final int SECOND_LIFT = 50;

    private static final String POWER = "power", BATTERIES = "batteries";
    /** Watts that may hang on one wire. It burns above 2,000. */
    private static final int MOST = 1850;

    /** Wires from one lamp or room to the next. */
    private record Way(int from, int to) {}

    /** If a piece is one of a level. */
    static boolean under(String part) { return part.contains("_deep/"); }

    /** If a piece fills two levels. */
    private static boolean tall(String part) { return part.endsWith("/" + HALL) || LIFTS.stream().anyMatch(lift -> part.endsWith("/" + lift)) || part.contains("/stairs"); }

    /** If corridors lead to a piece from the start, so that no room is behind it. */
    static boolean way(String part) { return tall(part) || part.endsWith("/" + DESCENT); }

    /** Whose wires a piece has, counted down from 1, or 0 above the ground. A hall, stairs and a lift fill two levels and belong to the upper one. */
    static int level(Plan.Spot spot) {
        if (!under(spot.part())) return 0;
        return Math.ceilDiv(-spot.at().y(), LEVEL) - (tall(spot.part()) ? 1 : 0);
    }

    /**
     * @param at the lowest corner of the lot with the way in, as it stands in the building
     * @param size how much ground the building takes
     */
    void dig(Plan.Builder b, BlockKey at, BlockKey size, RandomSource random) {
        for (int i = 0; i < TRIES; i++) {
            List<Dug> dug = levels(at, size, random);
            if (dug == null) continue;
            build(b, dug, at.y(), random);
            return;
        }
        throw new IllegalStateException("No room for the levels of " + folder + " under " + size);
    }

    /**
     * What one level leaves for the next.
     *
     * @param up where the stairs come down
     * @param hall the big one, if it starts here, or null
     * @param lifts those that go down from here
     * @param cut the one of the ways that has no power wire
     */
    private record Dug(Level level, BlockKey up, @Nullable Level.Room hall, List<Level.Room> lifts, List<Way> ways, @Nullable Way cut) {}

    /** Null if something did not fit. */
    private @Nullable List<Dug> levels(BlockKey at, BlockKey size, RandomSource random) {
        List<Dug> all = new ArrayList<>();
        Dug above = new Dug(null, at, null, List.of(), List.of(), null);
        for (int i = 0; i < levels.size(); i++) {
            Dug dug = null;
            for (int j = 0; dug == null && j < TRIES; j++) dug = level(i, at, size, above, j < TRIES / 2, random);
            if (dug == null) return null;
            all.add(dug);
            above = dug;
        }
        return all;
    }

    /** @param lifted whether it should have lifts to the next one, which need room */
    private @Nullable Dug level(int i, BlockKey at, BlockKey size, Dug above, boolean lifted, RandomSource random) {
        int last = levels.size() - 1;
        // Near the ground it stays under the building, because the land beside it can be lower
        int wider = i == 0 ? EDGE : WIDER, west = Math.floorMod(at.x(), 2) - wider, north = Math.floorMod(at.z(), 2) - wider;
        Level level = new Level(folder, west, north, even(size.x() + wider - west), even(size.z() + wider - north), levels.get(i), random);
        Level.Room in = there(level, stairs(i - 1), above.up.x(), above.up.z(), STAIRS), hall = null;
        List<Level.Room> lifts = new ArrayList<>();
        BlockKey up = above.up;
        List<Level.Room> goals = new ArrayList<>();
        for (Level.Room lift : above.lifts) goals.add(there(level, lift.part, lift.x, lift.z, lift.wide));
        if (i == last - 1) {
            hall = put(level, HALL, null, 0, AROUND, random);
            if (hall == null) return null;
        } else if (i == last) {
            hall = there(level, above.hall.part, above.hall.x, above.hall.z, above.hall.wide);
        }
        if (i < last) {
            Level.Room down = put(level, i == locked ? STAIRS_LOCK : STAIRS_DOWN, in, APART, 2, random);
            if (down == null) return null;
            up = new BlockKey(down.x, 0, down.z);
            goals.add(down);
            // The first level is small, so it has only the small one
            List<String> kinds = i == locked || !lifted ? List.of() : i == 0 ? LIFTS.subList(0, 1) : Plan.shuffled(LIFTS, random).subList(0, random.nextInt(100) < SECOND_LIFT ? 2 : 1);
            for (String kind : kinds) {
                Level.Room lift = put(level, kind, in, APART / 2, 2, random);
                if (lift != null) lifts.add(lift);
            }
            goals.addAll(lifts);
        }
        if (hall != null) goals.add(hall);
        if (!level.dig(in, goals)) return null;
        List<Way> ways = ways(level);
        Way cut = cut(level, ways, levels.get(i));
        return cut == null ? null : new Dug(level, up, hall, lifts, ways, cut);
    }

    /** The lower part of something that starts in the level above. */
    private static Level.Room there(Level level, String part, int x, int z, int wide) {
        Level.Room room = level.put(part, x, z, wide, wide, 0);
        room.there = true;
        return room;
    }

    /** Puts something where there is room for it, or returns null. */
    private @Nullable Level.Room put(Level level, String name, @Nullable Level.Room from, int far, int around, RandomSource random) {
        int wide = Part.get(folder + "/" + name).size().x();
        Level.Spot at = level.place(wide, wide, from == null ? null : from.middle(), far, around);
        return at == null ? null : level.put(folder + "/" + name, at.x(), at.z(), wide, wide, random.nextInt(4));
    }

    private static int even(int length) { return length - length % 2; }

    private String stairs(int level) { return level < 0 ? folder.replace("_deep", "") + "/" + DESCENT : folder + "/" + (level == locked ? STAIRS_LOCK : STAIRS_DOWN); }

    private void build(Plan.Builder b, List<Dug> dug, int ground, RandomSource random) {
        int above = b.last(stairs(-1));
        for (int i = 0; i < dug.size(); i++) {
            Level level = dug.get(i).level;
            Level.Design design = levels.get(i);
            int floor = ground - (i + 1) * LEVEL;
            b.put(Passage.name(folder, design.style(), level.floor()), new BlockKey(level.west() - 1, floor, level.north() - 1), 0);
            for (Level.Prop prop : level.props) {
                BlockKey size = Part.get(folder + "/" + prop.part()).size();
                b.put(folder + "/" + prop.part(), turned(prop.x(), floor, prop.z(), size, prop.turn()), prop.turn());
            }
            int height = Part.get(Passage.profile(folder, design.style(), Passage.WIDE)).size().y() - 2;
            // The number of each lamp and then of each room, in the order of its ways
            List<Integer> numbers = new ArrayList<>();
            for (Level.Lamp lamp : level.lamps) numbers.add(b.put(lamp(design, lamp), new BlockKey(lamp.at().x(), floor + height, lamp.at().z()), lamp.turn()));
            List<Level.Door> done = new ArrayList<>();
            Set<Level.Spot> windows = windows(level);
            for (Level.Room room : level.rooms) {
                // It is there already
                if (room.there) {
                    numbers.add(null);
                    Doorways.fill(b, folder, room, null, floor, done, random);
                    continue;
                }
                int turn = room.part.endsWith("/" + HALL) ? (room.first.side() + 2) % 4 : room.turn, below = tall(room.part) ? LEVEL : 0;
                Plan.Spot at = new Plan.Spot(room.part, turned(room.x, floor - below, room.z, Part.get(room.part).size(), turn), turn);
                numbers.add(b.put(at.part(), at.at(), at.quarters()));
                shut(b, design, level, room, windows, floor);
                // Later pieces replace earlier ones
                Doorways.fill(b, folder, room, at, floor, done, random);
            }
            for (Way way : dug.get(i).ways) {
                if (way.equals(dug.get(i).cut)) b.joinData(numbers.get(way.from), numbers.get(way.to));
                else b.join(numbers.get(way.from), numbers.get(way.to), null);
            }
            b.joinBelow(above, numbers.getFirst());
            above = b.last(stairs(i));
        }
    }

    /** Fills the windows in the walls of a room that look neither into a corridor nor into the window of another room.
     * @param windows those of all rooms on the level */
    private void shut(Plan.Builder b, Level.Design design, Level level, Level.Room room, Set<Level.Spot> windows, int floor) {
        List<String> rows = new ArrayList<>();
        for (int z = room.z; z < room.z + room.deep; z++) {
            StringBuilder row = new StringBuilder();
            for (int x = room.x; x < room.x + room.wide; x++) {
                int side = z == room.z ? 0 : x == room.x + room.wide - 1 ? 1 : z == room.z + room.deep - 1 ? 2 : x == room.x ? 3 : -1;
                Level.Spot at = new Level.Spot(x, z);
                row.append(side < 0 || !windows.contains(at) || level.walked(at.next(side)) || windows.contains(at.next(side)) ? Passage.NOTHING : Passage.SHUT);
            }
            rows.add(row.toString());
        }
        if (rows.stream().anyMatch(row -> row.indexOf(Passage.SHUT) >= 0)) b.put(Passage.name(folder, design.style(), rows), new BlockKey(room.x, floor + 1, room.z), 0);
    }

    /** Where the rooms of a level have windows. */
    private static Set<Level.Spot> windows(Level level) {
        Set<Level.Spot> all = new HashSet<>();
        for (Level.Room room : level.rooms) {
            if (way(room.part)) continue;
            Plan.Spot at = spot(room, 0);
            Part.get(room.part).states().forEach((block, state) -> {
                if (!state.is(Building.OFFICE_WINDOW)) return;
                BlockKey window = at.in(block);
                all.add(new Level.Spot(window.x(), window.z()));
            });
        }
        return all;
    }

    /** Where a room that fills one level goes. */
    private static Plan.Spot spot(Level.Room room, int floor) { return new Plan.Spot(room.part, turned(room.x, floor, room.z, Part.get(room.part).size(), room.turn), room.turn); }

    private String lamp(Level.Design design, Level.Lamp lamp) { return folder + "/lamp_" + design.style() + "_" + lamp.color(); }

    /** The ways that the wires of a level take, each away from its first lamp. Lamps come first and then rooms, in their own order. */
    private static List<Way> ways(Level level) {
        List<Way> ways = new ArrayList<>();
        int lamps = level.lamps.size();
        for (int i = 0; i < lamps; i++) if (level.lamps.get(i).before() >= 0) ways.add(new Way(level.lamps.get(i).before(), i));
        // The room before another one is always there first. What starts in the level above has its wires from there
        for (int i = 0; i < level.rooms.size(); i++) {
            Level.Room room = level.rooms.get(i);
            if (!room.there) ways.add(new Way(room.before == null ? level.lamp(room.first) : lamps + level.rooms.indexOf(room.before), lamps + i));
        }
        return ways;
    }

    /**
     * Where to part the power of a level. One wire could not carry all of it, so there are two rooms with batteries, and each is for about half.
     *
     * @return null if one of the halves would still be too much
     */
    private @Nullable Way cut(Level level, List<Way> ways, Level.Design design) {
        List<Integer> watts = new ArrayList<>();
        for (Level.Lamp lamp : level.lamps) watts.add(Part.watts(lamp(design, lamp), design));
        int one = -1, other = -1;
        for (Level.Room room : level.rooms) {
            if (room.part.endsWith("/" + POWER)) one = watts.size();
            if (room.part.endsWith("/" + BATTERIES)) other = watts.size();
            // A hall has batteries of its own
            watts.add(room.there || room.part.endsWith("/" + HALL) ? 0 : Part.watts(room.part, design));
        }
        int all = watts.stream().mapToInt(Integer::intValue).sum(), least = MOST + 1;
        Way best = null;
        for (Way way : ways) {
            Set<Integer> beyond = beyond(ways, way);
            if (beyond.contains(one) == beyond.contains(other)) continue;
            int part = beyond.stream().mapToInt(watts::get).sum(), more = Math.max(part, all - part);
            if (more >= least) continue;
            least = more;
            best = way;
        }
        return best;
    }

    /** All pieces that get their wires through this way. They come after it. */
    private static Set<Integer> beyond(List<Way> ways, Way first) {
        Set<Integer> beyond = new HashSet<>(Set.of(first.to));
        for (Way way : ways) if (beyond.contains(way.from)) beyond.add(way.to);
        return beyond;
    }

    /** Where the lowest corner of a piece goes, so that it fills the ground from this place on after it turns. */
    static BlockKey turned(int x, int y, int z, BlockKey size, int quarters) {
        return switch (quarters) {
            case 0 -> new BlockKey(x, y, z);
            case 1 -> new BlockKey(x + size.z() - 1, y, z);
            case 2 -> new BlockKey(x + size.x() - 1, y, z + size.z() - 1);
            default -> new BlockKey(x, y, z + size.x() - 1);
        };
    }
}
