package subvoid.sim.sound;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class SurroundingsTest {
    private static final Surface CONCRETE = new Surface(0.01, 0.02, 0.03, 0.9, 45), STEEL = new Surface(0.05, 0.05, 0.04, 0.35, 38), CARPET = new Surface(0.02, 0.05, 0.15, 0.9, 10), FOAM = new Surface(0.2, 0.5, 0.7, 0.9, 10);

    /** A box without a lid, or with one. Rays start in its middle, 1.6 blocks above the floor, and bounce off at random. */
    private static Surroundings.Echo box(double wide, double high, boolean roof, Surface surface) {
        Surroundings around = new Surroundings();
        Random random = new Random(1);
        int rays = 600;
        for (int i = 0; i < rays; i++) {
            double[] at = {0, 1.6, 0}, size = {wide / 2, high, wide / 2};
            for (int leg = 0; leg < 4; leg++) {
                double[] way = {random.nextGaussian(), random.nextGaussian(), random.nextGaussian()};
                double length = Math.sqrt(way[0] * way[0] + way[1] * way[1] + way[2] * way[2]), nearest = 1e9;
                int side = 0;
                for (int axis = 0; axis < 3; axis++) {
                    way[axis] /= length;
                    double to = axis == 1 ? way[1] > 0 ? high : 0 : Math.copySign(size[axis], way[axis]), distance = (to - at[axis]) / way[axis];
                    if (distance < nearest) { nearest = distance; side = axis; }
                }
                if (side == 1 && way[1] > 0 && !roof || nearest > 64) {
                    around.escape(leg == 0, way[1]);
                    break;
                }
                around.hit(leg == 0, way[1], side != 1, nearest, surface);
                // A little before the wall, so that the next leg starts inside.
                for (int axis = 0; axis < 3; axis++) at[axis] += way[axis] * (nearest - 1e-6);
            }
        }
        return around.echo(rays);
    }

    @Test
    void bigHardRoomsRingLonger() {
        var small = box(5, 3, true, CONCRETE);
        var hall = box(40, 14, true, CONCRETE);
        assertTrue(small.decay() > 0.5 && small.decay() < 2, small.toString());
        assertTrue(hall.decay() > 2 * small.decay() && hall.decay() <= 4.5, hall.toString());
        assertTrue(hall.late() > small.late() && hall.gain() < small.gain(), hall + " " + small);
        assertEquals(0, hall.open());
    }

    @Test
    void softWallsSoakItUp() {
        var bare = box(8, 4, true, CONCRETE);
        var soft = box(8, 4, true, FOAM);
        assertTrue(soft.decay() < bare.decay() / 5 && soft.gain() < bare.gain() / 2, soft + " " + bare);
        assertTrue(box(8, 4, true, CARPET).high() < bare.high() - 0.1);
    }

    @Test
    void smoothWallsFlutter() { assertTrue(box(8, 4, true, STEEL).diffusion() < box(8, 4, true, CONCRETE).diffusion() - 0.2); }

    @Test
    void openPlacesDoNotRing() {
        var field = box(1000, 1, false, CONCRETE);
        var street = box(20, 15, false, CONCRETE);
        assertEquals(1, field.open(), 0.01);
        assertTrue(field.gain() < 0.01 && field.walls() < 0.1, field.toString());
        assertTrue(street.open() > 0.15 && street.open() < 0.8 && street.walls() > 0.8, street.toString());
        assertTrue(street.decay() < box(20, 15, true, CONCRETE).decay() / 2, street.toString());
    }

    @Test
    void nothingAround() { assertEquals(Surroundings.Echo.NONE, new Surroundings().echo(96)); }
}
