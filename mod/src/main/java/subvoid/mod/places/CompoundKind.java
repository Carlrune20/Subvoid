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
            List.of("garage", "pad", "canteen", "signals"), List.of(), List.of("gate"), 4, List.of("wall_plain", "wall_plain", "wall_post"), Under.BASE)),
    /** A small freight station. The tracks end on both sides, because no line goes on from there. */
    STATION(2, 3, 4, 11, 300, new Street("station", List.of("track_open", "track_freight", "track_containers", "track_tanks", "track_engine"), 12, List.of("hall", "signal_box", "goods_shed"),
            List.of("crane", "fuel", "workshop"), List.of("hall"), List.of("end_buffers", "end_broken"), 8, List.of())),
    /** A power plant behind a fence. Nobody seems to be there, but far below its reactor runs. */
    PLANT(3, 3, 4, 12, 600, new Street("plant", List.of("street_pipes", "street_crates", "street_valve"), 8, List.of("turbine", "cooling", "control", "stores"),
            List.of("boiler", "switchyard", "tanks"), List.of("turbine"), List.of("gate"), 2, List.of("fence_mesh", "fence_mesh", "fence_solid"), Under.PLANT)),
    /** Where they looked into things that they should not have looked into. */
    LAB(Puzzle.HARDEST, 3, 4, 12, 1200, new Street("lab", List.of("street_walk", "street_check", "street_crates"), 8, List.of("reception", "servers", "containment", "energy"),
            List.of("cleanroom", "greenhouse", "quarters", "dish"), List.of(), List.of("gate"), 4, List.of("wall_plain", "wall_plain", "wall_glass"), Under.LAB)),
    /** A runway with a tower. The planes that are left do not fly. */
    AIRFIELD(3, 4, 5, 12, 700, new Street("airfield", List.of("runway_open", "runway_open", "runway_plane", "runway_wreck", "runway_loading"), 16, List.of("tower", "hangar", "ready", "fuel"),
            List.of("radar", "cargo", "helipad", "repair", "crew"), List.of("hangar"), List.of("end_lights", "end_barrier"), 8, List.of()));

    /** What lies under the big ones. The codes for the locked stairs and for the last room are on the computers of the office and the watch. */
    private static final class Under {
        static final Deep BASE = new Deep("base_deep", List.of(
                new Deep.Level("clean", 4, List.of("power", "reception"), List.of("canteen", "quarters", "lounge", "washroom", "storage"), 6),
                new Deep.Level("clean", 6, List.of("power", "office", "operations"), List.of("desks", "meeting", "gym", "range", "clinic", "storage", "cells", "ammo", "quarters", "records", "garage"), 10),
                new Deep.Level("tunnel", 6, List.of("power", "watch"), List.of("cells", "ammo", "records", "pumps", "storage"), 6),
                new Deep.Level("tunnel", 7, List.of("power", "vault"), List.of("pumps", "ammo", "storage", "workshop"), 6)), 1);
        static final Deep PLANT = new Deep("plant_deep", List.of(
                new Deep.Level("clean", 4, List.of("power", "reception"), List.of("canteen", "desks", "lounge", "quarters", "washroom"), 6),
                new Deep.Level("clean", 6, List.of("power", "office", "control"), List.of("desks", "meeting", "storage", "workshop", "switchgear", "gym", "clinic", "records"), 9),
                new Deep.Level("tunnel", 6, List.of("power", "watch", "steam"), List.of("switchgear", "pumps", "storage", "casks"), 6),
                new Deep.Level("tunnel", 7, List.of("power", "vault", "steam"), List.of("casks", "pumps", "storage", "workshop"), 7)), 1);
        static final Deep LAB = new Deep("lab_deep", List.of(
                new Deep.Level("clean", 4, List.of("power", "reception"), List.of("canteen", "quarters", "lounge", "washroom", "storage"), 6),
                new Deep.Level("clean", 6, List.of("power", "office", "chemistry"), List.of("desks", "meeting", "cold", "servers", "clinic", "records", "beds_dark", "gym"), 10),
                new Deep.Level("clean", 6, List.of("power", "specimens"), List.of("cold", "servers", "chemistry", "beds_dark", "records", "workshop", "desks"), 8),
                new Deep.Level("tunnel", 6, List.of("power", "watch"), List.of("specimens", "pumps", "records", "cold", "storage"), 6),
                new Deep.Level("tunnel", 7, List.of("power", "vault"), List.of("pumps", "beds_dark", "storage", "specimens"), 6)), 2);
    }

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
