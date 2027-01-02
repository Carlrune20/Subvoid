package subvoid.mod.places;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;

/**
 * Which pieces a building has and where they stand. The order of the rooms is always the same, and only the choice for each place is random.
 *
 * <p>A warehouse has, from west to east, an office of two floors, two to four sections of a hall, a cold store, a bunker or a field for containers, and an end wall. In front of it is a yard with a fence, whose
 * gate is across from the loading doors. A depot is only a loading section and one with a generator, and has no fence.
 *
 * @param strength how hard it is to find the codes, see {@link Puzzle}
 * @param gravel whether the ground between the pieces is gravel, so that nothing grows there
 */
record Plan(int strength, boolean gravel, BlockKey size, List<Spot> spots, List<Joint> joints) {
    /**
     * @param at where its lowest corner goes, in the building before it turns
     * @param quarters how far the piece turns about that block, clockwise
     */
    record Spot(String part, BlockKey at, int quarters) {
        Spot(String part, BlockKey at) { this(part, at, 0); }

        /** Where a block of the piece is in the building. */
        BlockKey in(BlockKey block) { return block.turned(quarters).plus(at); }
    }

    /** Two pieces, by their numbers, which share all wires that both have a link for.
     * @param side where the first has gaps for them, or null if there is no wall between
     * @param below whether only the router in the first gets a wire, to the data network of the second
     * @param apart whether each has its own power, so that they share only data
     * @param torn whether someone has to mend the wires
     */
    record Joint(int a, int b, @Nullable String side, boolean below, boolean apart, boolean torn) {
        Joint(int a, int b, @Nullable String side, boolean below, boolean apart) { this(a, b, side, below, apart, false); }

        /** What there is a wire for, of all that both have a link for. */
        boolean carries(String wire) { return !apart || !wire.equals(Part.POWER); }
    }

    private static final String EAST = "east", FRONT = "front";

    /** The sizes of the pieces. */
    static final int BAY = 8, OFFICE = 9, HALL_DEPTH = 15, YARD_DEPTH = 14, APRON_DEPTH = 6, HEIGHT = 10, FLOOR = 4;
    static final int FEWEST = 2, MOST = 4;

    /**
     * What stands behind the yard.
     *
     * @param part what the names of its sections start with
     * @param goods the sections that it can have besides the vault and the one for trucks. There have to be enough for the largest building
     * @param ends the walls that it can end with
     * @param harder what it adds to how hard the codes are to find
     */
    enum Kind {
        HALL("bay", List.of("racks", "cross_racks", "containers", "open", "deck", "workshop"), List.of("gable_east_door", "gable_east_vents"), 0),
        CONTAINERS("stack", List.of("high", "shed", "crane", "fuel"), List.of("fence_side"), 0),
        COLD("cold", List.of("fridges", "pallets", "lab"), List.of("gable_cold"), 0),
        BUNKER("bunker", List.of("quarters", "stores", "watch"), List.of("gable_bunker"), 1);

        private final String part;
        private final List<String> goods, ends;
        private final int harder;

        Kind(String part, List<String> goods, List<String> ends, int harder) {
            this.part = part;
            this.goods = goods;
            this.ends = ends;
            this.harder = harder;
        }
    }

    private static final List<String> YARDS = List.of("containers", "tanks", "goods");
    private static final List<String> GROUND = List.of("guards", "canteen", "dispatch"), UPPER = List.of("office", "records"), ENDS = List.of("door", "vents");

    /** How much ground a building with this many sections in its hall takes. None is a depot. */
    static BlockKey size(int bays) { return bays == 0 ? new BlockKey(2 * BAY + 2, HEIGHT, HALL_DEPTH + APRON_DEPTH) : new BlockKey(OFFICE + bays * BAY + 1, HEIGHT, HALL_DEPTH + YARD_DEPTH); }

    static Plan of(int bays, RandomSource random) { return bays == 0 ? depot(random) : warehouse(Kind.values()[random.nextInt(Kind.values().length)], bays, random); }

    static Plan warehouse(Kind kind, int bays, RandomSource random) {
        Builder b = new Builder("warehouse");
        int ground = b.add("ground_" + pick(GROUND, random), 0, 0, 0);
        b.join(ground, b.add("upper_" + pick(UPPER, random), 0, FLOOR, 0), null);
        List<String> goods = shuffled(kind.goods, random), yards = shuffled(YARDS, random);
        // The vault for weapons is always next to the office, and trucks never load there
        int loading = 1 + random.nextInt(bays - 1), before = ground;
        b.join(ground, b.add("yard_office", 1, 0, HALL_DEPTH), FRONT);
        for (int i = 0; i < bays; i++) {
            int x = OFFICE + i * BAY;
            int bay = b.add(kind.part + "_" + (i == loading ? "loading" : i == 0 ? "vault" : goods.removeLast()), x, 0, 0);
            b.join(before, bay, i == 0 ? EAST : null);
            b.join(bay, b.add("yard_" + (i == loading ? "gate" : yards.removeLast()), x, 0, HALL_DEPTH), FRONT);
            before = bay;
        }
        int end = OFFICE + bays * BAY;
        b.add(pick(kind.ends, random), end, 0, 0);
        b.add("fence", 0, 0, HALL_DEPTH);
        b.add("fence", end, 0, HALL_DEPTH);
        return b.plan((bays == FEWEST ? 2 : 3) + kind.harder, size(bays));
    }

    private static Plan depot(RandomSource random) {
        Builder b = new Builder("warehouse");
        boolean mirrored = random.nextBoolean();
        int doors = mirrored ? 1 + BAY : 1, power = mirrored ? 1 : 1 + BAY;
        b.add("gable_west_" + pick(ENDS, random), 0, 0, 0);
        int first = b.add("bay_power", power, 0, 0), second = b.add("bay_loading", doors, 0, 0);
        b.join(first, second, null);
        b.add("gable_east_" + pick(ENDS, random), 1 + 2 * BAY, 0, 0);
        b.join(second, b.add("apron_doors", doors, 0, HALL_DEPTH), FRONT);
        b.join(first, b.add("apron_goods", power, 0, HALL_DEPTH), FRONT);
        return b.plan(Puzzle.EASIEST, size(0));
    }

    static String pick(List<String> from, RandomSource random) { return from.get(random.nextInt(from.size())); }

    static <T> List<T> shuffled(List<T> list, RandomSource random) {
        List<T> all = new ArrayList<>(list);
        for (int i = all.size(); i > 1; i--) Collections.swap(all, i - 1, random.nextInt(i));
        return all;
    }

    static final class Builder {
        private final String folder;
        private final List<Spot> spots = new ArrayList<>();
        private final List<Joint> joints = new ArrayList<>();

        private boolean gravel;

        /** @param folder where its pieces are */
        Builder(String folder) { this.folder = folder; }

        /** Covers the ground between the pieces. */
        Builder gravel() {
            gravel = true;
            return this;
        }

        int add(String part, int x, int y, int z) { return add(part, new BlockKey(x, y, z), 0); }

        int add(String part, BlockKey at, int quarters) { return put(folder + "/" + part, at, quarters); }

        /** Adds a piece from any folder. */
        int put(String part, BlockKey at, int quarters) {
            spots.add(new Spot(part, at, quarters));
            return spots.size() - 1;
        }

        void join(int a, int b, @Nullable String side) { joints.add(new Joint(a, b, side, false, false)); }

        void join(int a, int b, boolean torn) { joints.add(new Joint(a, b, null, false, false, torn)); }

        /** Shares only data between two pieces. */
        void joinData(int a, int b) { joints.add(new Joint(a, b, null, false, true)); }

        /** Leads a wire from the router in a piece to the level below it. */
        void joinBelow(int a, int b) { joints.add(new Joint(a, b, null, true, false)); }

        /** The number of the last piece with this name. */
        int last(String part) {
            for (int i = spots.size() - 1; i >= 0; i--) if (spots.get(i).part().equals(part)) return i;
            throw new IllegalArgumentException("There is no " + part);
        }

        Plan plan(int strength, BlockKey size) { return new Plan(strength, gravel, size, List.copyOf(spots), List.copyOf(joints)); }
    }
}
