package subvoid.sim.sky;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import subvoid.sim.sky.SkySchedule.Pick;
import subvoid.sim.sky.SkySchedule.When;

class SkyWeatherTest {
    private static final int CLOUDS = SkyPart.CLOUD_LIGHT.firstNumber(), SUN = SkyPart.SUN_FORM.firstNumber(), BREAKS = SUN + 1, LIGHT = SkyPart.SUNLIGHT.firstNumber();

    private static float[] turn(int turn) {
        float[] sky = new float[SkyPart.VALUES];
        Arrays.fill(sky, 0.5f);
        SkyWeather.vary(sky, new Pick(When.DAY, 0, turn));
        return sky;
    }

    @Test
    void turnsDifferButOneTurnIsAlwaysTheSame() {
        assertArrayEquals(turn(3), turn(3));
        float fewest = 1, most = 0;
        for (int i = 0; i < 40; i++) {
            float[] sky = turn(i);
            fewest = Math.min(fewest, sky[CLOUDS]);
            most = Math.max(most, sky[CLOUDS]);
            assertTrue(sky[CLOUDS] >= 0 && sky[CLOUDS] <= 1 && sky[SUN] > 0);
            // A cloudy turn has the weaker light
            assertEquals(sky[CLOUDS] > 0.5f, sky[LIGHT] < 0.5f);
        }
        assertTrue(fewest < 0.4f && most > 0.6f, fewest + " to " + most);
    }

    @Test
    void theSunComesAndGoesWithoutAJump() {
        float last = SkyWeather.sunOut(0), out = 0;
        int ticks = 100_000;
        for (int time = 1; time < ticks; time++) {
            float now = SkyWeather.sunOut(time);
            assertTrue(now >= 0 && now <= 1 && Math.abs(now - last) < 0.01, "at " + time);
            out += now;
            last = now;
        }
        assertTrue(out / ticks > 0.25 && out / ticks < 0.75, "out for " + out / ticks);
    }

    @Test
    void onlySkiesWithBreaksChangeTheLight() {
        float[] sky = new float[SkyPart.VALUES];
        sky[LIGHT] = 1;
        SkyWeather.breakThrough(sky, 1);
        assertEquals(1, sky[LIGHT]);
        sky[BREAKS] = 1;
        SkyWeather.breakThrough(sky, 1);
        assertTrue(sky[LIGHT] > 1);
    }
}
