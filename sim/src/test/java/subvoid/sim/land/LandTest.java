package subvoid.sim.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LandTest {
    private static final int SIDE = 500, STEP = 24;

    private static double[][] heights(long seed) {
        Land land = new Land(seed);
        double[][] heights = new double[SIDE][SIDE];
        for (int x = 0; x < SIDE; x++) for (int z = 0; z < SIDE; z++) heights[x][z] = land.at((x - SIDE / 2) * STEP, (z - SIDE / 2) * STEP).height();
        return heights;
    }

    @Test
    void everyWorldHasMountainsAndWideLowlandsButNoOceans() {
        for (long seed = 1; seed <= 6; seed++) {
            double highest = -100, lowest = 1000;
            int water = 0, low = 0, high = 0;
            for (double[] row : heights(seed)) for (double height : row) {
                highest = Math.max(highest, height);
                lowest = Math.min(lowest, height);
                if (height < Land.WATER) water++;
                else if (height < 50) low++;
                else if (height > 120) high++;
            }
            double all = SIDE * SIDE;
            assertTrue(highest > 220 && highest < 310, "highest " + highest + " in " + seed);
            assertTrue(lowest > -30, "lowest " + lowest + " in " + seed);
            assertTrue(water / all < 0.05, "water " + water / all + " in " + seed);
            assertTrue(low / all > 0.5, "lowlands " + low / all + " in " + seed);
            assertTrue(high / all > 0.03, "mountains " + high / all + " in " + seed);
        }
    }

    /** From nowhere on the water is it far to the shore. */
    @Test
    void lakesStaySmall() {
        for (long seed = 1; seed <= 6; seed++) {
            double[][] heights = heights(seed);
            int far = 300 / STEP;
            for (int x = far; x < SIDE - far; x++) for (int z = far; z < SIDE - far; z++)
                assertTrue(heights[x][z] >= 0 || heights[x - far][z] >= 0 || heights[x + far][z] >= 0 || heights[x][z - far] >= 0 || heights[x][z + far] >= 0, "a wide lake in " + seed);
        }
    }

    @Test
    void theSamePlaceIsAlwaysTheSameAndAnotherSeedIsAnotherWorld() {
        assertEquals(new Land(5).at(1234, -987), new Land(5).at(1234, -987));
        assertNotEquals(new Land(5).at(1234, -987), new Land(6).at(1234, -987));
    }

    /** The slope that the noise reports is the slope it has. Rivers and ranges are found with it. */
    @Test
    void slopesOfTheNoiseAreRight() {
        Noise noise = new Noise(3);
        for (int i = 0; i < 200; i++) {
            double x = i * 7.3 - 700, z = i * 13.1 - 900, little = 0.001;
            Noise.Point p = noise.at(1, 100, x, z);
            assertEquals((noise.value(1, 100, x + little, z) - p.value()) / little, p.x(), 1e-4);
            assertEquals((noise.value(1, 100, x, z + little) - p.value()) / little, p.z(), 1e-4);
            assertTrue(Math.abs(p.value()) <= 1.2);
        }
    }
}
