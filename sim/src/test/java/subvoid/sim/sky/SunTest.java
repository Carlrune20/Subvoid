package subvoid.sim.sky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SunTest {
    private static final double MORNING = -Math.PI / 2, HOURS = 100;

    @Test
    void theSunGoesFromEastOverSouthToWest() {
        assertEquals(90, Sun.at(MORNING).bearing(), 1e-6);
        assertEquals(180, Sun.at(0).bearing(), 1e-6);
        assertEquals(270, Sun.at(-MORNING).bearing(), 1e-6);
        assertEquals(52, Math.toDegrees(Math.asin(Sun.at(0).y())), 1e-6);
    }

    @Test
    void aTableIsBrightestWhereItLooks() {
        Sun.Way sun = Sun.at(-0.8);
        double best = Sun.light(sun, sun.bearing(), 1);
        for (double off = -170; off <= 180; off += 10) assertTrue(Sun.light(sun, sun.bearing() + off, 1) <= best);
        assertTrue(Sun.light(sun, sun.bearing(), 0) < 0.2 * best);
        assertEquals(0, Sun.light(Sun.at(Math.PI), 180, 1));
    }

    /** Following the sun has to be worth a script, but a table that stands still must not be useless. */
    @Test
    void followingTheSunGivesAboutAThirdMore() {
        double still = 0, following = 0;
        for (int i = 0; i < HOURS; i++) {
            Sun.Way sun = Sun.at(MORNING + Math.PI * (i + 0.5) / HOURS);
            still += Sun.light(sun, 180, 1) / HOURS;
            following += Sun.light(sun, sun.bearing(), 1) / HOURS;
        }
        assertTrue(following / still > 1.25 && following / still < 1.6, following + " against " + still);
    }

    @Test
    void turnsTheShortWay() {
        assertEquals(20, Sun.turn(350, 10), 1e-9);
        assertEquals(-20, Sun.turn(10, 350), 1e-9);
    }
}
