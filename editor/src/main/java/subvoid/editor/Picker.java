package subvoid.editor;

import java.util.List;
import org.joml.Vector3f;
import subvoid.api.BlockKey;
import subvoid.api.Side;
import subvoid.blueprint.BlockRef;
import subvoid.blueprint.Catalog;
import subvoid.blueprint.Site;

/** Finds what the mouse points at. */
final class Picker {
    private static final List<Catalog.Box> WHOLE = List.of(new Catalog.Box(0, 0, 0, 1, 1, 1));

    /**
     * @param block the block that was hit, or null for the work floor
     * @param free the position in front of it, where a new block would go
     */
    record Hit(BlockKey block, BlockKey free, Side side, Vector3f point) {}

    private Picker() {}

    /**
     * @param top the highest layer that can be hit
     * @param floor height of the work floor, which catches rays that miss every block
     */
    static Hit pick(Site site, Catalog catalog, Vector3f eye, Vector3f ray, int top, int floor) {
        BlockKey size = site.size();
        Hit best = null;
        float nearest = Float.MAX_VALUE;
        if (Math.abs(ray.y) > 1e-5) {
            float t = (floor - eye.y) / ray.y;
            Vector3f p = new Vector3f(ray).mul(t).add(eye);
            BlockKey at = new BlockKey((int) Math.floor(p.x), floor, (int) Math.floor(p.z));
            if (t > 0 && ray.y < 0 && site.contains(at)) {
                best = new Hit(null, at, Side.UP, p);
                nearest = t;
            }
        }
        float[] span = span(eye, ray, 0, 0, 0, size.x(), Math.min(top + 1, size.y()), size.z());
        if (span == null) return best;
        // Walk from block to block along the ray, starting where it enters the site.
        float start = Math.max(span[0], 0) + 1e-4f;
        Vector3f p = new Vector3f(ray).mul(start).add(eye);
        int[] at = {(int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z)};
        float[] next = new float[3], every = new float[3];
        for (int i = 0; i < 3; i++) {
            float d = ray.get(i);
            every[i] = d == 0 ? Float.MAX_VALUE : Math.abs(1 / d);
            next[i] = d == 0 ? Float.MAX_VALUE : ((d > 0 ? at[i] + 1 : at[i]) - eye.get(i)) / d;
        }
        for (float t = start; t < Math.min(span[1], nearest); ) {
            BlockKey key = new BlockKey(at[0], at[1], at[2]);
            BlockRef block = site.get(key);
            if (block != null && !block.air()) {
                Catalog.State state = catalog.state(block);
                for (Catalog.Box b : state == null || state.shape().isEmpty() ? WHOLE : state.shape()) {
                    float[] hit = span(eye, ray, key.x() + b.x0(), key.y() + b.y0(), key.z() + b.z0(), key.x() + b.x1(), key.y() + b.y1(), key.z() + b.z1());
                    if (hit == null || hit[0] < 0 || hit[0] >= nearest) continue;
                    nearest = hit[0];
                    Side side = Side.of((int) hit[2]);
                    best = new Hit(key, key.next(side), side, new Vector3f(ray).mul(hit[0]).add(eye));
                }
                if (best != null && key.equals(best.block)) return best;
            }
            int axis = next[0] < next[1] ? next[0] < next[2] ? 0 : 2 : next[1] < next[2] ? 1 : 2;
            t = next[axis];
            next[axis] += every[axis];
            at[axis] += ray.get(axis) > 0 ? 1 : -1;
        }
        return best;
    }

    /** Where a ray enters and leaves a box and the side it enters by, or null if it misses. */
    private static float[] span(Vector3f eye, Vector3f ray, double x0, double y0, double z0, double x1, double y1, double z1) {
        double[] lo = {x0, y0, z0}, hi = {x1, y1, z1};
        double in = Double.NEGATIVE_INFINITY, out = Double.POSITIVE_INFINITY;
        int side = 0;
        for (int i = 0; i < 3; i++) {
            double d = ray.get(i), e = eye.get(i);
            if (d == 0) {
                if (e < lo[i] || e > hi[i]) return null;
                continue;
            }
            double a = (lo[i] - e) / d, b = (hi[i] - e) / d;
            if (Math.min(a, b) > in) {
                in = Math.min(a, b);
                side = (i == 0 ? Side.WEST : i == 1 ? Side.DOWN : Side.NORTH).ordinal() + (d > 0 ? 0 : 1);
            }
            out = Math.min(out, Math.max(a, b));
        }
        return in < out && out > 0 ? new float[] {(float) in, (float) out, side} : null;
    }
}
