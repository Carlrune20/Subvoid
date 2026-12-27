package subvoid.sim.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import subvoid.api.Frame;
import subvoid.sim.net.Address;
import subvoid.sim.net.Ip;
import subvoid.sim.net.Net;
import subvoid.sim.net.Packet;
import subvoid.sim.net.Subnet;

/** Computers on several subnets, with routers between them. */
class NetTest {
    /** Most bytes a data cable carries in a tick. */
    private static final int CABLE = 256;

    /** Wires that everyone on them hears. */
    private record Plug(Computer computer, String port, String wires) {}

    private record Sent(Computer from, String wires, Frame frame) {}

    private final List<Plug> plugs = new ArrayList<>();
    private final List<Computer> all = new ArrayList<>();
    private List<Sent> air = new ArrayList<>();
    private int largest;

    private final Computer desk = computer("desk", "offices", Map.of()), director = computer("director", "offices", Map.of("etc/ip", "10.37.1.20/24\n")), vault = computer("vault-computer", "deep", Map.of("home/plans", "secret\n"));
    private Computer router;

    private Computer make(String name, Map<String, String> files) {
        Disk disk = new Disk(Disk.Kind.NVME, Map.of());
        Lodestar.install(disk, name);
        disk.fill(files);
        Computer[] self = new Computer[1];
        Computer computer = new Computer(0, 200, 65_536, frame -> send(self[0], "data", frame), () -> "");
        self[0] = computer;
        computer.address(name);
        computer.drives(List.of(Drive.fixed(disk)));
        all.add(computer);
        return computer;
    }

    private Computer computer(String name, String wires, Map<String, String> files) {
        Computer computer = make(name, files);
        plugs.add(new Plug(computer, "data", wires));
        return computer;
    }

    /** @param wires what is on each of its ports */
    private Computer router(String name, Map<String, String> files, String... wires) {
        Computer computer = make(name, files);
        computer.router(List.of("1", "2", "3", "4"), (port, frame) -> send(computer, port, frame));
        for (int i = 0; i < wires.length; i++) plugs.add(new Plug(computer, String.valueOf(i + 1), wires[i]));
        return computer;
    }

    private void send(Computer from, String port, Frame frame) { plugs.stream().filter(plug -> plug.computer == from && plug.port.equals(port)).forEach(plug -> air.add(new Sent(from, plug.wires, frame))); }

    @BeforeEach
    void start() {
        router = router("router", Map.of("etc/network", "1 10.37.1.1/24 offices\n2 10.37.5.1/24 deep\n"), "offices", "deep");
        all.forEach(Computer::start);
        tick(80);
    }

    private void tick(int ticks) {
        for (int i = 0; i < ticks; i++) {
            all.forEach(Computer::tick);
            List<Sent> now = air;
            air = new ArrayList<>();
            for (Sent sent : now) {
                largest = Math.max(largest, sent.frame.size());
                for (Plug plug : plugs) if (plug.computer != sent.from && plug.wires.equals(sent.wires) && (sent.frame.to().equals(Frame.EVERYONE) || sent.frame.to().equals(plug.computer.address()))) plug.computer.heard(plug.port, sent.frame);
            }
        }
    }

    private String run(Computer computer, String line, int ticks) {
        computer.type("clear; " + line);
        tick(ticks);
        return String.join("|", computer.screen());
    }

    @Test
    void addressesAreReadAndWritten() {
        assertEquals("10.37.255.1", Ip.parse("10.37.255.1").toString());
        for (String wrong : List.of("10.37.1", "10.37.1.256", "10.037.1.1", "10,64,-3", "10.37.1.1.", "gate")) assertNull(Ip.parse(wrong), wrong);
        assertEquals("10.37.1.0/24", Subnet.parse("10.37.1.77/24").toString());
        assertEquals("10.37.1.127", Subnet.parse("10.37.1.77/25").everyone().toString());
        for (String wrong : List.of("10.37.1.0/24", "10.37.1.255/24", "10.37.1.1/31", "10.37.1.1")) assertNull(Address.parse(wrong), wrong);
        assertTrue(Subnet.parse("200.1.2.3/8").contains(Ip.parse("200.255.0.1")));
    }

    @Test
    void routersGiveOutAddresses() {
        Address given = desk.net.address();
        assertTrue(Subnet.parse("10.37.1.0/24").usable(given.ip()) && (given.ip().bits() & 255) >= 100, given.toString());
        assertEquals("10.37.1.20/24", director.net.address().toString());
        String screen = run(desk, "ip", 5);
        assertTrue(screen.contains(given.toString()) && screen.contains("offices, 10.37.1.0/24") && screen.contains("router"), screen);
        router.start();
        desk.start();
        tick(80);
        assertEquals(given, desk.net.address());
        assertTrue(router.system().contents().get("etc/leases").contains("1 director 10.37.1.20"));
        run(desk, "ip set 10.37.1.7/24", 60);
        assertEquals("10.37.1.7/24", desk.net.address().toString());
        assertTrue(run(director, "ping desk.offices", 60).contains("10.37.1.7"), String.join("|", director.screen()));
        run(desk, "ip auto", 60);
        assertEquals(given.subnet(), desk.net.address().subnet());
        router.stop();
        tick(120);
        assertNull(desk.net.address());
        assertNotNull(director.net.address());
        assertTrue(run(desk, "ping director", 50).contains("director"));
    }

    @Test
    void routersPassOnWhatIsMeantForOthers() {
        String there = vault.net.address().ip().toString();
        assertFalse(run(desk, "ping", 50).contains("vault"));
        assertTrue(run(desk, "ping " + there, 50).contains(there + " "), String.join("|", desk.screen()));
        assertTrue(run(desk, "ssh vault-computer.deep cat plans", 100).endsWith("secret"), String.join("|", desk.screen()));
        assertTrue(run(desk, "scp " + there + ":/home/plans /home; cat plans", 100).endsWith("secret"), String.join("|", desk.screen()));
        assertTrue(run(desk, "ssh nobody.deep", 200).endsWith("does not answer"), String.join("|", desk.screen()));
        run(desk, "ssh vault-computer.deep", 100);
        assertEquals("admin@vault-computer:~$ ", desk.prompt());
        run(desk, "exit", 60);
        assertTrue(run(desk, "scan 10.37.5.0/24", 60).contains(there + " "), String.join("|", desk.screen()));
        assertTrue(run(desk, "scan", 60).contains("director"));
        assertTrue(run(desk, "trace vault-computer.deep", 80).endsWith("1  10.37.1.1|2  " + there), String.join("|", desk.screen()));
        assertTrue(run(desk, "networks", 60).contains("10.37.5.0/24        deep"), String.join("|", desk.screen()));
        assertTrue(largest <= CABLE, largest + " bytes in a frame");
    }

    @Test
    void firewallsKeepPeopleOut() {
        router.system().fill(Map.of("etc/firewall", "# Only the director\nallow 10.37.1.20 deep\ndeny all deep\nnonsense\n"));
        tick(30);
        assertTrue(run(desk, "ssh vault-computer.deep cat plans", 200).endsWith("does not answer"));
        assertTrue(run(director, "ssh vault-computer.deep cat plans", 100).endsWith("secret"), String.join("|", director.screen()));
        String seen = router.system().contents().get("var/log/system");
        assertTrue(seen.contains("refused " + desk.net.address().ip()) && seen.contains("nonsense?"), seen);
        // The vault can ask others, and gets their answers
        assertTrue(run(vault, "ssh director.offices name", 100).endsWith("director"), String.join("|", vault.screen()));
        assertTrue(run(desk, "ssh director 'ssh vault-computer.deep cat plans'", 200).endsWith("secret"), String.join("|", desk.screen()));
    }

    @Test
    void routersFindEachOther() {
        Computer second = router("second", Map.of("etc/network", "place far\n1 10.52.0.1/24 link\n2 10.52.1.1/24 offices\n"), "between", "far offices");
        Computer third = router("third", Map.of("etc/network", "1 10.37.9.1/24 side\n2 10.37.8.1/24 lab\n"), "between", "deep");
        Computer other = computer("director", "far offices", Map.of());
        List.of(second, third, other).forEach(Computer::start);
        tick(500);
        String screen = run(desk, "networks", 60);
        assertTrue(screen.contains("10.52.1.0/24        offices              far"), screen);
        assertTrue(run(desk, "ssh director.offices.far 'ip | head -n 1'", 200).endsWith(other.net.address().toString()), String.join("|", desk.screen()));
        assertTrue(run(desk, "trace " + other.net.address().ip(), 120).contains("|4  "), String.join("|", desk.screen()));
        third.stop();
        tick(150);
        assertFalse(run(desk, "networks", 60).contains("far"));
        assertTrue(run(desk, "ping " + other.net.address().ip(), 60).endsWith("does not answer"));
    }

    @Test
    void mailAndSharedFilesTravel() {
        vault.system().fill(Map.of("share/map", "x marks it\n", "home/anna/notes", "", "etc/users", "anna guest\n", "boot/settings", "remote=off\n"));
        assertTrue(run(desk, "mail anna@vault-computer.deep 'Meet me'", 100).isEmpty(), String.join("|", desk.screen()));
        String letter = vault.system().contents().get("home/anna/mail/001");
        assertTrue(letter.startsWith("From: admin@desk.offices (" + desk.net.address().ip() + ")\nDay 1") && letter.endsWith("\n\nMeet me\n"), letter);
        assertTrue(run(desk, "echo hi | mail bob@vault-computer.deep", 100).endsWith("bob: no such user"));
        assertTrue(run(desk, "fetch vault-computer.deep", 100).endsWith("map"), String.join("|", desk.screen()));
        assertTrue(run(desk, "fetch vault-computer.deep map; cat map", 100).endsWith("x marks it"), String.join("|", desk.screen()));
        assertTrue(run(desk, "fetch vault-computer.deep ../etc/password", 100).endsWith("no such file"));
        run(desk, "mail admin 'note to me'", 20);
        assertTrue(run(desk, "mail", 20).contains("001  From: admin"));
    }

    /** A computer that only the records know. */
    private record Ghost(String name, Ip ip, List<String> kept) implements Absent.Host {
        @Override public boolean system() { return true; }
        @Override public Map<String, String> shared() { return Map.of("plans", "far plans\n"); }
        @Override public List<String> mailboxes() { return List.of("admin"); }
        @Override public void keep(String user, String from, String text) { kept.add(user + "|" + from + "|" + text); }
    }

    @Test
    void placesThatAreNotLoadedAnswer() {
        Ghost ghost = new Ghost("lab", Ip.parse("10.52.1.9"), new ArrayList<>());
        Absent place = new Absent("far", Map.of(Subnet.parse("10.52.1.0/24"), "offices"), List.of("deny all all ping\n"), List.of(ghost));
        // Its dish is on the wires of the vault
        Computer dish = computer("dish", "deep", Map.of());
        plugs.removeIf(plug -> plug.computer == dish);
        all.remove(dish);
        for (int i = 0; i < 700; i++) far(place, dish, i);
        run(desk, "clear", 1);
        desk.type("ping lab.offices.far; ssh lab.offices.far; fetch lab.offices.far plans; cat plans; mail lab.offices.far hello; networks");
        for (int i = 0; i < 500; i++) far(place, dish, i);
        String screen = String.join("|", desk.screen());
        assertTrue(screen.contains("lab.offices.far does not answer") && screen.contains("too far away") && screen.contains("|far plans|") && screen.contains("10.52.1.0/24"), screen);
        assertEquals(List.of("admin|admin@desk.offices (" + desk.net.address().ip() + ")|hello\n"), ghost.kept);
    }

    /** One tick with a dish that speaks for a place. */
    private void far(Absent place, Computer dish, int time) {
        for (Sent sent : List.copyOf(air)) if (sent.wires.equals("deep") && sent.frame.to().equals("dish") && sent.frame.topic().equals("ip"))
            place.heard(Packet.parse(sent.frame.body()), answer -> air.add(new Sent(dish, "deep", new Frame("dish", "router", "ip", answer.toString()))));
        place.tick();
        tick(1);
        if (time % 20 == 0) air.add(new Sent(dish, "deep", new Frame("dish", Frame.EVERYONE, "gate", "-")));
        if (time % 20 == 10) place.areas().forEach((net, area) -> air.add(new Sent(dish, "deep", new Frame("dish", Frame.EVERYONE, "route", Net.tell(new Net.Route(net, 0, "", "", area, "far"), 1)))));
    }

    /** Below each level is another, and the router between them only has an address on the lower one. */
    @Test
    void routersLeadFromLevelToLevel() {
        router("router-1", Map.of("etc/network", "1 10.9.1.1/24 level1\n2 - offices\n"), "level1", "offices").start();
        router("router-2", Map.of("etc/network", "1 10.9.2.1/24 level2\n2 - level1\n"), "level2", "level1").start();
        Computer middle = computer("middle", "level1", Map.of()), low = computer("low", "level2", Map.of());
        middle.start();
        low.start();
        tick(600);
        assertEquals("router-1", middle.net.gate());
        assertTrue(run(desk, "ping low.level2", 100).contains("ticks"), String.join("|", desk.screen()));
        assertTrue(run(low, "ping desk.offices", 100).contains("ticks"), String.join("|", low.screen()));
        assertTrue(run(desk, "ssh low.level2 cat /etc/name", 100).endsWith("low"), String.join("|", desk.screen()));
    }
}
