package subvoid.sim.sound;

/**
 * Collects what rays from the ear find around it, and works out how the place echoes. Each leg of a ray ends at a surface or in the open.
 * How long an echo lasts follows from how far sound goes between two surfaces and from how much each of them soaks up. Open sky soaks up everything.
 */
public final class Surroundings {
    /** Blocks that sound travels in a second. */
    public static final double SPEED = 343;
    private static final double LONGEST = 4.5, SHORTEST = 0.1;
    /** Nothing in a game is as bare as the materials in tables: there is always furniture, and someone who listens. */
    private static final double LEAST = 0.04, MORE = 2.2;
    /** Share of high sound that air takes on each block. */
    private static final double AIR = 0.0025;
    private static final double SIDEWAYS = 0.5, NEAR = 5;

    private double hits, length, low, mid, high, rough, near;
    private double legs, up, sky, sides, walls;

    /**
     * @param gain how loud the echo is, 0 to 1, next to the sound itself
     * @param decay seconds until it is gone
     * @param low how many times longer low sounds last
     * @param high the same for high sounds
     * @param early seconds until the first reflection
     * @param late seconds until the rest follows
     * @param diffusion 0 to 1, how evenly the echo spreads. Flat and smooth walls flutter
     * @param open 0 to 1, how much of the sky can be seen
     * @param walls 0 to 1, how much around an open place is made of hard walls
     */
    public record Echo(double gain, double decay, double low, double high, double early, double late, double diffusion, double open, double walls) {
        public static final Echo NONE = new Echo(0, SHORTEST, 1, 1, 0, 0, 1, 1, 0);

        /** Part of the way to another echo, so that it does not jump when someone walks through a door. */
        public Echo toward(Echo to, double part) {
            return new Echo(mix(gain, to.gain, part), mix(decay, to.decay, part), mix(low, to.low, part), mix(high, to.high, part), mix(early, to.early, part), mix(late, to.late, part),
                    mix(diffusion, to.diffusion, part), mix(open, to.open, part), mix(walls, to.walls, part));
        }

        private static double mix(double from, double to, double part) { return from + (to - from) * part; }
    }

    /**
     * A ray that meets a surface.
     *
     * @param first whether it comes straight from the ear
     * @param rise how steeply it goes up, -1 to 1
     * @param upright whether the surface is a wall and not a floor or a ceiling
     */
    public void hit(boolean first, double rise, boolean upright, double distance, Surface surface) {
        hits++;
        legs++;
        length += distance;
        low += soaked(surface.low());
        mid += soaked(surface.mid());
        high += soaked(surface.high());
        rough += surface.rough();
        if (!first) return;
        near += Math.min(distance, 40);
        if (rise > 0) up++;
        if (Math.abs(rise) > SIDEWAYS || !upright) return;
        sides++;
        if (distance > NEAR) walls += 1 - soaked(surface.mid());
    }

    /** A ray that leaves into the sky. */
    public void escape(boolean first, double rise) {
        legs++;
        low++;
        mid++;
        high++;
        if (!first) return;
        near += 40;
        if (rise > 0) {
            up++;
            sky++;
        }
        if (Math.abs(rise) <= SIDEWAYS) sides++;
    }

    private static double soaked(double share) { return Math.min(1, LEAST + MORE * share); }

    public Echo echo(int rays) {
        if (hits == 0) return Echo.NONE;
        double way = Math.max(1, length / hits), middle = decay(mid / legs, way, AIR / 4), open = up == 0 ? 0 : sky / up;
        // The room constant of a room with walls as long as one and a half free paths.
        double soaked = Math.min(0.99, mid / legs), constant = 13.5 * way * way * soaked / (1 - soaked);
        double gain = Math.clamp(Math.sqrt(12 / constant), 0.12, 0.8) * (1 - open) * Math.clamp(middle / 0.3, 0, 1);
        return new Echo(gain, middle, Math.clamp(decay(low / legs, way, 0) / middle, 0.5, 1.6), Math.clamp(decay(high / legs, way, AIR) / middle, 0.15, 1.1),
                Math.clamp(1.2 * near / rays / SPEED, 0.002, 0.08), Math.clamp(way / SPEED, 0.004, 0.09), Math.clamp(0.55 + 0.5 * rough / hits, 0, 1), open, sides == 0 ? 0 : walls / sides);
    }

    private static double decay(double soaked, double way, double air) { return Math.clamp(13.8 * way / SPEED / (-Math.log(1 - Math.min(0.999, soaked)) + air * way), SHORTEST, LONGEST); }
}
