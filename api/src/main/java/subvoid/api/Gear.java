package subvoid.api;

import java.util.List;
import java.util.Locale;

/**
 * A toothed wheel. Cogwheels are for shafts in the open, a block or a diagonal apart. Gears are a quarter of their size, and are for
 * the inside of gearboxes.
 */
public record Gear(Grade grade, Size size) {
    /** Teeth of two wheels side by side that mesh, together: small with small for cogwheels, and small with large or medium with medium for gears. */
    public static final int BESIDE = 24;
    /** The same for two cogwheels at a diagonal: small with large. */
    public static final int DIAGONAL = 36;
    /** Every way to go from one cogwheel to another that it could touch. The opposite ways are left out. */
    public static final List<BlockKey> REACH = List.of(new BlockKey(1, 0, 0), new BlockKey(0, 1, 0), new BlockKey(0, 0, 1),
            new BlockKey(1, 1, 0), new BlockKey(1, -1, 0), new BlockKey(1, 0, 1), new BlockKey(1, 0, -1), new BlockKey(0, 1, 1), new BlockKey(0, 1, -1));

    public enum Size {
        SMALL(8, false), MEDIUM(12, false), LARGE(16, false), SMALL_COGWHEEL(12, true), LARGE_COGWHEEL(24, true);

        public final int teeth;
        /** Whether it goes on a shaft in the open, rather than into a gearbox. */
        public final boolean cogwheel;

        Size(int teeth, boolean cogwheel) {
            this.teeth = teeth;
            this.cogwheel = cogwheel;
        }
    }

    public enum Grade {
        BASIC(30), INDUSTRIAL(60), MILITARY(120), ADVANCED(240);

        /** Most torque that twelve teeth pass on without breaking. Fewer take less, because the force on each is higher. */
        public final int strength;

        Grade(int strength) { this.strength = strength; }
    }

    private static final int TWELVE = 12;

    /** Teeth of two cogwheels this far apart that mesh, together. If they have more, they are in each other's way. */
    public static int between(BlockKey way) { return Math.abs(way.x()) + Math.abs(way.y()) + Math.abs(way.z()) == 1 ? BESIDE : DIAGONAL; }

    /** Such as "basic_small". */
    public String id() { return (grade + "_" + size).toLowerCase(Locale.ROOT); }

    /** @throws IllegalArgumentException if there is no such gear */
    public static Gear of(String id) {
        for (Grade grade : Grade.values()) for (Size size : Size.values()) if (new Gear(grade, size).id().equals(id)) return new Gear(grade, size);
        throw new IllegalArgumentException("There is no gear called " + id);
    }

    /** @throws IllegalArgumentException if there is no such gear, or it does not go on a shaft in the open */
    public static Gear cogwheel(String id) {
        Gear gear = of(id);
        if (!gear.size.cogwheel) throw new IllegalArgumentException(id + " is for gearboxes. A shaft takes " + gear.grade.name().toLowerCase(Locale.ROOT) + "_small_cogwheel or a large one");
        return gear;
    }

    /** @throws IllegalArgumentException if there is no such gear, or it is too big for a gearbox */
    static Gear small(String id) {
        Gear gear = of(id);
        if (gear.size.cogwheel) throw new IllegalArgumentException(id + " is too big for a gearbox");
        return gear;
    }

    /** How hard this torque is on its teeth. Above 1 it loses some. */
    public double strain(double torque) { return torque * TWELVE / size.teeth / grade.strength; }
}
