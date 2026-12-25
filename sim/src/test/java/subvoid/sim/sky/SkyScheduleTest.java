package subvoid.sim.sky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import subvoid.sim.sky.SkySchedule.Moment;
import subvoid.sim.sky.SkySchedule.When;

class SkyScheduleTest {
    private static Moment at(double time) { return SkySchedule.at(time, when -> 5); }

    @Test
    void everyPartOfTheDayHasItsSkies() {
        assertEquals(When.DAWN, at(0).now().when());
        assertEquals(When.DAY, at(6000).now().when());
        assertEquals(When.DUSK, at(12500).now().when());
        assertEquals(When.NIGHT, at(18000).now().when());
        assertEquals(When.DAWN, at(23500).now().when());
    }

    @Test
    void skiesFadeWithoutAJump() {
        Moment last = at(0);
        for (int time = 1; time < 5 * SkySchedule.DAY; time++) {
            Moment now = at(time);
            if (now.now().equals(last.now())) assertTrue(Math.abs(now.faded() - last.faded()) < 0.01, "jump at " + time);
            else {
                assertEquals(1, last.faded(), "cut off at " + time);
                assertEquals(last.now(), now.before(), "another sky before " + time);
                assertTrue(now.faded() < 0.01);
            }
            last = now;
        }
    }

    @Test
    void everySkyHasItsTurnAndNoneComesTwiceInARow() {
        for (int skies = 2; skies < 7; skies++) {
            int count = skies;
            Set<Integer> seen = new HashSet<>();
            int last = -1;
            for (int day = 0; day < 60; day++) {
                int now = SkySchedule.at(day * SkySchedule.DAY + 12500, when -> count).now().index();
                assertNotEquals(last, now, "day " + day + " of " + count + " skies");
                last = now;
                if (day < 2 * count) seen.add(now);
            }
            assertEquals(count, seen.size());
        }
    }

    @Test
    void aSingleSkyIsEnough() { assertEquals(0, SkySchedule.at(12500, when -> 1).now().index()); }
}
