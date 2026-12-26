package subvoid.sim.sky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import subvoid.sim.sky.Wind.Rotor;

class WindTest {
    /** A month of wind. */
    private static double[] month(double rain, double thunder) { return IntStream.range(0, 24_000 * 30 / 20).mapToDouble(i -> Wind.strength(i * 20, rain, thunder)).sorted().toArray(); }

    @Test
    void fairWindTurnsRotorsWithoutBreakingThem() {
        double[] wind = month(0, 0);
        assertEquals(7, IntStream.range(0, wind.length).mapToDouble(i -> wind[i]).average().orElseThrow(), 0.3);
        assertTrue(wind[0] > 2 && Rotor.LONG.speed(wind[wind.length - 1]) < Rotor.LONG.limit(), wind[0] + " to " + wind[wind.length - 1]);
    }

    @Test
    void onlyStormsBreakThem() {
        double[] rain = month(1, 0), storm = month(1, 1);
        assertTrue(Rotor.LONG.speed(rain[rain.length / 2]) < Rotor.LONG.limit());
        assertTrue(Rotor.LONG.speed(storm[storm.length / 2]) > Rotor.LONG.limit());
        assertTrue(Rotor.UPRIGHT.speed(storm[storm.length / 2]) < Rotor.UPRIGHT.limit());
        // A storm that pushes a rotor a third too fast takes it down in half a minute
        double wear = 0;
        int seconds = 0;
        for (; wear < 1; seconds++) wear = Rotor.LONG.wear(wear, 160);
        assertTrue(seconds >= 20 && seconds <= 40, "It lasts " + seconds + " s");
        assertEquals(0.98, Rotor.LONG.wear(1, 80), 1e-9);
    }

    /** At a tenth of a watt for a stress unit, as a dynamo has it. */
    @Test
    void powerGrowsWithTheCubeOfTheWind() {
        assertEquals(8, power(10) / power(5), 0.01);
        assertTrue(power(7) > 150 && power(7) < 250, power(7) + " W");
        assertEquals(0, power(2.9));
        assertEquals(Rotor.LONG.torque(16), Rotor.LONG.torque(30));
    }

    private static double power(double wind) { return Rotor.LONG.speed(wind) * Rotor.LONG.torque(wind) * 0.1; }

    @Test
    void speedChangesInSteps() {
        assertEquals(40, Rotor.step(42.9, 40));
        assertEquals(44, Rotor.step(43.1, 40));
        assertEquals(44, Rotor.step(41.5, 44));
        assertEquals(0, Rotor.step(1, 4));
    }

    @Test
    void thereIsMoreOfItHigherUp() { assertTrue(Wind.high(64) < 1 && Wind.high(100) > 1.1 && Wind.high(300) == Wind.high(400)); }
}
