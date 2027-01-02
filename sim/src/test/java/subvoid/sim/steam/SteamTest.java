package subvoid.sim.steam;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SteamTest {
    @Test
    void aTurbineSettlesNearItsBestSpeed() {
        Rotor rotor = new Rotor();
        double work = 0, taken = 0;
        for (int i = 0; i < 20 * 120; i++) {
            double load = rotor.speed() > 0 ? 810 : 0;
            work = rotor.tick(taken = rotor.wants(1), 4, 1, load);
        }
        assertTrue(rotor.speed() > 220 && rotor.speed() < 290, "It turns at " + rotor.speed());
        assertTrue(work > 19_000, "It does " + work + " W, from " + taken);
        // Nothing holds it any more
        for (int i = 0; i < 20 * 120; i++) rotor.tick(rotor.wants(1), 4, 1, 0);
        assertTrue(rotor.speed() < 1.5 * Rotor.BEST && rotor.wants(1) < 200, "It turns at " + rotor.speed() + " and takes " + rotor.wants(1));
    }

    @Test
    void aWeakTurbineSlowsDownInsteadOfStopping() {
        Rotor rotor = new Rotor();
        double work = 0;
        // A dynamo takes less while it is slow
        for (int i = 0; i < 20 * 300; i++) work = rotor.tick(400, 2, 1, 800 * Math.min(1, rotor.speed() / Rotor.BEST));
        assertTrue(rotor.speed() > 90 && work > 3000, "It turns at " + rotor.speed() + " and does " + work + " W");
    }
}
