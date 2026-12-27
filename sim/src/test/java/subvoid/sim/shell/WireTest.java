package subvoid.sim.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import subvoid.api.Frame;

/** Computers that talk to each other. */
class WireTest {
    /** Most bytes a data cable carries in a tick. */
    private static final int CABLE = 256;

    private final List<Frame> air = new ArrayList<>();
    private final Random random = new Random(5);
    private int lost, largest;
    private boolean cut;
    private final Disk near = disk("near"), far = disk("far-away-laboratory-0007");
    private final Computer here = computer("near", near), there = computer("far-away-laboratory-0007", far);

    private static Disk disk(String name) {
        Disk disk = new Disk(Disk.Kind.NVME, Map.of());
        Lodestar.install(disk, name);
        return disk;
    }

    private Computer computer(String name, Disk disk) {
        Computer computer = new Computer(0, 200, 65_536, air::add, () -> "");
        computer.address(name);
        computer.drives(List.of(Drive.fixed(disk)));
        return computer;
    }

    @BeforeEach
    void start() {
        here.start();
        there.start();
    }

    private void tick(int ticks) {
        for (int i = 0; i < ticks; i++) {
            here.tick();
            there.tick();
            List<Frame> now = List.copyOf(air);
            air.clear();
            for (Frame frame : now) {
                largest = Math.max(largest, frame.size());
                if (cut || random.nextInt(100) < lost) continue;
                here.heard(frame);
                there.heard(frame);
            }
        }
    }

    private String run(String line, int ticks) {
        here.type(line);
        tick(ticks);
        return String.join("|", here.screen());
    }

    @Test
    void tapShowsOrdersThatPassBy() {
        here.type("tap 2");
        tick(5);
        here.overheard(new Frame("guard", "safe", Frame.SET, "4821"));
        here.overheard(new Frame("guard", "lab", "ssh", "secret"));
        tick(5);
        assertTrue(String.join("|", here.screen()).contains("guard to safe: 4821"));
        here.overheard(new Frame("guard", "door", Frame.SET, "1"));
        here.overheard(new Frame("guard", "door", Frame.SET, "0"));
        tick(5);
        String screen = String.join("|", here.screen());
        assertTrue(screen.contains("guard to door: 1") && !screen.contains("secret") && !screen.contains("door: 0"), screen);
        assertTrue(here.taps.isEmpty());
        run("tap", 5);
        here.interrupt();
        tick(3);
        assertTrue(here.taps.isEmpty());
    }

    @Test
    void pingFindsComputers() {
        assertTrue(run("ping", 50).contains("far-away-laboratory-0007 Lodestar " + Lodestar.VERSION));
        cut = true;
        assertTrue(run("ping far-away-laboratory-0007", 50).endsWith("far-away-laboratory-0007 does not answer"));
        assertTrue(run("ping near", 5).endsWith("that is this computer"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 30})
    void sshShowsTheOtherScreen(int lost) {
        this.lost = lost;
        int slow = lost > 0 ? 8 : 1;
        far.fill(Map.of("home/long", "\u2592 over there\n".repeat(400)));
        run("ssh far-away-laboratory-0007", 60 * slow);
        assertEquals("admin@far-away-laboratory-0007:~$ ", here.prompt(), String.join("|", here.screen()));
        assertTrue(run("name; ls", 40 * slow).contains("|far-away-laboratory-0007|long"), String.join("|", here.screen()));
        here.recall(1);
        tick(20 * slow);
        assertEquals("name; ls", here.fill());
        run("top", 60 * slow);
        assertTrue(here.keys() && here.screen().getFirst().startsWith("processor"));
        here.key("q");
        tick(30 * slow);
        assertFalse(here.keys());
        run("nano long", 150 * slow);
        assertEquals(far.contents().get("home/long"), here.edit().text());
        here.save("short");
        here.closeEditor();
        tick(40 * slow);
        assertNull(here.edit());
        assertEquals("short", far.contents().get("home/long"));
        run("sleep 100", 20 * slow);
        here.interrupt();
        tick(30 * slow);
        assertEquals("admin@far-away-laboratory-0007:~$ ", here.prompt());
        run("exit", 40 * slow);
        assertEquals("admin@near:~$ ", here.prompt());
        assertEquals("admin@far-away-laboratory-0007:~$ ", there.prompt());
        assertTrue(largest <= CABLE, largest + " bytes in a frame");
    }

    @Test
    void passwordsKeepPeopleOut() {
        there.type("passwd");
        tick(3);
        there.type("rose");
        tick(3);
        run("ssh far-away-laboratory-0007", 60);
        assertEquals("Password: ", here.prompt());
        assertTrue(here.secret());
        assertTrue(run("nope", 60).contains("Wrong password"));
        run("rose", 60);
        assertEquals("admin@far-away-laboratory-0007:~$ ", here.prompt());
        run("logout", 40);

        assertTrue(run("ssh far-away-laboratory-0007 name", 60).endsWith("ssh far-away-laboratory-0007 name|Password: ") || here.secret());
        assertTrue(run("nope", 90).endsWith("wrong password"), String.join("|", here.screen()));
        run("ssh far-away-laboratory-0007 'name; echo x > y; false'; echo code $?", 60);
        assertTrue(run("rose", 60).endsWith("far-away-laboratory-0007|code 1"), String.join("|", here.screen()));
        assertEquals("x\n", far.contents().get("home/y"));
        far.fill(Map.of("etc/trusted", "near\n"));
        assertTrue(run("clear; ssh far-away-laboratory-0007 cat y", 60).endsWith("x"));
        assertTrue(far.contents().get("var/log/system").contains("wrong password for admin from near"));
    }

    @Test
    void filesTravel() {
        lost = 20;
        String text = "0123456789 \u2592\n".repeat(600);
        near.fill(Map.of("home/a", text));
        run("scp a far-away-laboratory-0007:/tmp", 800);
        assertEquals(text, far.contents().get("tmp/a"));
        run("scp far-away-laboratory-0007:/tmp/a b", 800);
        assertEquals(text, near.contents().get("home/b"));
        assertTrue(run("scp far-away-laboratory-0007:/nope b", 200).endsWith("nope: no such file"), String.join("|", here.screen()));
    }

    @Test
    void lostConnectionsEnd() {
        run("ssh far-away-laboratory-0007", 60);
        cut = true;
        assertTrue(run("name", 200).contains("lost the connection"), String.join("|", here.screen()));
        assertEquals("admin@near:~$ ", here.prompt());
        assertEquals(1, there.shells().size());
        assertTrue(run("ssh far-away-laboratory-0007", 200).endsWith("does not answer"));
        cut = false;
        far.fill(Map.of("boot/settings", "remote=off\n"));
        assertTrue(run("ssh far-away-laboratory-0007", 200).endsWith("does not answer"));
    }
}
