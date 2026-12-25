package subvoid.sim.light;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FlickerTest {
    private static final int TICKS = 40_000;

    @Test
    void mostlyShines() {
        for (long light : new long[] {0, 1, -7, 123_456_789_012L}) {
            int dark = 0, changes = 0;
            for (int tick = 0; tick < TICKS; tick++) {
                if (Flicker.dark(light, tick)) dark++;
                if (tick > 0 && Flicker.dark(light, tick) != Flicker.dark(light, tick - 1)) {
                    changes++;
                    assertEquals(0, tick % 4, "It changes too fast");
                }
            }
            assertTrue(dark > TICKS / 20 && dark < TICKS / 5, "Light " + light + " is dark for " + dark + " ticks");
            assertTrue(changes > TICKS / 200, "Light " + light + " changes " + changes + " times");
        }
    }

    @Test
    void lightsFlickerApart() {
        int apart = 0;
        for (int tick = 0; tick < TICKS; tick++) if (Flicker.dark(1, tick) != Flicker.dark(2, tick)) apart++;
        assertTrue(apart > TICKS / 20);
    }
}
