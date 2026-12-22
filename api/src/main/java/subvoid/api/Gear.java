package subvoid.api;

import java.util.Locale;

/** A loose gear. Two gears side by side mesh if their teeth add up to {@link #BESIDE}: small with large, and medium with medium. */
public record Gear(Grade grade, Size size) {
    public static final int BESIDE = 24;

    public enum Size {
        SMALL(8), MEDIUM(12), LARGE(16);

        public final int teeth;

        Size(int teeth) { this.teeth = teeth; }
    }

    public enum Grade {
        BASIC(30), INDUSTRIAL(60), MILITARY(120), ADVANCED(240);

        /** Most torque that a medium gear passes on without losing teeth. A smaller one takes less, because the force on its teeth is higher. */
        public final int strength;

        Grade(int strength) { this.strength = strength; }
    }

    /** Such as "basic_small". */
    public String id() { return (grade + "_" + size).toLowerCase(Locale.ROOT); }

    /** @throws IllegalArgumentException if there is no such gear */
    public static Gear of(String id) {
        for (Grade grade : Grade.values()) for (Size size : Size.values()) if (new Gear(grade, size).id().equals(id)) return new Gear(grade, size);
        throw new IllegalArgumentException("There is no gear called " + id);
    }

    /** How hard this torque is on its teeth. Above 1 it loses some. */
    public double strain(double torque) { return torque * Size.MEDIUM.teeth / size.teeth / grade.strength; }
}
