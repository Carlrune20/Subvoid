package subvoid.sim.arms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import subvoid.sim.arms.Flight.Obstacle;
import subvoid.sim.arms.Flight.Strike;

class FlightTest {
    private static Obstacle<String> wall(double enter, double thickness, int tier) { return new Obstacle<>(enter, enter + thickness, tier, "wall"); }

    private static Obstacle<String> body(double at) { return new Obstacle<>(at, at + 0.4, Flight.BODY, "body"); }

    @Test
    void wallsStopWhatIsTooWeakForThem() {
        List<Strike<String>> strikes = Flight.through(2, List.of(body(5), wall(3, 0.1, 3)));
        assertEquals(1, strikes.size());
        assertFalse(strikes.getFirst().through());
    }

    @Test
    void thinWallsTakeSomeOfTheBullet() {
        List<Strike<String>> strikes = Flight.through(2, List.of(body(5), wall(3, 0.2, 2)));
        assertEquals(2, strikes.size());
        assertEquals(0.75, strikes.get(1).left(), 1e-9);
    }

    @Test
    void wholeBlocksNeedMorePowerThanTheyResist() {
        assertFalse(Flight.through(3, List.of(wall(3, 1, 3))).getFirst().through());
        assertTrue(Flight.through(4, List.of(wall(3, 1, 3))).getFirst().through());
        assertEquals(2, Flight.through(4, List.of(wall(3, 1, 3), wall(4, 1, 3))).size());
        assertFalse(Flight.through(4, List.of(wall(3, 1, 3), wall(4, 1, 3))).get(1).through());
    }

    @Test
    void shapesInTheSamePlaceCountOnce() {
        assertEquals(1, Flight.through(2, List.of(wall(3, 0.5, 2), wall(3.1, 0.3, 2))).size());
    }

    @Test
    void strongBulletsGoThroughPeople() {
        assertEquals(1, Flight.through(1, List.of(body(5), body(6))).size());
        assertEquals(0.55, Flight.through(2, List.of(body(5), body(6))).get(1).left(), 1e-9);
        assertEquals(1, Flight.through(1, List.of(body(5), wall(6, 1, 1))).size());
    }
}
