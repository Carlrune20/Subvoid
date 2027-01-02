package subvoid.sim.sound;

/**
 * What a surface does to sound.
 *
 * @param low share of low-pitched sound it soaks up, 0 to 1
 * @param mid the same for the middle band
 * @param high the same for the high band
 * @param rough 0 mirrors sound and 1 scatters it in all directions
 * @param loss decibels lost by sound that goes through one block of it
 */
public record Surface(double low, double mid, double high, double rough, double loss) {
    public static final Surface STONE = new Surface(0.02, 0.03, 0.05, 0.8, 42), WATER = new Surface(0.01, 0.01, 0.02, 0.1, 20);
    /** Thinner than this, in decibels, sound goes on as if nothing was there. Leaves, gratings and fences are like that. */
    private static final double THIN = 5;

    public boolean thin() { return loss < THIN; }
}
