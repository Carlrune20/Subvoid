package subvoid.sim.steam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import subvoid.sim.steam.Core.Part;

class SteamTest {
    /** F is fuel, W a water channel, S a spreader, R a reflector. */
    private static Part[] grid(String... rows) {
        String all = String.join("", rows).replace(" ", "");
        Part[] grid = new Part[all.length()];
        for (int i = 0; i < grid.length; i++) grid[i] = switch (all.charAt(i)) {
            case 'F' -> Part.FUEL;
            case 'W' -> Part.CHANNEL;
            case 'S' -> Part.SPREADER;
            case 'R' -> Part.REFLECTOR;
            default -> null;
        };
        return grid;
    }

    private static final Part[] SAFE = grid("WFW", "WFW", "WWW", "WFW", "WFW", "WWW"), DENSE = grid("FWF", "FWF", "FWF", "FWF", "FWF", "FWF");

    @Test
    void rodsNextToEachOtherGiveMore() {
        assertEquals(80, Core.heat(grid("F", ".", ".", ".", ".", ".")));
        assertEquals(480, Core.heat(grid("F", "F", ".", ".", ".", ".")));
        assertEquals(240, Core.heat(grid("F", "R", ".", ".", ".", ".")));
    }

    @Test
    void theSafeLayoutStaysCoolAtFullPower() {
        Core core = new Core();
        Core.Result result = null;
        for (int i = 0; i < 20 * 600; i++) result = core.tick(SAFE, 1, 1);
        assertTrue(core.temperature() < Core.HOT, "It is at " + core.temperature());
        assertEquals(result.heat(), result.boiling(), result.heat() * 0.02);
    }

    @Test
    void theDenseOneRunsAwayButGivesPlentyOfWarning() {
        Core core = new Core();
        int alarm = 0, melted = 0;
        for (int i = 0; i < 20 * 1200 && melted == 0; i++) {
            core.tick(DENSE, 1, 1);
            if (alarm == 0 && core.temperature() > Core.ALARM) alarm = i;
            if (core.temperature() > Core.MELTS) melted = i;
        }
        assertTrue(melted > 0, "It stayed at " + core.temperature());
        assertTrue(melted - alarm > 20 * 10 && melted > 20 * 60, "Alarm after " + alarm / 20 + " s and melted after " + melted / 20 + " s");
    }

    @Test
    void aSimpleControllerHoldsTheDenseOne() {
        Core core = new Core();
        double out = 0, boiled = 0;
        for (int i = 0; i < 20 * 1200; i++) {
            double wanted = core.temperature() < 450 ? 1 : 0;
            if (i % 20 == 0) out += Math.clamp(wanted - out, -0.2, 0.05);
            double got = core.tick(DENSE, out, 1).boiling();
            assertTrue(core.temperature() < Core.ALARM, "It got to " + core.temperature());
            if (i > 20 * 600) boiled += got / (20 * 600);
        }
        assertTrue(boiled > 900, "It only boils " + boiled + " W");
    }

    /** The same controller as the script in docs/power-plants.md. */
    private static double boils(int most) {
        Core core = new Core();
        double boiled = 0, out = 0;
        for (int i = 0; i < 20 * 1200; i++) {
            if (i % 20 == 0) out = Math.clamp((most - core.temperature()) / 300, 0, 1);
            double got = core.tick(DENSE, out, 1).boiling();
            assertTrue(core.temperature() < most, "It got to " + core.temperature());
            if (i >= 20 * 600) boiled += got / (20 * 600);
        }
        return boiled;
    }

    @Test
    void aHotCoreBoilsMore() {
        double cool = boils(400), hot = boils(790);
        assertTrue(hot > 1.15 * cool, "From " + cool + " to " + hot + " W");
    }

    @Test
    void withoutWaterEvenTheSafeOneMelts() {
        Core core = new Core();
        for (int i = 0; i < 20 * 300; i++) core.tick(SAFE, 1, 1);
        int left = 0;
        while (core.temperature() < Core.MELTS && left < 20 * 600) {
            core.tick(SAFE, 1, 0);
            left++;
        }
        assertTrue(left > 20 * 60 && left < 20 * 600, "It melts after " + left / 20 + " s");
    }

    @Test
    void whatIsLeftAfterAShutdownFades() {
        Core core = new Core();
        for (int i = 0; i < 20 * 600; i++) core.tick(SAFE, 1, 1);
        double before = core.tick(SAFE, 0, 1).heat();
        for (int i = 0; i < 20 * 120; i++) core.tick(SAFE, 0, 1);
        assertTrue(before > 50 && core.decay() < before / 3, "From " + before + " to " + core.decay());
    }

    @Test
    void spreadersReachChannelsThatRodsDoNotTouch() {
        Core with = new Core(), without = new Core();
        assertTrue(with.tick(grid("FSW", ".W.", "...", "...", "...", "..."), 1, 1).boiling() > 79);
        assertEquals(0, without.tick(grid("F.W", ".W.", "...", "...", "...", "..."), 1, 1).boiling());
    }

    @Test
    void aTurbineSettlesNearItsBestSpeed() {
        Rotor rotor = new Rotor();
        double work = 0, taken = 0;
        for (int i = 0; i < 20 * 120; i++) {
            double load = rotor.speed() > 0 ? 81 : 0;
            work = rotor.tick(taken = rotor.wants(1), 4, 1, load);
        }
        assertTrue(rotor.speed() > 220 && rotor.speed() < 290, "It turns at " + rotor.speed());
        assertTrue(work > 1900, "It does " + work + " W, from " + taken);
        // Nothing holds it any more
        for (int i = 0; i < 20 * 120; i++) rotor.tick(rotor.wants(1), 4, 1, 0);
        assertTrue(rotor.speed() < 1.5 * Rotor.BEST && rotor.wants(1) < 200, "It turns at " + rotor.speed() + " and takes " + rotor.wants(1));
    }

    @Test
    void aWeakTurbineSlowsDownInsteadOfStopping() {
        Rotor rotor = new Rotor();
        double work = 0;
        // A dynamo takes less while it is slow
        for (int i = 0; i < 20 * 300; i++) work = rotor.tick(400, 2, 1, 80 * Math.min(1, rotor.speed() / Rotor.BEST));
        assertTrue(rotor.speed() > 90 && work > 300, "It turns at " + rotor.speed() + " and does " + work + " W");
    }
}
