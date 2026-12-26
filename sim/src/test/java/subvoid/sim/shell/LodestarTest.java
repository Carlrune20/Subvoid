package subvoid.sim.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import subvoid.sim.hardware.Part;

/** Computers that start from a disk. */
class LodestarTest {
    private final Computer computer = new Computer(0, 200, 65_536, frame -> {}, () -> "");
    private final List<Drive> drives = new ArrayList<>();

    private static Disk disk(Disk.Kind kind) { return new Disk(kind, Map.of()); }

    private static Disk installed(Disk.Kind kind) {
        Disk disk = disk(kind);
        Lodestar.install(disk, "");
        return disk;
    }

    private void insert(Drive... all) {
        drives.addAll(List.of(all));
        computer.drives(drives);
    }

    /** A drive for a disk that can be taken out. */
    private Drive slot(String type, Disk disk) {
        return new Drive(type, disk, () -> {
            drives.replaceAll(d -> d.disk() == disk ? new Drive(type, null, null) : d);
            computer.drives(drives);
        });
    }

    private void tick() {
        for (int i = 0; i < 4000 && (i < 3 || computer.busy() && computer.prompt() == null); i++) computer.tick();
    }

    /** What is on the screen after typing this. */
    private String run(String... lines) {
        for (String line : lines) {
            computer.type(line);
            tick();
        }
        return String.join("|", computer.screen());
    }

    private String show(String command) {
        run("clear");
        String screen = run(command);
        return screen.contains("|") ? screen.substring(screen.indexOf('|') + 1) : "";
    }

    @Test
    void nothingStartsWithoutASystem() {
        insert(Drive.fixed(disk(Disk.Kind.HDD)), slot("floppy", null));
        computer.start();
        String screen = String.join("|", computer.screen());
        assertTrue(screen.contains("disk0     hard disk         blank|floppy0   floppy drive      empty||No bootable device"), screen);
        assertEquals("", computer.prompt());

        // A tape or an ordinary floppy cannot start one, whatever is on it.
        Disk floppy = disk(Disk.Kind.FLOPPY);
        floppy.fill(installed(Disk.Kind.HDD).contents());
        drives.clear();
        insert(Drive.fixed(installed(Disk.Kind.TAPE)), slot("floppy", floppy));
        tick();
        assertNull(computer.system());

        // One that works starts by itself.
        insert(Drive.fixed(installed(Disk.Kind.SSD)));
        tick();
        assertEquals("admin@localhost:~$ ", computer.prompt());
    }

    @ParameterizedTest
    @EnumSource(value = Disk.Kind.class, names = {"FLOPPY", "CD", "FLASH", "BLURAY"})
    void installsFromRemovableDisks(Disk.Kind kind) {
        Disk source = installed(kind), target = disk(Disk.Kind.HDD);
        assertTrue(source.used() < kind.capacity, kind + " needs " + source.used());
        insert(Drive.fixed(target), slot("media", source));
        computer.start();
        tick();
        assertEquals("Drive [disk0]: ", computer.prompt());
        run("", "lab-3");
        assertTrue(computer.secret());
        String screen = run("hunter2");
        assertFalse(screen.contains("hunter2"));
        assertTrue(screen.endsWith("Done. Type reboot to start it."), screen);
        assertEquals(Lodestar.PROGRAMS.size(), target.contents().keySet().stream().filter(f -> f.startsWith("bin/")).count());

        // The disk in the computer goes first, even with the install disk still in it.
        run("reboot");
        assertEquals(target, computer.system());
        assertEquals("lab-3", computer.name());
        assertEquals("Password: ", computer.prompt());
        assertTrue(run("nope").endsWith("Password: ****|Wrong password"));
        for (int i = 0; i < 30; i++) computer.tick();
        run("hunter2");
        assertEquals("admin@localhost:~$ ", computer.prompt());
        assertEquals("bin/|boot/|dev/|etc/|home/|media/|share/|tmp/|usr/|var/", show("ls / > /tmp/x; cat /tmp/x"));

        // The other one can still be chosen.
        run("reboot media0");
        assertEquals(source, computer.system());
    }

    @Test
    void reinstallingCanKeepFiles() {
        Disk target = installed(Disk.Kind.SSD);
        target.fill(Map.of("home/diary", "day 1", "boot/lodestar.sys", "broken", "etc/motd", "mine"));
        insert(Drive.fixed(target), slot("cd", installed(Disk.Kind.CD)));
        computer.start();
        tick();
        assertTrue(run("disk0", "no", "", "").contains("Done"));
        run("reboot");
        assertEquals("mine", computer.screen().getFirst());
        assertEquals("day 1", show("cat diary"));
    }

    @ParameterizedTest
    @CsvSource({"2, flash channel color", "3, color", "4, color", "4, flash channel color"})
    void anOldInstallDiskGivesACompleteSystem(String version, String missing) throws ShellError {
        Disk old = installed(Disk.Kind.FLASH), target = disk(Disk.Kind.HDD);
        old.volume().write(Lodestar.VERSION_FILE, version + "\n");
        for (String program : missing.split(" ")) old.volume().remove("bin/" + program);
        insert(Drive.fixed(target), slot("flash", old));
        computer.start();
        tick();
        assertTrue(run("disk0", "", "").contains("Done"));
        run("reboot");
        assertEquals(target, computer.system());
        assertEquals("", show("color green"));
        assertEquals(Ink.GREEN, computer.color());
        for (String program : Lodestar.PROGRAMS) assertTrue(target.contents().containsKey("bin/" + program), program);
    }

    @Test
    void aSystemThatClaimedToBeCompleteIsRepairedOnce() throws ShellError {
        Disk hard = installed(Disk.Kind.HDD);
        hard.volume().write(Lodestar.VERSION_FILE, "4\n");
        for (String gone : List.of("bin/color", "bin/top")) hard.volume().remove(gone);
        insert(Drive.fixed(hard));
        computer.start();
        assertEquals("", show("color green"));
        assertFalse(hard.contents().containsKey("bin/top"), "someone deleted that");
        run("rm /bin/color");
        computer.start();
        assertFalse(hard.contents().containsKey("bin/color"), "it stays deleted");
    }

    @Test
    void installDisksCanBeMade() {
        Disk floppy = disk(Disk.Kind.FLOPPY);
        insert(Drive.fixed(installed(Disk.Kind.HDD)), slot("floppy", floppy));
        computer.start();
        assertTrue(run("install floppy0").endsWith("Done. This is an install disk now."));
        assertTrue(Lodestar.starts(floppy) && Lodestar.installer(floppy));
    }

    @Test
    void programsAreFiles() {
        insert(Drive.fixed(installed(Disk.Kind.HDD)), slot("floppy", installed(Disk.Kind.FLOPPY)));
        computer.start();
        run("rm /bin/ls");
        assertEquals("ls: not found. Type help for a list", show("ls"));
        run("cp /media/floppy/bin/ls /bin/dir; echo 1 > a; echo 1 > b");
        assertEquals("a b", show("echo $(dir)"));
        assertEquals("hello", show("echo 'echo hello' > /usr/bin/hi; hi"));
        run("echo '#!program l\u2592' > /bin/dir");
        assertEquals("dir: damaged. Copy it from an install disk", show("dir"));
    }

    @Test
    void labelsNameTheFolder() {
        Disk floppy = disk(Disk.Kind.FLOPPY);
        insert(Drive.fixed(installed(Disk.Kind.HDD)), slot("floppy", floppy), slot("cd", null));
        computer.start();
        assertEquals("empty|system|blank", show("cat /dev/cd0 /dev/disk0 /dev/floppy0"));
        run("label floppy0 notes", "echo hi > /media/notes/a");
        assertEquals(Map.of("a", "hi\n"), floppy.contents());
        assertTrue(show("df").contains("/media/notes               19 of   4096 B floppy0"));
        floppy.locked(true);
        assertEquals("rm: the disk is write-protected", show("rm /media/notes/a"));
        floppy.locked(false);
        run("format floppy0", "yes");
        assertTrue(floppy.blank());
        run("eject floppy0");
        assertEquals("", show("ls /media"));
        assertEquals("eject: open the computer to take it out", show("eject disk0"));
        assertEquals("format: the computer runs from it", show("format disk0"));
    }

    @Test
    void discsAreWrittenOnce() {
        Disk disc = disk(Disk.Kind.CD);
        insert(Drive.fixed(installed(Disk.Kind.HDD)), slot("cd", disc));
        computer.start();
        run("mkdir a", "echo 1 > a/b", "cp -r a /media/cd");
        assertEquals("1", show("cat /media/cd/a/b"));
        assertEquals("a/b: is written for good", show("echo 2 > /media/cd/a/b"));
        run("format cd0", "yes");
        assertEquals("format: a CD is written for good", computer.screen().getLast());
        assertTrue(Disk.Kind.CD.fits(Part.BLURAY_DRIVE) && !Disk.Kind.BLURAY.fits(Part.CD_DRIVE));
    }

    @Test
    void scratchedDisksGiveBackPartOfTheirFiles() {
        String text = "0123456789\n".repeat(300);
        Disk disc = disk(Disk.Kind.CD);
        disc.fill(Map.of("logs/old", text));
        disc.scratch(30);
        insert(Drive.fixed(installed(Disk.Kind.HDD)), slot("cd", disc));
        computer.start();
        assertEquals("cat: logs/old: is scratched. Try recover", show("cat /media/cd/logs/old"));
        String result = show("recover /media/cd/logs saved");
        assertTrue(result.matches(" \\d\\d% saved  /home/saved/old"), result);
        String saved = computer.system().contents().get("home/saved/old");
        long lost = saved.chars().filter(c -> c == Disk.LOST).count();
        assertEquals(text.length(), saved.length());
        assertTrue(lost > 50 && lost < 700, lost + " letters are lost");
        disc.shock(1, new Random(1));
        assertEquals(70, disc.scratches());
    }

    @Test
    void losingTheSystemDiskStartsAgain() {
        insert(Drive.fixed(installed(Disk.Kind.HDD)));
        computer.start();
        run("echo 1 > /tmp/x", "nano /home/f");
        drives.clear();
        computer.drives(drives);
        computer.save("text");
        tick();
        assertTrue(String.join("", computer.screen()).contains("No bootable device"));
    }

    @Test
    void temporaryFilesGoAndTheLogStays() {
        insert(Drive.fixed(installed(Disk.Kind.HDD)));
        computer.start();
        run("echo 1 > /tmp/x", "echo 'echo up' > /etc/startup", "reboot");
        assertTrue(computer.screen().contains("up"));
        assertEquals("", show("ls /tmp"));
        assertTrue(show("cat /var/log/boot").contains("disk0     hard disk         system"));
    }

    @Test
    void oldComputersKeepWorking() {
        Map<String, String> own = new HashMap<>();
        own.put("boot", "patrol; cat /disk2/list > /dev/null");
        own.put("motd", "old\n");
        own.put("bin", null);
        own.put("bin/patrol", "echo patrol; cat /disk/log");
        own.put("notes", "see /disk2");
        Disk hard = disk(Disk.Kind.HDD), tape = disk(Disk.Kind.TAPE);
        hard.fill(Map.of("log", "quiet"));
        tape.fill(Map.of("list", "a"));
        Lodestar.makeRoom(hard, 0);
        Lodestar.install(hard, "");
        Lodestar.move(own, Arrays.asList(hard, tape), hard);
        insert(Drive.fixed(hard), slot("tape", tape));
        computer.start();
        tick();
        assertEquals(List.of("old", "patrol", "quiet"), computer.screen());
        assertEquals("admin@localhost:/$ ", computer.prompt());
        assertEquals("see /media/disk2", show("cat notes"));
        assertEquals("a", show("cat /media/disk2/list"));
    }

    @Test
    void aPulseCanBreakTheSystem() {
        Disk hard = installed(Disk.Kind.HDD);
        Random random = new Random(3);
        for (int i = 0; i < 10; i++) hard.pulse(1, random);
        assertFalse(Lodestar.starts(hard));
        insert(Drive.fixed(hard));
        computer.start();
        assertTrue(String.join("|", computer.screen()).contains("system damaged"));
    }
}
