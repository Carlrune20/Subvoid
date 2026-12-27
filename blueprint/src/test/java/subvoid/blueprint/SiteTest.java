package subvoid.blueprint;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import subvoid.api.BlockKey;
import subvoid.api.Cell;
import subvoid.api.PortKey;
import subvoid.api.Side;

class SiteTest {
    private static Catalog catalog;
    private static final BlockKey GENERATOR = new BlockKey(1, 1, 1), LAMP = new BlockKey(6, 3, 1);
    private Site site;
    private SiteEditor editor;

    @BeforeAll
    static void load() throws IOException {
        try (Reader reader = Files.newBufferedReader(Path.of("../catalog/blocks.json"))) {
            catalog = new Catalog(reader);
        }
    }

    /** A closed room with a running generator wired to a lamp. */
    @BeforeEach
    void room() {
        site = new Site(new BlockKey(20, 6, 20));
        editor = new SiteEditor(site, catalog);
        editor.room(Area.between(new BlockKey(0, 0, 0), new BlockKey(8, 5, 8)), BlockRef.parse("concrete"));
        editor.set(GENERATOR, BlockRef.parse("generator[facing=south,active=true]"));
        editor.set(LAMP, BlockRef.parse("lamp[facing=south]"));
        editor.connect(new PortKey(GENERATOR, "power"), new PortKey(LAMP, "power"), null, List.of());
    }

    private List<String> problems() { return SiteCheck.check(site, catalog).stream().map(SiteCheck.Issue::message).toList(); }

    private List<Object> contents() {
        List<Object> all = new java.util.ArrayList<>(List.of(site.size(), site.wires(), site.markers()));
        Area.of(site.size()).each(at -> all.add(String.valueOf(site.get(at))));
        return all;
    }

    private void reachable() { editor.fill(Area.between(new BlockKey(8, 1, 4), new BlockKey(8, 2, 4)), BlockRef.AIR); }

    @Test
    void settingsFollowTheirMachine() throws IOException {
        editor.configure(LAMP, "name", "hall_lamp");
        assertEquals("hall_lamp", SiteFile.parse(SiteFile.print(site)).settings(LAMP).get("name"));
        editor.copy(new Area(LAMP, LAMP), new BlockKey(3, 3, 3), 1, false);
        assertEquals("hall_lamp", site.settings(new BlockKey(3, 3, 3)).get("name"));
        editor.set(LAMP, BlockRef.AIR);
        assertTrue(site.settings(LAMP).isEmpty());
        editor.undo();
        assertEquals("hall_lamp", site.settings(LAMP).get("name"));
        assertThrows(IllegalArgumentException.class, () -> editor.configure(LAMP, "channel", "3"));
    }

    @Test
    void weldsJoinBoxesThatShareABlock() throws IOException {
        BlockKey a = new BlockKey(10, 0, 10), b = new BlockKey(11, 0, 10), c = new BlockKey(12, 0, 10), other = new BlockKey(12, 0, 12);
        for (BlockKey at : List.of(a, b, c, other)) editor.set(at, BlockRef.parse("concrete"));
        assertEquals(java.util.Set.of(a), site.welded(a).blocks());
        editor.weld(new Area(a, b));
        editor.weld(new Area(b, new BlockKey(12, 1, 10)));
        assertEquals(java.util.Set.of(a, b, c), site.welded(a).blocks());
        assertEquals(site.welds(), SiteFile.parse(SiteFile.print(site)).welds());
        editor.copy(Area.between(a, new BlockKey(12, 1, 10)), new BlockKey(14, 0, 10), 1, false);
        assertEquals(3, site.welded(new BlockKey(14, 0, 10)).blocks().size());
        assertEquals(2, editor.unweld(b));
        assertEquals(java.util.Set.of(a), site.welded(a).blocks());
        editor.undo();
        assertEquals(3, site.welded(a).blocks().size());
        assertThrows(IllegalArgumentException.class, () -> editor.weld(new Area(new BlockKey(0, 0, 0), new BlockKey(24, 0, 0))));
    }

    @Test
    void weldsJoinOnlyBlocksThatTouch() {
        BlockKey a = new BlockKey(10, 0, 10), b = new BlockKey(11, 0, 10), apart = new BlockKey(13, 0, 10), lamp = new BlockKey(10, 1, 10), under = new BlockKey(10, 2, 10);
        for (BlockKey at : List.of(a, b, apart, under)) editor.set(at, BlockRef.parse("concrete"));
        editor.weld(new Area(a, apart));
        assertEquals(java.util.Set.of(a, b), site.welded(a).blocks());
        // The weld shrinks to what it holds.
        assertEquals(List.of(new Area(a, b)), site.welded(a).trimmed());
        // A light comes along with the block it hangs on, but does not drag the block on its other side.
        editor.set(lamp, BlockRef.parse("ceiling_light[face=floor,facing=north]"));
        assertEquals(java.util.Set.of(a, b, lamp), site.welded(a).blocks());
        assertEquals(java.util.Set.of(under), site.welded(under).blocks());
    }

    @Test
    void checkFindsPulleysThatCannotLift() {
        BlockKey pulley = new BlockKey(12, 5, 12), load = new BlockKey(12, 1, 12);
        editor.set(pulley, BlockRef.parse("rope_pulley"));
        editor.set(load, BlockRef.parse("jammer[facing=south]"));
        assertTrue(problems().stream().anyMatch(p -> p.contains("nothing welded below")), problems()::toString);
        editor.weld(new Area(load, load));
        assertTrue(problems().stream().noneMatch(p -> p.contains("rope pulley")), problems()::toString);
        editor.fill(Area.between(new BlockKey(9, 0, 9), new BlockKey(16, 0, 16)), BlockRef.parse("concrete"));
        editor.fill(Area.between(new BlockKey(13, 1, 12), new BlockKey(15, 4, 14)), BlockRef.AIR);
        editor.fill(Area.between(new BlockKey(12, 1, 13), new BlockKey(12, 4, 14)), BlockRef.AIR);
        editor.fill(Area.between(new BlockKey(12, 2, 12), new BlockKey(12, 4, 12)), BlockRef.AIR);
        BlockKey still = new BlockKey(15, 1, 12);
        editor.set(still, BlockRef.parse("jammer[facing=south]"));
        editor.connect(new PortKey(load, "data"), new PortKey(still, "data"), null, List.of());
        assertTrue(problems().stream().anyMatch(p -> p.contains("ties a door")), problems()::toString);
    }

    @Test
    void checkFindsDoorsThatCannotOpen() {
        BlockKey drive = new BlockKey(12, 3, 12), door = new BlockKey(12, 2, 12);
        editor.set(door, BlockRef.parse("concrete"));
        editor.set(drive, BlockRef.parse("door_drive[facing=north]"));
        assertTrue(problems().stream().anyMatch(p -> p.contains("nothing welded below")), problems()::toString);
        editor.weld(new Area(door, door));
        editor.set(new BlockKey(13, 2, 12), BlockRef.parse("concrete"));
        assertTrue(problems().stream().noneMatch(p -> p.contains("cannot open its door")), problems()::toString);
        editor.configure(drive, "slide", "left");
        assertTrue(problems().stream().anyMatch(p -> p.contains("cannot open its door")), problems()::toString);
        editor.configure(drive, "slide", "right");
        assertTrue(problems().stream().noneMatch(p -> p.contains("cannot open its door")), problems()::toString);
        editor.copy(Area.between(new BlockKey(12, 2, 12), drive), new BlockKey(16, 2, 16), 0, true);
        assertTrue(site.settings(new BlockKey(16, 3, 16)).isEmpty());
    }

    @Test
    void checkFindsBearingsWithoutALoad() {
        BlockKey bearing = new BlockKey(12, 3, 12), last = new BlockKey(14, 4, 12);
        editor.set(bearing, BlockRef.parse("bearing[face=floor,facing=north]"));
        assertTrue(problems().stream().anyMatch(p -> p.contains("nothing in front of it")), problems()::toString);
        editor.fill(Area.between(new BlockKey(12, 4, 12), last), BlockRef.parse("concrete"));
        editor.weld(Area.between(new BlockKey(12, 4, 12), last));
        assertTrue(problems().stream().noneMatch(p -> p.contains("The bearing")), problems()::toString);
        editor.weld(Area.between(bearing, new BlockKey(12, 4, 12)));
        assertTrue(problems().stream().anyMatch(p -> p.contains("welded to its own load")), problems()::toString);
    }

    @Test
    void savesAndLoadsWithoutLoss() throws IOException {
        editor.mark(new Marker(Marker.Kind.LOOT, "crate", new BlockKey(3, 1, 3)));
        String text = SiteFile.print(site);
        Site loaded = SiteFile.parse(text);
        assertEquals(text, SiteFile.print(loaded));
        assertEquals(site.wires(), loaded.wires());
        assertEquals(site.markers(), loaded.markers());
        Area.of(site.size()).each(at -> assertEquals(site.get(at), loaded.get(at)));
    }

    /** The mod can give a block another property later. */
    @Test
    void oldFilesGetTheUsualValueOfNewProperties() throws IOException {
        String text = SiteFile.print(site), old = text.replace(",glass=whole", "").replace("glass=whole,", "");
        assertTrue(!old.equals(text), text);
        Site loaded = SiteFile.parse(old);
        new SiteEditor(loaded, catalog);
        assertEquals(site.get(LAMP), loaded.get(LAMP));
        assertEquals(text, SiteFile.print(loaded));
    }

    @Test
    void smallEditsChangeFewLinesOfTheFile() throws IOException {
        Site loaded = SiteFile.parse(SiteFile.print(site));
        List<String> before = SiteFile.print(loaded).lines().toList();
        new SiteEditor(loaded, catalog).set(new BlockKey(3, 1, 5), BlockRef.parse("steel_plate"));
        List<String> after = SiteFile.print(loaded).lines().toList();
        // One row, one new palette line, and the comma on the line before it.
        assertEquals(before.size() + 1, after.size());
        assertEquals(3, after.stream().filter(line -> !before.contains(line)).count());
    }

    @Test
    void damagedFilesAreRefused() {
        assertThrows(IOException.class, () -> SiteFile.parse("{}"));
        assertThrows(IOException.class, () -> SiteFile.parse("not json"));
        assertThrows(IOException.class, () -> SiteFile.parse(SiteFile.print(site).replaceFirst("ccccccccc", "cccccccc")));
    }

    @Test
    void manyBlockStatesStillFitTheFile() throws IOException {
        List<BlockRef> all = catalog.blocks().stream().flatMap(b -> b.states().keySet().stream()).toList();
        Site wide = new Site(new BlockKey(100, 1, (all.size() + 40) / 100 + 1));
        for (int i = 0; i < all.size(); i++) wide.put(new BlockKey(i % 100, 0, i / 100), all.get(i));
        // Blocks the mod no longer has are kept too.
        for (int i = 0; i < 40; i++) wide.put(new BlockKey((all.size() + i) % 100, 0, (all.size() + i) / 100), BlockRef.parse("gone_" + i));
        Site loaded = SiteFile.parse(SiteFile.print(wide));
        Area.of(wide.size()).each(at -> assertEquals(wide.get(at), loaded.get(at)));
    }

    @Test
    void undoAndRedoRestoreEverything() {
        List<Object> before = contents();
        editor.set(GENERATOR, BlockRef.AIR);
        assertTrue(site.wires().isEmpty(), "Removing a block removes its wires");
        editor.resize(new BlockKey(12, 6, 12));
        List<Object> after = contents();
        assertNotNull(editor.undo());
        assertNotNull(editor.undo());
        assertEquals(before, contents());
        editor.redo();
        editor.redo();
        assertEquals(after, contents());
        assertNull(editor.redo());
    }

    @Test
    void failedEditsChangeNothing() {
        int revision = editor.revision();
        String before = SiteFile.print(site);
        assertThrows(IllegalArgumentException.class, () -> editor.set(new BlockKey(20, 0, 0), BlockRef.AIR));
        assertThrows(IllegalArgumentException.class, () -> editor.set(GENERATOR, BlockRef.parse("lamp[facing=up]")));
        assertThrows(IllegalArgumentException.class, () -> editor.copy(Area.between(new BlockKey(0, 0, 0), new BlockKey(8, 5, 8)), new BlockKey(15, 0, 0), 0, false));
        assertThrows(IllegalArgumentException.class, () -> editor.connect(new PortKey(GENERATOR, "power"), new PortKey(LAMP, "data"), null, List.of()));
        assertEquals(before, SiteFile.print(site));
        assertEquals(revision, editor.revision());
    }

    @Test
    void wiresMoveOutOfTheWay() {
        List<Cell> before = site.wires().getFirst().path();
        BlockKey middle = subvoid.api.Wire.cells(before).get(subvoid.api.Wire.cells(before).size() / 2).block();
        editor.set(middle, BlockRef.parse("steel_plate"));
        assertNotEquals(before, site.wires().getFirst().path());
        assertNull(new SiteSpace(site, catalog, List.of()).fault(site.wires().getFirst()));
    }

    @Test
    void turnedAndMirroredCopiesStillWork() {
        reachable();
        for (int turn = 0; turn < 4; turn++) for (boolean mirror : new boolean[] {false, true}) {
            editor.copy(Area.between(new BlockKey(0, 0, 0), new BlockKey(8, 5, 8)), new BlockKey(10, 0, 10), turn, mirror);
            assertEquals(2, site.wires().size());
            assertEquals(List.of(), problems(), "Turned " + turn + ", mirrored " + mirror);
            Circuit circuit = new Circuit(site, catalog);
            long lamps = java.util.stream.IntStream.range(0, 20 * 20 * 6).mapToObj(i -> new BlockKey(i % 20, i / 400, i / 20 % 20))
                    .filter(at -> site.get(at) != null && site.get(at).id().endsWith("lamp") && circuit.running(at)).count();
            assertEquals(2, lamps);
            editor.undo();
        }
    }

    @Test
    void checkFindsMistakes() {
        assertEquals(1, problems().size());
        assertTrue(problems().getFirst().startsWith("Nobody can walk into the space"));
        reachable();
        assertEquals(List.of(), problems());
        editor.set(GENERATOR, BlockRef.parse("generator[facing=south]"));
        assertEquals(List.of("The generator at 1 1 1 starts off, so what it feeds does too"), problems());
        editor.cut(LAMP, null);
        assertTrue(problems().contains("Nothing powers the lamp at 6 3 1"));
        site.put(new BlockKey(4, 1, 4), BlockRef.parse("missing"));
        assertTrue(problems().contains("The mod has no block subvoid:missing"));
        assertThrows(IllegalArgumentException.class, () -> StructureFile.write(site, catalog, new ByteArrayOutputStream()));
    }

    @Test
    void gearsPassTurningOn() {
        BlockKey motor = new BlockKey(4, 1, 4), shaft = new BlockKey(4, 1, 5), beside = new BlockKey(5, 1, 5), fan = new BlockKey(5, 1, 6);
        editor.set(motor, BlockRef.parse("motor[facing=south]"));
        editor.connect(new PortKey(GENERATOR, "power"), new PortKey(motor, "power"), "red_wire", List.of());
        for (BlockKey at : List.of(shaft, beside)) editor.set(at, BlockRef.parse("shaft[axis=z]"));
        editor.set(fan, BlockRef.parse("fan[facing=south]"));
        assertFalse(new Circuit(site, catalog).running(fan));
        editor.configure(shaft, "gear", "basic_small_cogwheel");
        editor.configure(beside, "gear", "basic_small_cogwheel");
        assertTrue(new Circuit(site, catalog).running(fan));
        editor.configure(beside, "gear", "basic_large_cogwheel");
        assertFalse(new Circuit(site, catalog).running(fan));
        assertTrue(problems().contains("The cogwheels at 4 1 5 and 5 1 5 are too big to sit so close"));
        editor.configure(beside, "gear", "wooden_large");
        assertTrue(problems().contains("The gears at 5 1 5 are left out. There is no gear called wooden_large"));
        // A small one at a diagonal fits a large one.
        BlockKey above = new BlockKey(3, 2, 5), end = new BlockKey(3, 2, 6);
        editor.set(above, BlockRef.parse("shaft[axis=z]"));
        editor.set(end, BlockRef.parse("fan[facing=south]"));
        editor.configure(above, "gear", "basic_large_cogwheel");
        assertTrue(new Circuit(site, catalog).running(end));
    }

    @Test
    void chainsPassTurningOn() {
        BlockKey motor = new BlockKey(4, 1, 4), shaft = new BlockKey(4, 1, 5), far = new BlockKey(7, 3, 5), fan = new BlockKey(7, 3, 6);
        editor.set(motor, BlockRef.parse("motor[facing=south]"));
        editor.connect(new PortKey(GENERATOR, "power"), new PortKey(motor, "power"), "red_wire", List.of());
        for (BlockKey at : List.of(shaft, far)) editor.set(at, BlockRef.parse("shaft[axis=z]"));
        editor.set(fan, BlockRef.parse("fan[facing=south]"));
        editor.configure(shaft, "chain", "3 2 0");
        assertFalse(new Circuit(site, catalog).running(fan));
        assertTrue(problems().contains("The chain at 4 1 5 is left out. There is no cogwheel at 4 1 5"));
        editor.configure(shaft, "gear", "basic_small_cogwheel");
        editor.configure(far, "gear", "basic_large_cogwheel");
        assertTrue(new Circuit(site, catalog).running(fan));
        editor.copy(Area.between(shaft, far), new BlockKey(12, 1, 12), 1, false);
        assertTrue(site.settings.values().stream().anyMatch(settings -> "0 2 3".equals(settings.get("chain"))));
        editor.configure(shaft, "chain", "3 1 0");
        assertFalse(new Circuit(site, catalog).running(fan));
        assertTrue(problems().contains("The chain at 4 1 5 is left out. There is no cogwheel at 7 2 5"));
        // Into a gearbox, over a second chain inside it, and out at the front.
        editor.set(far, BlockRef.parse("gear_case[facing=south]"));
        editor.configure(far, "gears", "1b:basic_large 1f:basic_medium 5f:basic_medium");
        editor.configure(shaft, "chain", "3 2 0 1b");
        assertFalse(new Circuit(site, catalog).running(fan));
        editor.configure(far, "chain", "1f 0 0 0 5f");
        assertTrue(new Circuit(site, catalog).running(fan));
        editor.configure(far, "chain", "1f 0 0 0 5f; 1f 0 0 0 5f");
        assertTrue(problems().contains("The chain at 7 3 5 is left out. A wheel at 7 3 5 already has a chain"));
    }

    @Test
    void gearsInAGearboxPassTurningOn() {
        BlockKey motor = new BlockKey(4, 1, 4), box = new BlockKey(4, 1, 5), corner = new BlockKey(4, 1, 6), fan = new BlockKey(5, 1, 6);
        editor.set(motor, BlockRef.parse("motor[facing=south]"));
        editor.connect(new PortKey(GENERATOR, "power"), new PortKey(motor, "power"), "red_wire", List.of());
        editor.set(box, BlockRef.parse("gear_case[facing=south]"));
        editor.set(corner, BlockRef.parse("corner_gearbox[face=floor]"));
        editor.set(fan, BlockRef.parse("fan[facing=east]"));
        assertFalse(new Circuit(site, catalog).running(fan));
        editor.configure(box, "gears", "5b:basic_small 2b:basic_large 2f:basic_small 5f:basic_large");
        // Open at the top and seen from there, with the north below: its left is the east.
        editor.configure(corner, "gears", "%s:basic_large left:basic_large".formatted(catalog.state(site.get(corner)).ports().stream().filter(port -> port.side() == Side.NORTH).findFirst().orElseThrow().name()));
        assertTrue(new Circuit(site, catalog).running(fan));
        editor.configure(corner, "gears", "left:basic_small right:basic_large");
        assertFalse(new Circuit(site, catalog).running(fan));
        assertTrue(problems().stream().anyMatch(problem -> problem.startsWith("The gears at 4 1 6 are left out")));
    }

    @Test
    void switchesAndShaftsDecideWhatRuns() {
        BlockKey motor = new BlockKey(4, 1, 4), button = new BlockKey(3, 3, 1);
        editor.set(motor, BlockRef.parse("motor[facing=south]"));
        editor.set(new BlockKey(4, 1, 5), BlockRef.parse("shaft[axis=z]"));
        editor.set(new BlockKey(4, 1, 6), BlockRef.parse("fan[facing=south]"));
        assertFalse(new Circuit(site, catalog).running(new BlockKey(4, 1, 6)));
        editor.connect(new PortKey(GENERATOR, "power"), new PortKey(motor, "power"), "yellow_wire", List.of());
        assertTrue(new Circuit(site, catalog).running(new BlockKey(4, 1, 6)));
        editor.set(button, BlockRef.parse("switch[facing=south]"));
        editor.connect(new PortKey(button, "data"), new PortKey(LAMP, "data"), null, List.of());
        assertFalse(new Circuit(site, catalog).running(LAMP));
        assertTrue(new Circuit(site, catalog).running(motor));
    }

    @Test
    void structureFileIsTheSameEveryTime() throws IOException {
        ByteArrayOutputStream one = new ByteArrayOutputStream(), two = new ByteArrayOutputStream();
        StructureFile.write(site, catalog, one);
        StructureFile.write(SiteFile.parse(SiteFile.print(site)), catalog, two);
        assertArrayEquals(one.toByteArray(), two.toByteArray());
        byte[] tags = new GZIPInputStream(new ByteArrayInputStream(one.toByteArray())).readAllBytes();
        assertEquals(10, tags[0]);
    }
}
