package subvoid.sim.arms;

import java.util.List;

/**
 * Where the head, body, arms and legs of someone are. Sizes are those of a person who is 1.8 blocks tall and looks along z.
 */
public final class Figure {
    public enum Zone {
        HEAD(2), BODY(1), ARM(0.7), LEG(0.7), FOOT(0.7);

        public final double damage;

        Zone(double damage) { this.damage = damage; }
    }

    /** @param at how far along the line it was struck, in the same measure as the direction */
    public record Hit(Zone zone, double at) {}

    private record Part(Zone zone, double x0, double y0, double z0, double x1, double y1, double z1) {}

    private static final double HEIGHT = 1.8;
    /** Lying people have their feet this far behind them, and their middle this far up. */
    private static final double FEET_BEHIND = 1, LYING_HEIGHT = 0.3;
    private static final List<Part> PERSON = List.of(new Part(Zone.HEAD, -0.25, 1.38, -0.25, 0.25, 1.88, 0.25), new Part(Zone.BODY, -0.25, 0.7, -0.15, 0.25, 1.4, 0.15),
            new Part(Zone.ARM, -0.49, 0.7, -0.15, -0.25, 1.4, 0.15), new Part(Zone.ARM, 0.25, 0.7, -0.15, 0.49, 1.4, 0.15), new Part(Zone.LEG, -0.25, 0.22, -0.15, 0.25, 0.7, 0.15), new Part(Zone.FOOT, -0.25, 0, -0.15, 0.25, 0.22, 0.15));

    private Figure() {}

    /**
     * The first part that a line strikes, or null. The line starts at x, y, z, measured from the feet of someone, and goes on for dx, dy, dz.
     *
     * @param yaw where the body faces, in Minecraft's degrees
     * @param height how tall they are now, which is less when they crouch
     */
    public static Hit strike(double x, double y, double z, double dx, double dy, double dz, double yaw, double height, boolean lying) {
        double angle = Math.toRadians(yaw), sin = Math.sin(angle), cos = Math.cos(angle);
        double sideways = x * cos + z * sin, ahead = z * cos - x * sin, dSideways = dx * cos + dz * sin, dAhead = dz * cos - dx * sin;
        double[] from, way;
        if (lying) {
            // Their front is down, and their head points ahead.
            from = new double[] {sideways, ahead + FEET_BEHIND, LYING_HEIGHT - y};
            way = new double[] {dSideways, dAhead, -dy};
        } else {
            double scale = HEIGHT / height;
            from = new double[] {sideways, y * scale, ahead};
            way = new double[] {dSideways, dy * scale, dAhead};
        }
        Hit first = null;
        for (Part part : PERSON) {
            double at = enter(from, way, new double[] {part.x0, part.y0, part.z0}, new double[] {part.x1, part.y1, part.z1});
            if (at <= 1 && (first == null || at < first.at)) first = new Hit(part.zone, at);
        }
        return first;
    }

    /** How far along a line it enters a box, or infinity. */
    private static double enter(double[] from, double[] way, double[] low, double[] high) {
        double in = 0, out = Double.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            if (way[axis] == 0) {
                if (from[axis] < low[axis] || from[axis] > high[axis]) return Double.POSITIVE_INFINITY;
                continue;
            }
            double a = (low[axis] - from[axis]) / way[axis], b = (high[axis] - from[axis]) / way[axis];
            in = Math.max(in, Math.min(a, b));
            out = Math.min(out, Math.max(a, b));
        }
        return in <= out ? in : Double.POSITIVE_INFINITY;
    }
}
