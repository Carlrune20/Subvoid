package subvoid.mod.places;

import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Locale;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.Nullable;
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
    PLANT(3, 5, 6, 14, 600, new Street("plant", List.of("street_pipes", "street_crates", "street_valve"), 8, List.of("turbine", "cooling", "control", "stores", "reactor_1", "reactor_2"),
            List.of("boiler", "switchyard", "tanks"), List.of("turbine", "reactor_1", "reactor_2"), List.of("gate"), 2, List.of("fence_mesh", "fence_mesh", "fence_solid"), Under.PLANT)),
    /** Where they looked into things that they should not have looked into. */
    LAB(Puzzle.HARDEST, 3, 4, 12, 1200, new Street("lab", List.of("street_walk", "street_check", "street_crates"), 8, List.of("reception", "servers", "containment", "energy"),
            List.of("cleanroom", "greenhouse", "quarters", "dish"), List.of(), List.of("gate"), 4, List.of("wall_plain", "wall_plain", "wall_glass"), Under.LAB)),
    /** A runway with a tower. The planes that are left do not fly. */
    AIRFIELD(3, 4, 5, 12, 700, new Street("airfield", List.of("runway_open", "runway_open", "runway_plane", "runway_wreck", "runway_loading"), 16, List.of("tower", "hangar", "ready", "fuel"),
            List.of("radar", "cargo", "helipad", "repair", "crew"), List.of("hangar"), List.of("end_lights", "end_barrier"), 8, List.of()));

    /** What lies under the big ones. The codes for the locked stairs and for the last room are on the computers of the office and the watch. */
    private static final class Under {
        static final Deep BASE = new Deep("base_deep", List.of(
                level("clean", 0.1, "white", 230, 5, List.of("closet", "bath", "duty"),
                        zone("warm", List.of("reception", "canteen", "batteries"), List.of("lounge"), 4),
                        zone("amber", List.of("power"), List.of("storage", "quarters", "washroom"), 3)),
                level("clean", 0.25, "white", 190, 6, List.of("closet", "nook", "duty"),
                        zone("white", List.of("office", "operations", "batteries"), List.of("meeting", "desks", "records", "clinic"), 5),
                        zone("warm", List.of("court"), List.of("quarters", "gym", "washroom", "lounge"), 3),
                        zone("amber", List.of("power"), List.of("cells", "ammo", "garage", "storage", "range", "gearworks"), 3)),
                level("tunnel", 0.6, "amber", 100, 7, List.of("pipes", "closet", "duty"),
                        zone("red", List.of("watch", "batteries"), List.of("cells", "ammo", "records"), 4),
                        zone("orange", List.of("power"), List.of("depot", "pumps", "storage", "gallery", "fans", "hoist"), 3)),
                level("tunnel", 0.8, "red", 100, 7, List.of("pipes", "closet"),
                        zone("magenta", List.of("vault", "batteries"), List.of("ammo", "records"), 3),
                        zone("orange", List.of("power", "gallery"), List.of("pumps", "hoist", "gearworks", "workshop"), 4))), 1);
        static final Deep PLANT = new Deep("plant_deep", List.of(
                level("clean", 0.1, "white", 230, 5, List.of("closet", "bath", "duty"),
                        zone("warm", List.of("reception", "canteen", "batteries"), List.of("lounge"), 4),
                        zone("white", List.of("power", "desks"), List.of("quarters", "washroom"), 3)),
                level("clean", 0.25, "white", 190, 6, List.of("closet", "nook", "bath"),
                        zone("warm", List.of("office", "batteries"), List.of("meeting", "desks", "records", "court"), 4),
                        zone("cyan", List.of("control", "power", "fans"), List.of("switchgear", "workshop", "storage"), 5),
                        zone("white", List.of("gym"), List.of("clinic", "washroom", "lounge"), 2)),
                level("tunnel", 0.5, "cyan", 100, 7, List.of("pipes", "closet", "duty"),
                        zone("red", List.of("watch", "batteries", "hoist"), List.of("casks", "storage"), 4),
                        zone("orange", List.of("steam", "power"), List.of("gallery", "pumps", "switchgear"), 4)),
                level("tunnel", 0.7, "orange", 100, 7, List.of("pipes", "closet"),
                        zone("red", List.of("vault", "batteries"), List.of("casks"), 3),
                        zone("amber", List.of("power", "steam", "gearworks"), List.of("depot", "workshop", "fans"), 4),
                        zone("green", List.of("pumps"), List.of("gallery", "storage"), 2))), 1);
        static final Deep LAB = new Deep("lab_deep", List.of(
                level("clean", 0.1, "white", 230, 5, List.of("closet", "bath", "duty"),
                        zone("warm", List.of("reception", "canteen", "batteries"), List.of("lounge"), 4),
                        zone("cyan", List.of("power"), List.of("storage", "quarters", "washroom"), 3)),
                level("clean", 0.25, "white", 200, 5, List.of("closet", "nook", "duty"),
                        zone("white", List.of("office", "chemistry", "batteries"), List.of("desks", "meeting", "records"), 5),
                        zone("cyan", List.of("power"), List.of("cold", "servers", "clinic"), 3),
                        zone("warm", List.of("court"), List.of("gym", "beds_dark"), 2)),
                level("clean", 0.45, "blue", 120, 6, List.of("nook", "closet", "bath"),
                        zone("green", List.of("specimens", "gallery", "batteries"), List.of("chemistry", "cold"), 4),
                        zone("purple", List.of("power"), List.of("beds_dark", "records", "servers", "desks", "workshop", "fans"), 4)),
                level("tunnel", 0.6, "cyan", 100, 7, List.of("pipes", "closet", "duty"),
                        zone("red", List.of("watch", "batteries"), List.of("specimens", "records"), 4),
                        zone("green", List.of("power"), List.of("pumps", "cold", "hoist", "gallery", "fans"), 3)),
                level("tunnel", 0.85, "purple", 100, 7, List.of("pipes", "closet"),
                        zone("red", List.of("vault", "batteries"), List.of("beds_dark"), 3),
                        zone("magenta", List.of("power"), List.of("specimens", "pumps", "gearworks", "gallery"), 4))), 2);

        private static Level.Design level(String style, double wild, String light, int bright, int apart, List<String> small, Level.Zone... zones) { return new Level.Design(style, wild, light, bright, apart, List.of(zones), small); }

        private static Level.Zone zone(String light, List<String> must, List<String> may, int rooms) { return new Level.Zone(light, must, may, rooms); }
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

    /** What the level is like that a piece is on, or null if it is not under the ground. */
    static @Nullable Level.Design design(String part, int depth) {
        if (!Deep.under(part)) return null;
        for (CompoundKind kind : values()) if (kind.deep() && part.startsWith(kind.street.deep().folder() + "/")) return depth < 1 || depth > kind.street.deep().levels().size() ? null : kind.street.deep().levels().get(depth - 1);
        return null;
    }

    /** Whether there are levels under it. */
    boolean deep() { return street != null && street.deep() != null; }

    /** How much ground it takes. */
    BlockKey size(int columns) { return street.size(columns); }

    Plan plan(int columns, RandomSource random) { return street.plan(strength, columns, random); }
}
