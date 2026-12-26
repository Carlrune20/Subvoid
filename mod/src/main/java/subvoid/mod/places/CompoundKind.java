package subvoid.mod.places;

import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Locale;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import subvoid.api.BlockKey;

/** The kinds of {@link Compound}, and which pieces they have. */
enum CompoundKind implements StringRepresentable {
    /** Three small things beside each other in any order: a hut with a battery, a tower, and a yard. */
    OUTPOST(Puzzle.EASIEST, 1, 1, 9, 0) {
        @Override BlockKey size(int columns) { return new BlockKey(3 * POST, HEIGHT, POST_DEPTH); }

        @Override
        Plan plan(int columns, RandomSource random) {
            Plan.Builder b = new Plan.Builder(getSerializedName());
            List<String> parts = Plan.shuffled(List.of("hut_" + Plan.pick(List.of("radio", "bunks", "container"), random), "tower_" + Plan.pick(List.of("lattice", "concrete"), random), "yard_" + Plan.pick(List.of("mast", "fuel", "pit"), random)), random);
            for (int i = 0; i < parts.size(); i++) {
                b.add(parts.get(i), i * POST, 0, 0);
                if (i > 0) b.join(i - 1, i, null);
            }
            return b.plan(strength, size(columns));
        }
    },
    /** An army behind a wall with towers. */
    BASE(Puzzle.HARDEST, 3, 4, 14, 900, new Street("base", List.of("street_open", "street_cover", "street_truck"), 8, List.of("command", "armory", "barracks", "power"),
            List.of("garage", "pad", "canteen", "signals"), List.of(), List.of("gate"), 4, List.of("wall_plain", "wall_plain", "wall_post"))),
    /** A small freight station. The tracks end on both sides, because no line goes on from there. */
    STATION(2, 3, 4, 11, 300, new Street("station", List.of("track_open", "track_freight", "track_containers", "track_tanks", "track_engine"), 12, List.of("hall", "signal_box", "goods_shed"),
            List.of("crane", "fuel", "workshop"), List.of("hall"), List.of("end_buffers", "end_broken"), 8, List.of())),
    /** A power plant that stands still behind a fence. */
    PLANT(3, 3, 4, 12, 600, new Street("plant", List.of("street_pipes", "street_crates", "street_valve"), 8, List.of("turbine", "cooling", "control", "stores"),
            List.of("boiler", "switchyard", "tanks"), List.of("turbine"), List.of("gate"), 2, List.of("fence_mesh", "fence_mesh", "fence_solid")));

    static final Codec<CompoundKind> CODEC = StringRepresentable.fromEnum(CompoundKind::values);
    private static final int HEIGHT = 24, POST = 10, POST_DEPTH = 14;

    /** How hard it is to find its codes, see {@link Puzzle}. */
    final int strength;
    /** How many columns of lots it can have. */
    final int smallest, largest;
    /** How many blocks the ground under it may rise. */
    final int uneven;
    /** How many blocks from the middle of the world the first ones are. */
    final int away;

    private final Street street;

    CompoundKind(int strength, int smallest, int largest, int uneven, int away) { this(strength, smallest, largest, uneven, away, null); }

    CompoundKind(int strength, int smallest, int largest, int uneven, int away, Street street) {
        this.street = street;
        this.strength = strength;
        this.smallest = smallest;
        this.largest = largest;
        this.uneven = uneven;
        this.away = away;
    }

    @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }

    /** How much ground it takes. */
    BlockKey size(int columns) { return street.size(columns); }

    Plan plan(int columns, RandomSource random) { return street.plan(strength, columns, random); }
}
