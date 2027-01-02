package subvoid.sim.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import subvoid.sim.chart.Chart;
import subvoid.sim.chart.Ground;
import subvoid.sim.chart.Picture;

/** The map program, with land that is the same everywhere. */
class MapTest {
    private final Computer computer = new Computer(0, 200, 65_536, frame -> {}, () -> "");
    private Chart.Spot here = new Chart.Spot(100, 200);
    private Chart.View asked;

    @BeforeEach
    void start() {
        Disk disk = new Disk(Disk.Kind.HDD, Map.of());
        Lodestar.install(disk, "");
        computer.chart(new Chart() {
            @Override
            public Sheet look(View view) {
                asked = view;
                byte[] cells = new byte[view.wide() * view.high()];
                Arrays.fill(cells, Picture.cell(Ground.SAND, Picture.EVEN));
                return new Sheet(cells, List.of(new Mark("Base Hill-1", 300, 200), new Mark("Hut-2", 150, 200)), "Delta79-Des", 64, true);
            }

            @Override public Spot here() { return here; }
        });
        computer.drives(List.of(Drive.fixed(disk), new Drive("flash", Software.MAP.disk(), null)));
        computer.start();
        tick(5);
    }

    private void tick(int ticks) { for (int i = 0; i < ticks; i++) computer.tick(); }

    private String screen() { return String.join("\n", computer.screen()); }

    private void type(String line) {
        computer.type(line);
        tick(25);
    }

    private void key(String key) {
        computer.key(key);
        tick(15);
    }

    @Test
    void comesOnADisk() {
        type("map");
        assertTrue(screen().contains("not found"), screen());
        type("pkg install map");
        type("map");
        assertTrue(computer.keys(), screen());
        assertTrue(screen().startsWith("Delta79-Des"), screen());
        assertTrue(screen().contains("Base Hill-1") && screen().contains("x 100  z 200  height 64"), screen());
        Picture picture = computer.picture();
        assertNotNull(picture);
        assertEquals(Computer.COLUMNS * 5, picture.wide());
        assertEquals(Ground.HERE, Picture.ground(picture.cells()[picture.high() / 2 * picture.wide() + picture.wide() / 2]));
        // Zoomed out, names are short
        key("-");
        assertTrue(screen().contains("Hill-1") && !screen().contains("Base Hill-1"), screen());
        key("q");
        assertNull(computer.picture());
        assertEquals("admin@localhost:~$ ", computer.prompt());
    }

    @Test
    void movesAndMarks() {
        type("pkg install map");
        type("map 0 0");
        key("right");
        assertEquals(7 * 5 * asked.step(), asked.x());
        int step = asked.step();
        key("+");
        assertEquals(step / 2, asked.step());
        // The closest site to the computer comes first
        key("n");
        assertEquals(150, asked.x());
        key("n");
        assertEquals(300, asked.x());
        key("click 28 9");
        assertEquals(300, asked.x());
        key("m");
        key("q");
        type("cat /home/places");
        assertTrue(screen().contains("mark1 300 200"), screen());
        type("map mark1");
        key("delete");
        key("q");
        type("clear");
        type("cat /home/places");
        assertTrue(!screen().contains("mark1"), screen());
    }

    @Test
    void remembersWhereItWas() {
        here = null;
        type("pkg install map");
        type("map");
        assertTrue(screen().contains("Position unknown"), screen());
        key("q");
        computer.position("gate", -40, 70);
        type("map");
        assertEquals(-40, asked.x());
        assertEquals(70, asked.z());
    }

    @Test
    void everythingThatIsInstalledIsOnTheList() {
        assertEquals(List.of("usr/bin/map", "usr/pkg/map"), List.copyOf(Software.MAP.installed().keySet()));
        assertEquals("usr/bin/map\n", Software.MAP.installed().get("usr/pkg/map"));
    }
}
