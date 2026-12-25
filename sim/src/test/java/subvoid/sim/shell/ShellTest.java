package subvoid.sim.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import subvoid.api.Frame;

/** What the shell can do on a computer with a system. */
class ShellTest {
    private final Disk disk = new Disk(Disk.Kind.NVME, Map.of());
    private final List<Frame> sent = new ArrayList<>();
    private final Computer computer = new Computer(0, 200, 65_536, sent::add, () -> "");

    @BeforeEach
    void start() {
        Lodestar.install(disk, "lab");
        computer.address("lab");
        computer.drives(List.of(Drive.fixed(disk)));
        computer.start();
        tick(2);
    }

    private void tick(int ticks) { for (int i = 0; i < ticks; i++) computer.tick(); }

    private String run(String command) {
        computer.type("clear");
        tick(1);
        int prompt = computer.prompt().length();
        computer.type(command);
        for (int i = 0; i < 400 && (i < 2 || computer.busy() && computer.prompt() == null && !computer.keys()); i++) computer.tick();
        List<String> screen = computer.screen();
        int typed = prompt + command.length() - 1;
        return screen.isEmpty() ? "" : String.join("|", screen.subList(Math.min(typed / Computer.COLUMNS + 1, screen.size()), screen.size()));
    }

    /** Answers questions. */
    private void type(String... lines) {
        for (String line : lines) {
            computer.type(line);
            tick(3);
        }
    }

    private String script(String text) {
        disk.fill(Map.of("home/s", text));
        return run("sh s a 'b c'");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
        "hi() { echo hi $1; }; hi you ~ hi you",
        "function twice { $@; $@; }; twice echo x ~ x|x",
        "f() { return 3; echo no; }; f; echo $? ~ 3",
        "x=1; f() { local x=2; echo $x; }; f; echo $x ~ 2|1",
        "a=(one 'two three' four); echo ${#a[@]} ${a[1]} ${a[-1]} ~ 3 two three four",
        "a=(1 2); a+=(3); a[5]=6; for i in \"${a[@]}\"; do echo -n \"<$i>\"; done ~ <1><2><3><><><6>",
        "x=door; x+=0; echo $x ${#x} ~ door0 5",
        "x=a.b.c; echo ${x%.*} ${x%%.*} ${x#*.} ${x##*.} ~ a.b a b.c c",
        "x=a-b-c; echo ${x/-/+} ${x//-/} ${x:2:1} ${x: -1} ${x^^} ~ a+b-c abc b c A-B-C",
        "echo ${nope:-other} [${nope:+set}] ${y:=5} $y ~ other [] 5 5",
        "case door12 in lift*) echo a;; door?|door??) echo b;; *) echo c;; esac ~ b",
        "case x in y) echo y;; esac; echo $? ~ 0",
        "{ echo a; echo b; } | tail -n 1 ~ b",
        "alias say='echo hey'; say you ~ say: not found. Type help for a list",
        "printf '%s=%03d\\n' a 7 b 12 ~ a=007|b=012",
        "printf '%-4s|\\n' ab | tr 'a-z|' 'A-Z.' ~ AB  .",
        "echo 'a:b:c' | cut -d : -f 2- ~ b:c",
        "echo abcdef | cut -c 2-3,5 ~ bce",
        "printf 'a\\na\\nb\\n' | uniq -c ~ `   2 a|   1 b`",
        "echo $HOME $USER $HOSTNAME ~ /home admin lab",
        "return ~ return: only works in a function or script",
        "which ls cd nope ~ /bin/ls|cd is part of the shell|nope is nowhere"})
    void language(String command, String expected) { assertEquals(expected, run(command)); }

    @Test
    void scriptsKeepWordsTogetherAndNameTheLineOfAMistake() {
        assertEquals("2 b c", script("f() { echo $# $2; }\nf \"$@\""));
        assertEquals("sh: line 3: syntax error: expected fi after then, not th|e end", script("echo a\nif true; then\necho b\n"));
        assertEquals("sh: s: x", script("a=(1\n 2 # no\n)\necho sh: s: x"));
    }

    @Test
    void aliasesAndTheProfileStay() {
        run("alias ll='ls -l'");
        assertEquals("etc/                 ", run("ll / | grep etc") + " ".repeat(0));
        disk.fill(Map.of("etc/profile", "alias hey='echo hello'\nplace=lab"));
        computer.start();
        assertEquals("hello lab", run("hey $place"));
        assertTrue(run("alias x=x; x").contains("not found"));
    }

    @Test
    void jobsRunNextToEachOther() {
        assertEquals("[2] sleep 1; echo late|now", run("{ sleep 1; echo late; } & echo now").replace("{ ", "").replace("; }", ""));
        tick(30);
        String screen = String.join("|", computer.screen());
        assertTrue(screen.contains("late|[2] done"), screen);
        assertTrue(run("while true; do x=1; done & sleep 0.1; ps").contains("while true"), "ps shows it");
        assertEquals("1", run("n=0; while [ $n -lt 1 ]; do n=$((n + 1)); done; echo $n"), "the shell still works");
        assertEquals("", run("kill 2"));
        assertEquals("", run("jobs"));
        assertEquals("3", run("f() { exit 3; }; f & wait; echo $?").replaceAll(".*\\|", ""));
        String many = script("i=0\nwhile true; do sleep 100 & i=$((i + 1)); done");
        assertTrue(many.contains("too much is running already"), many);
        assertTrue(computer.shells().size() <= 16);
    }

    @Test
    void aJobCanComeToTheFront() {
        run("{ read x; echo got $x; } &");
        assertTrue(computer.prompt().endsWith("$ "), "the job waits in the background");
        run("fg");
        assertEquals("", computer.prompt());
        computer.type("it");
        tick(3);
        assertEquals("got it", computer.screen().getLast());
        assertEquals("admin@lab:~$ ", computer.prompt());
        run("sleep 50 &");
        run("fg");
        computer.interrupt();
        tick(2);
        assertEquals("admin@lab:~$ ", computer.prompt());
        assertEquals("", run("jobs"));
    }

    @Test
    void runawayJobsShareTheSteps() {
        for (int i = 0; i < 6; i++) run("while true; do x=$(seq 500 | sort -r); done &");
        Assertions.assertTimeout(Duration.ofSeconds(4), () -> tick(400));
        assertEquals("ok", run("echo ok"));
        assertEquals(1, computer.used(), 0.05);
        // Copies of a big variable count for every job.
        for (int i = 2; i < 8; i++) run("kill " + i);
        assertTrue(script("x=$(seq 1500)\na=$x\nb=$x\nc=$x\nsleep 1 &\nsleep 1 &\nsleep 1 &").contains("out of memory"));
    }

    @Test
    void servicesStartWithTheComputer() {
        disk.fill(Map.of("etc/service/beat", "while true; do echo beat; sleep 1; done", "etc/service/idle.off", "echo idle", "etc/service/bad", "if"));
        computer.start();
        tick(30);
        assertFalse(computer.busy(), "a service does not count as work at the keyboard");
        String log = run("log");
        assertTrue(log.contains("beat: beat") && log.contains("bad: syntax error") && !log.contains("idle"), log);
        assertTrue(run("service").contains("beat                 at start     running"));
        run("service stop beat");
        assertTrue(run("service").contains("beat                 at start     stopped") || run("service").contains("beat                 at start     failed"));
        run("service start idle");
        assertTrue(run("log | tail -n 2").contains("idle: idle"));
        run("service disable beat");
        assertTrue(disk.contents().containsKey("etc/service/beat.off") && !disk.contents().containsKey("etc/service/beat"));
    }

    @Test
    void theLogKnowsAboutPowerCuts() {
        computer.time(8000);
        run("log all quiet");
        tick(25);
        computer.stop();
        computer.start();
        String log = run("log");
        assertTrue(log.contains("Day 1 14:0") && log.contains("all quiet"), log);
        assertTrue(log.contains("the power went out"), log);
        computer.shutDown();
        computer.start();
        assertTrue(run("log | tail -n 2").matches(".*switched off\\|.*started"), "a clean end is no power cut");
        assertTrue(run("date").startsWith("Day 1 14:0"));
    }

    @Test
    void historyAndCompletion() {
        run("echo one");
        run("echo two");
        computer.recall(1);
        assertEquals("echo two", computer.fill());
        computer.recall(2);
        assertEquals("echo one", computer.fill());
        int fills = computer.fills();
        disk.fill(Map.of("home/notes.txt", "", "home/notebook", "", "home/other/x", ""));
        computer.complete("cat no");
        assertEquals("cat note", computer.fill());
        assertEquals(fills + 1, computer.fills());
        computer.complete("cat note");
        assertEquals("notebook   notes.txt", computer.screen().getLast());
        computer.complete("cat notes");
        assertEquals("cat notes.txt ", computer.fill());
        computer.complete("ls ot");
        assertEquals("ls other/", computer.fill());
        computer.complete("sor");
        assertEquals("sort ", computer.fill());
        computer.complete("ls | jour");
        assertEquals("ls | journal ", computer.fill());
        computer.start();
        tick(1);
        computer.recall(1);
        assertEquals("echo two", computer.fill(), "it is kept on the disk");
        assertEquals("notebook   notes.txt  other/", run("ls"));
        assertTrue(run("ls -a").contains(".history"));
    }

    @Test
    void guestsOnlyChangeWhatIsTheirs() {
        run("user add anna");
        assertTrue(computer.secret());
        type("rose");
        run("passwd");
        type("boss");
        run("logout");
        assertEquals("Name: ", computer.prompt());
        type("anna");
        assertEquals("Password: ", computer.prompt());
        type("nope");
        tick(30);
        assertEquals("Name: ", computer.prompt());
        type("anna");
        type("rose");
        assertEquals("anna@lab:~$ ", computer.prompt());
        assertEquals("anna", run("whoami"));
        assertEquals("", run("echo mine > note"));
        for (String forbidden : List.of("echo x > /etc/motd", "rm /bin/ls", "cat /etc/users", "echo 1 > /home/note", "passwd admin", "format disk0", "reboot", "user add bob admin", "service start x", "name x",
                "cp note ../../etc/note", "mkdir /x", "kill 1; kill 1", "pkg install x", "color red"))
            assertTrue(run(forbidden).contains("only an administrator") || run(forbidden).contains("that is this shell"), forbidden + ": " + run(forbidden));
        assertEquals("mine", run("cat ~/note"));
        run("logout");
        type("admin");
        type("boss");
        assertEquals("admin@lab:~$ ", computer.prompt());
        assertTrue(run("log").contains("wrong password for anna"));
        assertEquals("", run("user remove anna"));
        assertEquals("admin                admin", run("user"));
        run("logout");
        assertEquals("Password: ", computer.prompt());
    }

    @Test
    void damagedProgramsCanBeRepaired() {
        Disk floppy = new Disk(Disk.Kind.FLOPPY, Map.of());
        Lodestar.install(floppy, "");
        disk.fill(Map.of("bin/ls", "#!pro\u2592ram ls", "home/x", "a\u2592"));
        run("rm /bin/cat");
        assertTrue(run("fsck").contains("2 damaged") || run("fsck").contains("3 damaged"), run("fsck"));
        assertTrue(run("fsck -f").contains("put in an install disk"));
        computer.drives(List.of(Drive.fixed(disk), new Drive("floppy", floppy, null)));
        String result = run("fsck -f");
        assertTrue(result.endsWith("3 damaged, 2 repaired"), result);
        assertEquals("a\u2592", run("cat x"));
    }

    @Test
    void disksCanMove() {
        Disk floppy = new Disk(Disk.Kind.FLOPPY, Map.of("f", "x"));
        computer.drives(List.of(Drive.fixed(disk), new Drive("floppy", floppy, null)));
        run("mount floppy0 music");
        assertEquals("music/", run("ls /media"));
        run("unmount floppy0");
        assertEquals("", run("ls /media"));
        assertEquals("unmount: the computer runs from it", run("unmount nvme0"));
        run("mount floppy0");
        assertEquals("floppy/", run("ls /media"));
    }

    @Test
    void oldSystemsGetTheNewPrograms() {
        run("rm /boot/version /bin/top /bin/ls; rm -r /etc/service");
        computer.start();
        assertTrue(disk.contents().containsKey("bin/top") && disk.contents().containsKey("etc/service") && !disk.contents().containsKey("bin/ls"));
        run("rm /bin/top");
        computer.start();
        assertFalse(disk.contents().containsKey("bin/top"), "it stays deleted");
    }

    @Test
    void aSystemFromBeforeColorsGetsThem() {
        run("echo 3 > /boot/version; rm /bin/color /bin/flash");
        computer.start();
        assertTrue(disk.contents().containsKey("bin/color") && !disk.contents().containsKey("bin/flash"));
    }

    @Test
    void theScreenHasAColorThatStays() {
        assertNull(computer.color());
        assertTrue(run("color").startsWith("not set|"));
        long before = computer.version();
        assertEquals("", run("color green"));
        assertEquals(Ink.GREEN, computer.color());
        assertTrue(computer.version() > before);
        computer.start();
        tick(2);
        assertEquals(Ink.GREEN, computer.color());
        assertEquals("color: pink: no such color. Type color for a list", run("color pink"));
        run("color off");
        assertNull(computer.color());
        run("color off");
        assertNull(computer.color());
    }

    @Test
    void wordsHaveColorsThatTakeNoRoom() {
        String red = "\uE013", green = "\uE016", end = "\uE010";
        assertEquals(red + "HOT" + end, run("color red HOT"));
        assertNull(computer.color(), "the screen stays as it was");
        assertEquals("Reactor " + red + "HOT" + end + "!", run("echo \"Reactor $(color red HOT)!\""));
        assertEquals(red + "a " + green + "b" + red + " c" + end, run("color red \"a $(color green b) c\""));
        assertEquals(red + "b" + end, run("color red \"$(printf 'a\\nb')\" | grep b"));
        assertEquals("a b", run("color off \"a $(color green b)\""));
        assertEquals(green + "ab" + end + "  |", run("printf '%-4s|' $(color green ab)"));

        // A line that is exactly full, one that is longer, and one with nothing but marks.
        String full = "x".repeat(Computer.COLUMNS);
        assertEquals(red + full + "|" + "next", run("color red " + full + "; echo next").replace(end, ""));
        assertEquals(red + full + "|" + red + "xx" + end, run("color red " + full + "xx"));
        assertEquals(1, run("for i in $(seq 50); do echo -n \"$(color red '')\"; done; echo").length() + 1);
        assertEquals(red + "cd", Ink.skip("a" + red + "bcd", 2));
        assertEquals("cd", Ink.skip("cd", -3));
    }

    @Test
    void programsTakeTheWholeScreen() {
        run("top");
        assertTrue(computer.keys());
        assertNull(computer.prompt());
        assertTrue(computer.screen().getFirst().startsWith("processor ["));
        computer.key("q");
        tick(1);
        assertFalse(computer.keys());
        assertEquals("admin@lab:~$ ", computer.prompt());

        disk.fill(Map.of("home/a", "text", "home/long", "line\n".repeat(50) + "needle\n"));
        run("mkdir box; files box");
        for (String key : List.of("down", "c")) computer.key(key);
        tick(2);
        assertEquals("text", disk.contents().get("home/box/a"));
        assertTrue(computer.screen().stream().anyMatch(line -> line.contains("copied to /home/box")));
        for (String key : List.of("r", "backspace", "b", "enter", "enter")) computer.key(key);
        tick(2);
        assertTrue(!disk.contents().containsKey("home/a"));
        assertTrue(disk.contents().containsKey("home/b"), disk.contents().keySet().toString());
        computer.interrupt();
        run("less long");
        for (String key : List.of("/", "n", "e", "e", "d", "enter")) computer.key(key);
        tick(1);
        assertTrue(computer.screen().contains("needle"));
        computer.interrupt();
        assertEquals("admin@lab:~$ ", computer.prompt());
        assertEquals("top: needs a screen. Start it without &", run("top & wait").replaceAll("\\[.*?\\|", "").replaceAll("\\|.*", ""));
    }

    @Test
    void theDashboardShowsAndSwitchesMachines() {
        disk.fill(Map.of("etc/dashboard", "# test\n/dev/tank | Fuel | 0 | 200 | l\ndoor0 | Gate\nghost"));
        computer.heard(new Frame("tank", Frame.EVERYONE, Frame.STATE, "tank 50"));
        computer.heard(new Frame("1,2,3", Frame.EVERYONE, Frame.STATE, "door 0"));
        run("dash");
        String screen = String.join("|", computer.screen());
        assertTrue(screen.contains("> Fuel") && screen.contains("50 l") && screen.contains("Gate") && screen.contains("off") && screen.contains("silent"), screen);
        computer.key("down");
        computer.key("enter");
        tick(1);
        assertEquals(new Frame("lab", "1,2,3", Frame.SET, "1"), sent.getLast());
    }

    @Test
    void softwareComesOnDisks() {
        for (Software software : Software.values()) {
            Disk cd = software.disk();
            assertTrue(cd.used() <= cd.kind.capacity, software + " is too big");
            computer.drives(List.of(Drive.fixed(disk), new Drive("cd", cd, null)));
            assertTrue(run("pkg search").startsWith(software.id()), software.id());
            String done = run("pkg install " + software.id());
            assertTrue(done.contains("/usr/bin/" + software.id()) || done.contains("/etc/service/"), done);
            assertTrue(run("pkg").contains(software.id()));
            disk.contents().forEach((path, text) -> {
                if (text != null && (path.startsWith("usr/bin/") || path.startsWith("etc/service/"))) Assertions.assertDoesNotThrow(() -> Script.parse(text), path);
            });
            run("pkg remove " + software.id());
            assertTrue(disk.contents().keySet().stream().noneMatch(path -> path.startsWith("usr/bin/") || path.startsWith("etc/service/")), "nothing is left");
        }
        Disk floppy = new Disk(Disk.Kind.FLOPPY, Map.of());
        computer.drives(List.of(Drive.fixed(disk), new Drive("floppy", floppy, null)));
        run("echo 'echo made it' > hello; pkg make greet /media/floppy hello; pkg install greet");
        assertEquals("made it", run("hello"));
    }

    /** Machines say how they are doing every second. */
    private void hear(int ticks, String... states) {
        for (int i = 0; i < ticks; i++) {
            if (i % 20 == 0) for (String state : states) computer.heard(new Frame(state.split(" ")[0], Frame.EVERYONE, Frame.STATE, state.substring(state.indexOf(' ') + 1)));
            computer.tick();
        }
    }

    private void insert(Software software) {
        computer.drives(List.of(Drive.fixed(disk), new Drive("cd", software.disk(), null)));
        run("pkg install " + software.id());
    }

    @Test
    void theSoftwareWorks() {
        insert(Software.LIFT);
        hear(5, "car elevator 1", "shaft elevator 0", "gate door 0");
        assertEquals("", run("lift car 2"));
        assertEquals(new Frame("lab", "car", Frame.SET, "2"), sent.getLast());
        computer.type("lift");
        hear(20, "car elevator 1", "shaft elevator 0");
        String menu = String.join("|", computer.screen());
        assertTrue(menu.contains(" 1  car                  floor 1") && menu.contains(" 2  shaft                moving"), menu);
        type("2 1");
        hear(20);
        assertEquals(new Frame("lab", "shaft", Frame.SET, "1"), sent.getLast());
        type("q");
        assertEquals("admin@lab:~$ ", computer.prompt());

        insert(Software.WATCHMAN);
        hear(60, "gate door 0", "eye sensor 0");
        hear(60, "gate door 1", "eye sensor 0");
        hear(60, "gate door 0", "eye sensor 0");
        assertTrue(run("watchman").matches("(?s).*gate is on.*gate is off") && !run("watchman").contains("eye"), run("log"));

        insert(Software.SAFE);
        type("safe");
        for (int i = 0; i < 8; i++) type("0000");
        assertTrue(computer.screen().stream().anyMatch(line -> line.matches("ALARM. The code was \\d{4}\\.")) && computer.prompt() != null, String.join("|", computer.screen()));
    }
}
