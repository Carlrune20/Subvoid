package subvoid.sim.shell;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import subvoid.sim.hardware.Chip;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Putting scripts on microcontrollers. */
class FlashTest {
    private static final class Socket implements Programmer {
        Chip chip;
        Firmware firmware = Firmware.BLANK;

        Socket(Chip chip) { this.chip = chip; }

        @Override public Chip chip() { return chip; }
        @Override public Firmware firmware() { return firmware; }
        @Override public void flash(Firmware firmware) { this.firmware = firmware; }
    }

    private final Disk disk = new Disk(Disk.Kind.SSD, Map.of());
    private final Computer computer = new Computer(0, 200, 65_536, frame -> {}, () -> "");
    private final Socket empty = new Socket(null), basic = new Socket(Chip.BASIC), military = new Socket(Chip.MILITARY);

    @BeforeEach
    void start() {
        Lodestar.install(disk, "lab");
        disk.fill(Map.of("home/patrol.sh", "echo 1 > /dev/lamp0\n", "home/long.sh", "#".repeat(3000), "home/bad.sh", "if true; then\n"));
        computer.drives(List.of(Drive.fixed(disk)));
        computer.start();
        computer.programmers(List.of(empty, basic, military));
        tick(2);
    }

    private void tick(int ticks) { for (int i = 0; i < ticks; i++) computer.tick(); }

    private String run(String command) {
        computer.type("clear");
        computer.type(command);
        tick(60);
        List<String> screen = computer.screen();
        return String.join("|", screen.subList(Math.min(1, screen.size()), screen.size()));
    }

    @Test
    void aScriptGoesOnTheFirstChipOrTheOneThatWasNamed() {
        assertEquals("20 letters on the basic chip in prog1", run("flash patrol.sh"));
        assertEquals("echo 1 > /dev/lamp0", basic.firmware.script().strip());
        assertEquals("20 letters on the military chip in prog2", run("flash patrol.sh /dev/prog2"));
        assertEquals("flash: there is no microcontroller in it", run("flash patrol.sh prog0"));
        assertEquals("prog0    empty|prog1    basic chip, 20 of 2048 letters|prog2    military chip, 20 of 8192 letters", run("flash | cat"));
        run("flash -e prog2");
        assertTrue(military.firmware.blank());
    }

    @Test
    void aChipIsAFileToo() {
        run("cat patrol.sh > /dev/prog1");
        assertEquals("echo 1 > /dev/lamp0", run("cat /dev/prog1"));
        assertTrue(run("ls /dev").contains("prog1"));
    }

    @Test
    void onlyAMilitaryChipKeepsItsFirmwareSecret() {
        assertEquals("flash: only a military chip can be locked", run("flash -l patrol.sh prog1"));
        assertEquals("20 letters on the military chip in prog2, locked", run("flash -l patrol.sh prog2"));
        assertEquals("cat: the firmware is locked", run("cat /dev/prog2"));
        run("flash patrol.sh prog2");
        assertFalse(military.firmware.locked());
    }

    @Test
    void whatCannotRunStaysOff() {
        assertEquals("flash: 3000 letters, but the basic chip holds 2048", run("flash long.sh"));
        assertTrue(run("flash bad.sh").startsWith("flash: "));
        assertTrue(basic.firmware.blank());
    }

    @Test
    void theListTakesTheWholeScreen() {
        computer.type("flash");
        tick(3);
        assertTrue(computer.keys());
        assertTrue(computer.screen().get(1).startsWith("prog1  basic chip, blank"), computer.screen()::toString);
        for (String key : List.of("down", "down", "tab", "l")) computer.key(key);
        tick(20);
        assertTrue(military.firmware.locked(), computer.screen()::toString);
        assertTrue(computer.screen().get(1).contains("20 of 8192 letters, locked"), computer.screen()::toString);
        computer.key("c");
        tick(3);
        assertTrue(computer.screen().contains("the firmware is locked"), computer.screen()::toString);
        computer.key("q");
        tick(3);
        assertFalse(computer.keys());
    }

    @Test
    void aChipHoldsAsMuchAsItsFirmwareAndKeepsItsChannel() {
        Computer chip = new Computer(Chip.BASIC.firmware, 20, 8192, frame -> {}, () -> "");
        chip.files(Firmware.of("channel 7\n", false).files());
        chip.start();
        for (int i = 0; i < 5; i++) chip.tick();
        assertEquals(7, chip.channel());
        assertEquals(0, computer.channel());
        run("channel 3");
        assertEquals(3, computer.channel());
    }

    @Test
    void anOlderSystemGetsTheNewPrograms() throws ShellError {
        disk.volume().write(Lodestar.VERSION_FILE, "2\n");
        for (String gone : List.of("bin/flash", "bin/channel", "bin/top")) disk.volume().remove(gone);
        computer.start();
        assertEquals(Volume.Kind.FILE, disk.volume().kind("bin/flash"));
        assertEquals(null, disk.volume().kind("bin/top"));
    }
}
