package subvoid.sim.shell;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Computers with more than one monitor. Screens stand in a row and have numbers. */
class MonitorsTest {
    private final Computer computer = new Computer(0, 200, 65_536, frame -> {}, () -> "");
    private final Disk disk = new Disk(Disk.Kind.HDD, Map.of());
    private final Monitors<Integer> monitors = new Monitors<>(computer);
    private long now;

    MonitorsTest() {
        Lodestar.install(disk, "");
        computer.drives(List.of(Drive.fixed(disk)));
        computer.ttys(4);
        computer.start();
    }

    /** Lets time pass with these monitors, each from its first screen to its last. */
    private void look(int[]... spans) {
        for (int i = 0; i < 4; i++) {
            now += 10;
            for (int[] span : spans) monitors.report(span[0], IntStream.rangeClosed(span[0], span[1]).boxed().toList(), span[1] - span[0] + 1, 1, now);
            monitors.settle(now, place -> true);
        }
    }

    private static int[] span(int first, int last) { return new int[] {first, last}; }

    private String run(Seat seat, String line) {
        seat.type(line);
        for (int i = 0; i < 40; i++) computer.tick();
        return String.join("|", seat.screen());
    }

    @Test
    void eachMonitorHasItsOwnSession() {
        look(span(0, 0), span(10, 12));
        Seat small = monitors.at(0), large = monitors.at(10);
        assertEquals(1, large.tty());
        assertEquals(2, small.tty());
        assertTrue(run(small, "x=5; cd /etc; echo here").contains("here"));
        assertTrue(run(large, "echo x is $x").endsWith("x is"));
        assertEquals("admin@localhost:/etc$ ", small.prompt());
        assertNotEquals(small.prompt(), large.prompt());

        // One that is busy does not keep the other from working.
        large.type("sleep 90");
        assertTrue(run(small, "echo still").endsWith("still"));
        small.interrupt();
        assertEquals(null, large.prompt());
    }

    @Test
    void theCommandShowsTheSameOnBoth() {
        look(span(0, 0), span(10, 10));
        Seat left = monitors.at(0), right = monitors.at(10);
        run(left, "echo from the left");
        long before = right.version();
        run(right, "tty1");
        assertEquals(1, right.tty());
        assertNotEquals(before, right.version());
        assertEquals(left.screen(), right.screen());
        assertEquals(left.version(), right.version());
        run(right, "echo from the right");
        assertTrue(String.join("|", left.screen()).endsWith("from the right"));

        // Only the monitor where someone types changes, and what it showed goes on.
        run(right, "tty 2");
        assertEquals(1, left.tty());
        assertTrue(run(right, "clear; tty").endsWith("tty1  admin|tty2  this one|tty3  not used yet|tty4  not used yet"), right.screen().toString());
        assertTrue(run(right, "tty 5").endsWith("tty: 5: there is only tty1 to tty4"));
    }

    @Test
    void monitorsWithoutAFreeSessionShowTheFirst() {
        computer.ttys(2);
        look(span(0, 0), span(10, 10), span(20, 20));
        assertEquals(Map.of(0, 1, 10, 2, 20, 1), monitors.saved());
        computer.ttys(4);
        look(span(0, 0), span(10, 10), span(20, 20));
        assertEquals(1, monitors.at(20).tty());
        run(monitors.at(20), "tty 4");
        computer.ttys(2);
        assertEquals(Map.of(0, 1, 10, 2, 20, 1), monitors.saved());
    }

    @Test
    void aMonitorKeepsItsSessionWhenItsShapeChanges() {
        look(span(0, 0), span(10, 10));
        run(monitors.at(10), "cd /etc");
        // The first screen changes when one is added in front of it.
        look(span(0, 0), span(9, 10));
        assertEquals(Map.of(0, 1, 9, 2), monitors.saved());
        assertEquals("admin@localhost:/etc$ ", monitors.at(9).prompt());
        look(span(0, 0), span(9, 9));
        assertEquals(2, monitors.at(9).tty());
        // Two that become one show the lower one. Of two that were one, the second gets another.
        look(span(0, 9));
        assertEquals(Map.of(0, 1), monitors.saved());
        look(span(0, 3), span(5, 9));
        assertEquals(Map.of(0, 1, 5, 2), monitors.saved());
        assertEquals("admin@localhost:/etc$ ", monitors.at(5).prompt());
    }

    @Test
    void sessionsHaveTheSizeOfTheirLargestMonitor() {
        look(span(0, 0), span(10, 12), span(20, 21));
        run(monitors.at(0), "tty 2");
        monitors.fit((wide, high) -> new int[] {wide * 40, high * 20});
        assertArrayEquals(new int[] {120, 80, 80}, new int[] {monitors.at(10).columns(), monitors.at(20).columns(), monitors.at(0).columns()});
    }

    @Test
    void savedMonitorsWaitForTheirPlaceToLoad() {
        monitors.load(Map.of(0, 2, 10, 1));
        for (int i = 0; i < 9; i++) {
            now += 10;
            monitors.report(0, List.of(0), 1, 1, now);
            monitors.settle(now, place -> place < 10);
        }
        assertEquals(Map.of(0, 2, 10, 1), monitors.saved());
        look(span(0, 0));
        assertEquals(Map.of(0, 2), monitors.saved());
    }

    @Test
    void aRestartEndsAllSessions() {
        look(span(0, 0), span(10, 10));
        run(monitors.at(10), "cd /etc");
        run(monitors.at(0), "reboot");
        assertEquals("tty2", monitors.at(10).screen().getFirst());
        assertEquals("admin@localhost:~$ ", monitors.at(10).prompt());
        computer.stop();
        assertEquals(null, monitors.at(10).prompt());
        computer.drives(List.of());
        computer.start();
        assertTrue(monitors.at(10).screen().contains("No bootable device"));
        computer.drives(List.of(Drive.fixed(disk)));
        run(monitors.at(10), "");
        assertEquals("admin@localhost:~$ ", monitors.at(10).prompt());
    }

    @Test
    void eachSessionAsksForThePassword() {
        disk.fill(Map.of(Lodestar.PASSWORD, Lodestar.scramble("pass")));
        look(span(0, 0), span(10, 10));
        run(monitors.at(0), "pass");
        assertEquals("admin@localhost:~$ ", monitors.at(0).prompt());
        assertTrue(monitors.at(10).secret());
        run(monitors.at(10), "pass");
        assertEquals("admin@localhost:~$ ", monitors.at(10).prompt());
    }
}
