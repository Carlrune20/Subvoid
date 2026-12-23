package subvoid.sim.arms;

/** Keeps a shooter from shooting faster than their gun can, but forgives an uneven connection. */
public final class Trigger {
    /** How far ahead of its time a shot may come, in milliseconds. */
    private static final double FORGIVEN = 250;

    private double next;

    /** Whether a gun can shoot at this moment. If it does, the next shot has to wait. */
    public boolean pull(double now, double between) {
        if (now + FORGIVEN < next) return false;
        next = Math.max(now, next) + between;
        return true;
    }
}
