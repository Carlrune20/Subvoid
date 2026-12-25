package subvoid.sim.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import subvoid.api.Frame;

class ComputerTest {
    private final List<Frame> sent = new ArrayList<>();
    private final Computer computer = new Computer(32_768, 200, 65_536, sent::add, () -> "a processor\n");

    ComputerTest() {
        computer.address("me");
        computer.start();
    }

    private String run(String command) {
        computer.clear();
        computer.type(command);
        for (int i = 0; i < 400 && (i < 2 || computer.busy()); i++) computer.tick();
        List<String> screen = computer.screen();
        return screen.isEmpty() ? "" : String.join("|", screen.subList(("admin@me:/$ ".length() + command.length() - 1) / Computer.COLUMNS + 1, screen.size()));
    }

    /** Pins of a data switch are files too, which lead to whatever is plugged in. */
    @Test
    void pinsOfADataSwitchAreFiles() {
        computer.heard(new Frame("box", Frame.EVERYONE, Frame.STATE, "data_switch 2"));
        computer.heard(new Frame("4,5,6", Frame.EVERYONE, Frame.STATE, "fan 1"));
        computer.heard(new Frame("box", Frame.EVERYONE, Frame.PIN, "1.9 4,5,6"));
        assertEquals("1", run("cat /dev/box.1.9"));
        assertTrue(run("ls /dev").contains("box.1.9"));
        assertEquals("/dev/box.1.9 1", run("for p in /dev/box.1.*; do echo $p $(cat $p); done"));
        assertTrue(run("devices").matches(".*box\\.1\\.9 +fan0 +1.*"));
        sent.clear();
        run("echo 0 > /dev/box.1.9");
        assertEquals(List.of(new Frame("me", "box", Frame.SET, "1.9 0")), sent);
        assertEquals("cat: /dev/box.1.8: nothing is plugged into that pin", run("cat /dev/box.1.8"));
    }

    private String script(String text) {
        computer.files(Map.of("s", text));
        return run("sh s a 'b c'");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
        "echo hi   there ~ hi there",
        "echo 'a  b' \"c $((2 * (3 + 4) % 5))\" ~ a  b c 4",
        "echo one > f; echo two >> f; cat f | grep -v one ~ two",
        "seq 5 | tail -n 2 | sort -r ~ 5|4",
        "for i in 1 2 3; do echo -n $i; done ~ 123",
        "false || echo a && echo b ~ a|b",
        "if [ 3 -gt 2 ]; then echo yes; else echo no; fi ~ yes",
        "if test -f nope; then echo a; elif ! false; then echo b; fi ~ b",
        "mkdir d; echo x > d/a1; echo y > d/a2; echo d/a? \"d/*\" ~ d/a1 d/a2 d/*",
        "echo $(echo $(echo deep)) ~ deep",
        "echo 'printf-like $HOME' ~ printf-like $HOME",
        "nonsense ~ nonsense: not found. Type help for a list",
        "cat nope ~ cat: nope: no such file",
        "echo a | ~ syntax error near the end",
        "echo $((1 / 0)) ~ division by zero",
        "if true; then echo ~ syntax error: expected fi after then, not the end",
        "echo # not shown ~ ``",
        "echo 1 2 3 | { ~ syntax error: expected } after {, not the end"})
    void commands(String command, String expected) { assertEquals(expected, run(command)); }

    @Test
    void scriptsLoopReadAndExit() {
        assertEquals("a-b c-2|3|done 0", script("""
                echo $1-$2-$#   # arguments
                n=0
                while true; do
                  n=$((n + 1))
                  if [ $n -lt 3 ]; then continue; fi
                  echo $n
                  break
                done
                echo done $?
                exit 4
                echo never
                """));
        assertEquals("4", run("echo $?"));
        assertEquals("x: 1 2|y: 3", script("echo 'x 1 2\ny 3' | while read name rest; do echo $name: $rest; done"));
        assertEquals("1|2|3", script("for i in 1 2 3; do echo $i; done > out\ncat < out"));
    }

    @Test
    void devicesAreFiles() {
        computer.heard(new Frame("1,2,3", Frame.EVERYONE, Frame.STATE, "door 0"));
        computer.heard(new Frame("9,2,3", Frame.EVERYONE, Frame.STATE, "door 1"));
        computer.heard(new Frame("gate", Frame.EVERYONE, Frame.STATE, "door 1"));
        assertEquals("dev/door0 dev/door1 dev/gate dev/null", run("echo dev/*"));
        assertEquals("1", run("cat /dev/door1"));
        run("echo 1 > /dev/door0");
        assertEquals(List.of(new Frame("me", "1,2,3", Frame.SET, "1")), sent);
        for (int i = 0; i < 80; i++) computer.tick();
        assertEquals("cat: /dev/door0: no such device", run("cat /dev/door0"));
    }

    @Test
    void readWaitsForTheKeyboard() {
        computer.type("read x; echo got $x");
        computer.tick();
        assertTrue(computer.busy());
        assertEquals("", computer.prompt());
        computer.type("it");
        computer.tick();
        assertEquals("got it", computer.screen().getLast());
        assertEquals("admin@me:/$ ", computer.prompt());
    }

    @Test
    void theEditorSavesAndCloses() {
        computer.type("nano note");
        computer.tick();
        assertEquals(new Computer.Edit("note", ""), computer.edit());
        computer.save("line");
        assertTrue(computer.busy());
        computer.closeEditor();
        computer.tick();
        assertFalse(computer.busy());
        assertEquals("line", run("cat note"));
    }

    @Test
    void runawayScriptsCannotHoldUpATick() {
        String[] bombs = {"while true; do echo x; done", "while true; do x=$x$x-; done", "while true; do seq 9999 | sort -r > f; done",
            "while true; do echo $(cat f f f f) | grep -c a; done"};
        for (String bomb : bombs) {
            computer.files(Map.of("f", "a b c ".repeat(5000)));
            computer.type(bomb);
            Assertions.assertTimeout(Duration.ofSeconds(4), () -> {
                for (int i = 0; i < 400; i++) computer.tick();
            }, bomb);
            assertTrue(computer.busy());
            computer.interrupt();
            assertFalse(computer.busy());
        }
        // A script that starts itself runs out of depth, not memory.
        assertTrue(script("sh s").contains("too deeply nested"));
        String deep = "$(echo ".repeat(100);
        assertTrue(run("echo " + deep + ")".repeat(100)).contains("too deeply nested"));
    }

    @Test
    void storageFillsUp() { assertTrue(script("while seq 2000 >> big; do true; done").contains("no space left")); }

    @Test
    void slowDisksTakeTime() {
        computer.files(Map.of("f", "x".repeat(3200)));
        computer.drives(List.of(Drive.fixed(new Disk(Disk.Kind.TAPE, Map.of()))));
        computer.type("cp f /media/tape/f; echo done");
        for (int i = 0; i < 90; i++) computer.tick();
        assertTrue(computer.busy());
        for (int i = 0; i < 20; i++) computer.tick();
        assertEquals("done", computer.screen().getLast());
        computer.drives(List.of());
        assertEquals("cat: /media/tape/f: no such file", run("cat /media/tape/f"));
    }

    @Test
    void eachDiskFailsInItsOwnWay() {
        for (Disk.Kind kind : Disk.Kind.values()) {
            String text = "0123456789\n".repeat(100);
            Disk shocked = new Disk(kind, Map.of("f", text)), pulsed = new Disk(kind, Map.of("f", text)), cut = new Disk(kind, Map.of("old", text));
            shocked.shock(1, new Random(1));
            pulsed.pulse(1, new Random(1));
            computer.drives(List.of(Drive.fixed(cut)));
            String folder = "/media/" + computer.list("media").getFirst();
            run("cp " + folder + "/old " + folder + "/f");
            cut.powerLost(new Random(1));
            assertEquals(kind == Disk.Kind.HDD, damaged(shocked, "f"), kind + " shock");
            assertEquals(kind == Disk.Kind.HDD || kind == Disk.Kind.SSD || kind == Disk.Kind.FLOPPY, damaged(pulsed, "f"), kind + " pulse");
            assertEquals(kind == Disk.Kind.SSD, damaged(cut, "f"), kind + " power cut");
            assertFalse(damaged(cut, "old"), kind + " old file");
            run("cp " + folder + "/old " + folder + "/g; sync");
            cut.powerLost(new Random(1));
            assertFalse(damaged(cut, "g"), kind + " after sync");
        }
    }

    private static boolean damaged(Disk disk, String file) { return disk.contents().get(file).indexOf(Disk.LOST) >= 0; }

    @Test
    void bootScriptsRunAtStart() {
        computer.files(Map.of("motd", "hello\n", "boot", "echo booted $0"));
        computer.start();
        computer.tick();
        assertEquals(List.of("hello", "booted /boot"), computer.screen());
        computer.stop();
        assertNull(computer.prompt());
    }

    @Test
    void hardwareSetsTheLimits() {
        computer.limits(200, 1000);
        assertTrue(run("x=$(seq 400)").contains("too much output"));
        assertTrue(script("x=$(seq 200)\ny=$(seq 200)\necho no $#").contains("out of memory"));
        assertEquals("a processor", run("parts"));

        computer.resize(20, 4);
        assertEquals("7|8|9", run("clear; seq 9").replaceAll(".*?(7\\|8\\|9)", "$1"));
        run("echo " + "x".repeat(30));
        assertTrue(computer.screen().contains("x".repeat(20)));
    }

    @Test
    void onlyWorkCountsAsUse() {
        computer.tick();
        assertEquals(0, computer.used());
        computer.type("read x");
        for (int i = 0; i < 5; i++) computer.tick();
        assertTrue(computer.used() < 0.05, "Waiting uses " + computer.used());
        computer.interrupt();
        computer.type("while true; do x=1; done");
        for (int i = 0; i < 5; i++) computer.tick();
        assertEquals(1, computer.used(), 0.01);
    }
}
