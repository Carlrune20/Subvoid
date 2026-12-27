package subvoid.sim.sky;

import java.util.List;

/** How hard the wind blows, in meters a second. The clock and the weather alone decide, so every place has the same wind before its height and its surroundings count. */
public final class Wind {
    /** Wind on an open field in fair weather, and how far it goes up and down from there. */
    private static final double USUAL = 7, VARIES = 3.5;
    /** What rain and thunder add at their worst, and the share of it all that gusts add or take. */
    private static final double RAIN = 3, THUNDER = 9, GUSTS = 0.14;
    /** Height with the usual wind, and the share that each block above it adds. */
    private static final double FIELD = 72, RISE = 0.006, LEAST = 0.6, MOST = 1.5;

    /** A wave that takes this many ticks, from somewhere in it. They never line up again in the same way. */
    private record Wave(double ticks, double start, double share) {
        double at(double time) { return share * Math.sin(2 * Math.PI * time / ticks + start); }
    }

    private static final List<Wave> SLOW = List.of(new Wave(17_300, 0.4, 0.5), new Wave(7_100, 2.1, 0.3), new Wave(2_630, 4, 0.2)),
            QUICK = List.of(new Wave(311, 0, 0.6), new Wave(137, 1, 0.4));

    private Wind() {}

    private static double sum(List<Wave> waves, double time) { return waves.stream().mapToDouble(wave -> wave.at(time)).sum(); }

    /**
     * The wind over an open field.
     *
     * @param rain how much it rains, from 0 to 1. So is {@code thunder}
     */
    public static double strength(double ticks, double rain, double thunder) {
        return (USUAL + VARIES * sum(SLOW, ticks) + RAIN * rain + THUNDER * thunder) * (1 + GUSTS * sum(QUICK, ticks));
    }

    /** How much of it there is at a height, compared to the field. */
    public static double high(double y) { return Math.clamp(1 + (y - FIELD) * RISE, LEAST, MOST); }

    /** What a rotor makes of the wind. Its speed grows with the wind and its torque with the square of that, so twice the wind is eight times the power. */
    public record Rotor(double rpm, double torque, double limit) {
        /** Three long blades in front of a tower, and an upright one that is smaller and stands more wind. */
        public static final Rotor LONG = new Rotor(8, 0.72, 120), UPRIGHT = new Rotor(8, 0.3, 200);
        /** Weaker wind does not turn it, and stronger wind gives no more torque. */
        public static final double STARTS = 3, FULL = 16;
        /** Speeds are multiples of this, because every new speed goes out to everyone who sees it. */
        public static final int STEP = 4;
        /** Seconds that it lasts for each turn a minute above its limit, and how much of that a slower rotor gets back in a second. */
        private static final double LASTS = 1000, EASES = 0.02;

        public double speed(double wind) { return wind < STARTS ? 0 : rpm * wind; }

        public double torque(double wind) { return wind < STARTS ? 0 : torque * Math.pow(Math.min(wind, FULL), 2); }

        /** The step for a speed. It stays at the last one until the speed is clearly past the next. */
        public static int step(double speed, int last) { return Math.abs(speed - last) < STEP * 0.75 ? last : (int) Math.round(speed / STEP) * STEP; }

        /** How worn it is after a second at a speed, from 0 to 1, where it breaks. */
        public double wear(double before, double speed) {
            double over = Math.abs(speed) - limit;
            return Math.clamp(before + (over > 0 ? over / LASTS : -EASES), 0, 1);
        }
    }
}
