package subvoid.sim.arms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import subvoid.sim.arms.Figure.Zone;

class FigureTest {
    /** Shoots along z at someone, from five blocks in front. */
    private static Zone front(double x, double y, double yaw, double height, boolean lying) {
        Figure.Hit hit = Figure.strike(x, y, 5, 0, 0, -10, yaw, height, lying);
        return hit == null ? null : hit.zone();
    }

    @Test
    void everyPartIsWhereItLooks() {
        assertEquals(Zone.HEAD, front(0, 1.6, 0, 1.8, false));
        assertEquals(Zone.BODY, front(0, 1.1, 0, 1.8, false));
        assertEquals(Zone.ARM, front(0.35, 1.1, 0, 1.8, false));
        assertEquals(Zone.LEG, front(0.1, 0.3, 0, 1.8, false));
        assertEquals(Zone.FOOT, front(0.1, 0.1, 0, 1.8, false));
        assertNull(front(0.35, 1.6, 0, 1.8, false), "Past the head");
        assertNull(front(0, 1.95, 0, 1.8, false), "Over it");
    }

    @Test
    void sidesAreNarrow() {
        assertEquals(Zone.ARM, front(0, 1.1, 90, 1.8, false));
        assertNull(front(0.35, 1.1, 90, 1.8, false));
    }

    @Test
    void crouchingLowersTheHead() {
        assertEquals(Zone.HEAD, front(0, 1.3, 0, 1.5, false));
        assertNull(front(0, 1.6, 0, 1.5, false));
    }

    @Test
    void lyingPeopleAreLongAndLow() {
        assertEquals(Zone.HEAD, front(0, 0.3, 0, 0.6, true));
        assertNull(front(0, 0.9, 0, 0.6, true));
        // From above, the legs are behind the middle.
        assertEquals(Zone.LEG, Figure.strike(0, 5, -0.7, 0, -10, 0, 0, 0.6, true).zone());
        assertEquals(Zone.HEAD, Figure.strike(0, 5, 0.6, 0, -10, 0, 0, 0.6, true).zone());
    }

    @Test
    void theLineHasToReach() { assertNull(Figure.strike(0, 1, 5, 0, 0, -4, 0, 1.8, false)); }
}
