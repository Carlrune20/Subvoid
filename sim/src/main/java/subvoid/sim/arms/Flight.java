package subvoid.sim.arms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** What happens to a bullet on its way through walls and bodies. */
public final class Flight {
    /** The share that a bullet loses in one block of the strongest material it gets through, and how much less that is for each step below. */
    private static final double LOSS = 1.25, EASIER = 0.5;
    /** The share that a bullet loses in a body. Weak ones stay in it. */
    private static final double BODY_LOSS = 0.45;
    private static final int THROUGH_BODIES = 2;
    /** A bullet with less than this left falls down. */
    private static final double SPENT = 0.1;

    /**
     * Something in the way.
     *
     * @param enter how far the bullet flies before it gets there
     * @param exit how far it has flown when it comes out
     * @param tier how strong it is, or {@link #BODY}
     */
    public record Obstacle<T>(double enter, double exit, int tier, T what) {}

    /**
     * Something that a bullet struck.
     *
     * @param left the share of the bullet that got this far
     * @param through whether it came out on the other side
     */
    public record Strike<T>(Obstacle<T> obstacle, double left, boolean through) {}

    public static final int BODY = -1;

    private Flight() {}

    /** Everything that a bullet strikes, in order. After the last one it either stopped or flew on. */
    public static <T> List<Strike<T>> through(int power, List<Obstacle<T>> obstacles) {
        List<Strike<T>> strikes = new ArrayList<>();
        double left = 1, reached = 0;
        for (Obstacle<T> obstacle : obstacles.stream().sorted(Comparator.comparingDouble(Obstacle::enter)).toList()) {
            // Shapes that overlap only count once.
            double thickness = obstacle.exit - Math.max(reached, obstacle.enter);
            if (thickness <= 0 && obstacle.tier != BODY) continue;
            double after = left - (obstacle.tier == BODY ? bodyLoss(power) : loss(power, obstacle.tier, thickness));
            boolean through = after >= SPENT;
            strikes.add(new Strike<>(obstacle, left, through));
            if (!through) break;
            left = after;
            if (obstacle.tier != BODY) reached = Math.max(reached, obstacle.exit);
        }
        return strikes;
    }

    /** The share of a bullet that is lost in this much of a material. */
    static double loss(int power, int tier, double thickness) { return power < tier ? 1 : thickness * LOSS * Math.pow(EASIER, power - tier); }

    private static double bodyLoss(int power) { return power < THROUGH_BODIES ? 1 : BODY_LOSS; }
}
