package subvoid.mod.places;

import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Locale;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import subvoid.api.BlockKey;

/**
 * The kinds of {@link Compound}, and which pieces they have.
 *
 * <p>All but the outpost have lots on both sides of a street, which can also be a railway or a runway. Every lot faces the street, so a piece looks the same on both
 * sides. Under the street is a duct with a power and a data wire, and each lot gets both from there.
 */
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
    };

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

    CompoundKind(int strength, int smallest, int largest, int uneven, int away) {
        this.strength = strength;
        this.smallest = smallest;
        this.largest = largest;
        this.uneven = uneven;
        this.away = away;
    }

    @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }

    /** How much ground it takes. */
    abstract BlockKey size(int columns);

    abstract Plan plan(int columns, RandomSource random);
}
