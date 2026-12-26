package subvoid.sim.guard;

/**
 * How well a guard fights.
 *
 * @param reaction ticks from seeing someone to the first shot
 * @param steady how far off their aim stays at best, in degrees
 * @param settles ticks until most of the first error is gone
 */
public record Skill(int reaction, double steady, double settles) {
    public static final Skill GUARD = new Skill(20, 2.3, 24), LEADER = new Skill(13, 1.5, 16);

    private static final double FIRST = 6, FAR = 80, CHASING = 9, FLINCH = 2.5, SHAKING = 1.2;

    /**
     * How far off the next shot may be, in degrees. The first shots at someone mostly miss, so that they have a moment to react.
     *
     * @param aimed ticks that the guard has had them in sight
     * @param speed how fast the target moves across, in blocks a tick
     * @param fear from 0 to 1
     * @param hurt whether the guard was hit a moment ago
     */
    public double error(double aimed, double distance, double speed, double fear, boolean hurt) {
        return (steady + FIRST * Math.exp(-aimed / settles) + CHASING * speed + (hurt ? FLINCH : 0)) * (1 + distance / FAR) * (1 + SHAKING * fear);
    }
}
