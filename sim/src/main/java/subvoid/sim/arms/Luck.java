package subvoid.sim.arms;

import java.util.SplittableRandom;

/** Chance that comes out the same for everyone who knows the number of the shot. That way the shooter sees at once what the server will decide. */
public final class Luck {
    private static final long STRAY = 0x5D1E, JAM = 0x7A33;

    private Luck() {}

    private static SplittableRandom of(int shot, long what) { return new SplittableRandom(shot * 0x9E3779B97F4A7C15L ^ what); }

    /** How far bullet number {@code pellet} of a shot strays, up and to the side, in degrees. Most of them stay close to the middle. */
    public static double[] stray(int shot, int pellet, double spread) {
        SplittableRandom random = of(shot * 64 + pellet, STRAY);
        double far = spread * Math.sqrt(random.nextDouble()) * (0.5 + random.nextDouble() / 2), angle = random.nextDouble() * 2 * Math.PI;
        return new double[] {far * Math.sin(angle), far * Math.cos(angle)};
    }

    public static boolean jams(int shot, double chance) { return of(shot, JAM).nextDouble() < chance; }
}
