package subvoid.sim;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.sim.PowerSolver.Link;

class PowerSolverTest {
    private static final long BIG = 1_000_000;

    @Test
    void generatorCoversLoadAndChargesBatteryWithTheRest() {
        var r = solve(List.of(new Link(0, 1, BIG), new Link(1, 2, BIG)), PowerSpec.source(500), PowerSpec.load(100, 0), PowerSpec.battery(300, 300));
        assertEquals(new PowerResult(400, 0, 0), r[0]);
        assertEquals(100, r[1].received());
        assertEquals(300, r[2].charged());
    }

    @Test
    void batteryCoversOnlyTheShortfall() {
        var r = solve(List.of(new Link(0, 1, BIG), new Link(1, 2, BIG)), PowerSpec.source(60), PowerSpec.load(100, 0), PowerSpec.battery(300, 300));
        assertEquals(60, r[0].supplied());
        assertEquals(100, r[1].received());
        assertEquals(-40, r[2].charged());
    }

    @Test
    void equalLoadsDimTogether() {
        var r = solve(List.of(new Link(0, 1, BIG), new Link(0, 2, BIG)), PowerSpec.source(100), PowerSpec.load(100, 0), PowerSpec.load(300, 0));
        assertEquals(25, r[1].received(), 1);
        assertEquals(75, r[2].received(), 1);
        assertEquals(100, r[0].supplied());
    }

    @Test
    void importantLoadsComeFirst() {
        var r = solve(List.of(new Link(0, 1, BIG), new Link(0, 2, BIG)), PowerSpec.source(100), PowerSpec.load(100, 0), PowerSpec.load(80, 5));
        assertEquals(20, r[1].received());
        assertEquals(80, r[2].received());
    }

    @Test
    void thinWireLimitsOneLoadButNotTheOther() {
        var r = solve(List.of(new Link(0, 1, 30), new Link(0, 2, BIG)), PowerSpec.source(500), PowerSpec.load(100, 0), PowerSpec.load(100, 0));
        assertEquals(30, r[1].received());
        assertEquals(100, r[2].received());
    }

    @Test
    void parallelWiresAddUp() {
        var r = solve(List.of(new Link(0, 1, 30), new Link(0, 1, 30)), PowerSpec.source(500), PowerSpec.load(100, 0));
        assertEquals(60, r[1].received());
    }

    @Test
    void randomNetworksNeverCreateOrLosePower() {
        Random random = new Random(1);
        for (int round = 0; round < 500; round++) {
            int n = 2 + random.nextInt(12);
            PowerSpec[] specs = new PowerSpec[n];
            for (int i = 0; i < n; i++) specs[i] = switch (random.nextInt(4)) {
                case 0 -> PowerSpec.source(random.nextInt(1000));
                case 1 -> PowerSpec.load(random.nextInt(1000), random.nextInt(3));
                case 2 -> PowerSpec.battery(random.nextInt(500), random.nextInt(500));
                default -> PowerSpec.NONE;
            };
            List<Link> links = new ArrayList<>();
            for (int i = 1; i < n; i++) links.add(new Link(random.nextInt(i), i, random.nextInt(800)));
            long in = 0, out = 0;
            PowerResult[] results = PowerSolver.solve(specs, links).results();
            for (int i = 0; i < n; i++) {
                PowerResult r = results[i];
                in += r.supplied();
                out += r.received() + r.charged();
                assertTrue(r.supplied() >= 0 && r.supplied() <= specs[i].supply());
                assertTrue(r.received() >= 0 && r.received() <= specs[i].demand());
                assertTrue(r.charged() >= -specs[i].discharge() && r.charged() <= specs[i].charge());
            }
            assertEquals(in, out, "round " + round);
        }
    }

    @Test
    void onlyTheLinkInTheWayIsOverloaded() {
        PowerSpec[] specs = {PowerSpec.source(1000), PowerSpec.NONE, PowerSpec.load(800, 0), PowerSpec.load(100, 0)};
        List<Link> links = List.of(new Link(0, 1, 5000), new Link(1, 2, 300), new Link(1, 3, 100));
        // The last link is full too, but its load has all it wants.
        assertArrayEquals(new boolean[] {false, true, false}, PowerSolver.solve(specs, links).overloaded());
        // Two equal links in a row are both to blame.
        PowerSpec[] row = {specs[0], PowerSpec.NONE, specs[2]};
        assertArrayEquals(new boolean[] {true, true}, PowerSolver.solve(row, List.of(new Link(1, 0, 300), new Link(1, 2, 300))).overloaded());
        // With too little power to go round, the wires are not the problem.
        specs[0] = PowerSpec.source(400);
        assertArrayEquals(new boolean[3], PowerSolver.solve(specs, links).overloaded());
    }

    private static PowerResult[] solve(List<Link> links, PowerSpec... specs) { return PowerSolver.solve(specs, links).results(); }
}
