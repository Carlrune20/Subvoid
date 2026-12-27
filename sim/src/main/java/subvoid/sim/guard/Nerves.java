package subvoid.sim.guard;

/** How afraid a guard is, from 0 to 1. Fear goes away with time, but without a leader some of it stays. */
public final class Nerves {
    private static final double LEADER = 0.85, MATE = 0.25, HIT = 0.12, CALMS = 1 / 700.0, ALONE = 0.25, PANIC = 0.6;

    private double fear;
    private boolean leaderless;

    public double fear() { return fear; }

    /** Whether they think more of themselves than of the squad. */
    public boolean panics() { return fear > PANIC; }

    /** Whether they lost their leader and have none since. Nobody gives them orders. */
    public boolean leaderless() { return leaderless; }

    public void leaderDied() {
        leaderless = true;
        scare(LEADER);
    }

    public void mateDied() { scare(MATE); }

    public void hit() { scare(HIT); }

    /** Another leader is there, or the fight is long over. */
    public void led() { leaderless = false; }

    private void scare(double by) { fear = Math.min(1, fear + by); }

    /** One tick goes by. Returns whether they have just got over their panic. */
    public boolean tick() {
        boolean before = panics();
        fear = Math.max(Math.min(fear, leaderless ? ALONE : 0), fear - CALMS);
        return before && !panics();
    }
}
