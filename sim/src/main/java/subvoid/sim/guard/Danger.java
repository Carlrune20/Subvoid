package subvoid.sim.guard;

import java.util.ArrayList;
import java.util.List;

/** Where a guard knows that people were hit, so that nobody walks into the same fire again. It fades with time. */
public final class Danger {
    /** How far around a place it counts, in blocks, and how long, in ticks. */
    private static final double REACH = 4.5;
    private static final long LASTS = 1600;
    public static final double HIT = 0.2, DEATH = 1;
    /** From here on nobody goes there alone, and from here on nobody goes there at all. */
    public static final double RISKY = 0.25, DEADLY = 1.1;

    private record Mark(double x, double y, double z, double weight, long when) {
        double left(long now) { return Math.clamp(1 - (now - when) / (double) LASTS, 0, 1); }
    }

    private final List<Mark> marks = new ArrayList<>();

    public void add(double x, double y, double z, double weight, long now) {
        marks.removeIf(mark -> mark.left(now) <= 0);
        marks.add(new Mark(x, y, z, weight, now));
    }

    /** How dangerous a place is. One death right there is 1. */
    public double at(double x, double y, double z, long now) {
        double all = 0;
        for (Mark mark : marks) {
            double far = Math.sqrt((mark.x - x) * (mark.x - x) + (mark.y - y) * (mark.y - y) + (mark.z - z) * (mark.z - z));
            if (far < REACH) all += mark.weight * mark.left(now) * Math.min(1, 1.5 * (1 - far / REACH));
        }
        return all;
    }

    public boolean none(long now) { return marks.stream().allMatch(mark -> mark.left(now) <= 0); }

    /** Takes over what someone else knows. */
    public void learn(Danger other) { for (Mark mark : other.marks) if (!marks.contains(mark)) marks.add(mark); }

    public void forget() { marks.clear(); }
}
