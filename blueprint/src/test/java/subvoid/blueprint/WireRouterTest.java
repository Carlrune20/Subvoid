package subvoid.blueprint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Cell;
import subvoid.api.PortKey;
import subvoid.api.Span;
import subvoid.api.Wire;

class WireRouterTest {
    /** A closed room with 8x4x8 blocks of air, and optional extra blocks. */
    private static final class Room implements WireRouter.Space {
        final Set<BlockKey> blocks = new HashSet<>();
        final Set<Cell> wires = new HashSet<>();

        @Override
        public boolean solid(Cell c) {
            BlockKey b = c.block();
            return b.x() < 0 || b.x() > 7 || b.y() < 0 || b.y() > 3 || b.z() < 0 || b.z() > 7 || blocks.contains(b);
        }

        @Override
        public boolean taken(Cell c) { return wires.contains(c); }
    }

    private final Room room = new Room();

    @Test
    void followsTheCornerBetweenWallAndFloor() {
        List<Cell> path = route(new Cell(0, 4, 4), new Cell(63, 4, 4));
        assertTrue(cells(path).stream().filter(c -> c.y() == 0 && c.z() == 0 || c.x() == 0 || c.x() == 63).count() > 60, path::toString);
    }

    @Test
    void neverFloatsOrEntersBlocks() {
        for (int x = 2; x < 6; x++) for (int y = 0; y < 3; y++) room.blocks.add(new BlockKey(x, y, 3));
        List<Cell> path = route(new Cell(32, 4, 23), new Cell(32, 4, 32));
        for (Cell c : cells(path)) assertTrue(WireRouter.supported(room, c), () -> c + " in " + path);
    }

    @Test
    void climbsOverAWallWhenThereIsNoOtherWay() {
        for (int x = 0; x < 8; x++) for (int y = 0; y < 3; y++) room.blocks.add(new BlockKey(x, y, 3));
        List<Cell> path = route(new Cell(32, 0, 23), new Cell(32, 0, 32));
        assertTrue(cells(path).stream().anyMatch(c -> c.y() == 24), path::toString);
    }

    @Test
    void runsBesideAnotherWireInsteadOfThroughIt() {
        List<Cell> first = route(new Cell(8, 0, 0), new Cell(55, 0, 0));
        assertEquals(2, first.size());
        room.wires.addAll(cells(first));
        List<Cell> second = route(new Cell(8, 1, 0), new Cell(55, 1, 0));
        assertTrue(cells(second).stream().noneMatch(room.wires::contains), second::toString);
    }

    @Test
    void passesThroughEveryStop() {
        Cell stop = new Cell(20, 31, 20);
        List<Cell> path = WireRouter.route(room, List.of(new Cell(0, 0, 9), stop, new Cell(63, 0, 9)), 400).orElseThrow();
        assertTrue(cells(path).contains(stop));
    }

    @Test
    void givesUpWhenBlockedOrTooFar() {
        for (int x = 0; x < 8; x++) for (int y = 0; y < 4; y++) room.blocks.add(new BlockKey(x, y, 3));
        assertFalse(WireRouter.route(room, List.of(new Cell(0, 0, 0), new Cell(0, 0, 40)), 400).isPresent());
        assertFalse(WireRouter.route(room, List.of(new Cell(0, 0, 0), new Cell(63, 0, 0)), 30).isPresent());
    }

    @Test
    void mendsAroundANewBlock() {
        List<Cell> old = cells(route(new Cell(0, 0, 4), new Cell(63, 0, 4)));
        assertEquals(old, cells(WireRouter.mend(room, old).orElseThrow()));
        room.blocks.add(old.get(old.size() / 2).block());
        List<Cell> mended = cells(WireRouter.mend(room, old).orElseThrow());
        assertEquals(old.getFirst(), mended.getFirst());
        assertEquals(old.getLast(), mended.getLast());
        assertEquals(mended.size(), new HashSet<>(mended).size());
        for (Cell c : mended) assertTrue(WireRouter.supported(room, c), () -> c + " in " + mended);
    }

    @Test
    void cannotMendABuriedEnd() {
        List<Cell> old = cells(route(new Cell(0, 0, 4), new Cell(63, 0, 4)));
        room.blocks.add(new BlockKey(0, 0, 0));
        assertFalse(WireRouter.mend(room, old).isPresent());
    }

    @Test
    void hangsAsLooseAsThereIsRoomFor() {
        Cell from = new Cell(0, 16, 20), to = new Cell(63, 20, 44);
        WireRouter.Way way = hung(from, to);
        assertEquals(List.of(Span.loose(from, to)), way.spans());
        List<Cell> cells = cells(way.corners());
        assertTrue(cells.stream().mapToInt(Cell::y).min().orElseThrow() < 15, cells::toString);
        assertEquals(cells.size(), new HashSet<>(cells).size());
        for (boolean sound : WireRouter.sound(room, cells, way.spans())) assertTrue(sound);

        room.blocks.add(new BlockKey(3, 1, 3));
        room.blocks.add(new BlockKey(4, 1, 4));
        assertTrue(hung(from, to).spans().getFirst().sag() < way.spans().getFirst().sag());
        room.blocks.add(new BlockKey(4, 2, 4));
        room.blocks.add(new BlockKey(3, 2, 3));
        assertTrue(WireRouter.lay(room, from, List.of(new WireRouter.Stop(to, true)), 400, 10_000).isEmpty());
        assertTrue(WireRouter.hang(room, new Cell(0, 0, 0), new Cell(Span.REACH + 1, 0, 0)).isEmpty());
    }

    @Test
    void hangsWhereNoSurfaceLeads() {
        WireRouter.Way way = WireRouter.lay(room, new Cell(0, 16, 32), List.of(new WireRouter.Stop(new Cell(63, 16, 32), false)), 100, 10_000).orElseThrow();
        assertEquals(1, way.spans().size());
        assertEquals(List.of(), WireRouter.lay(room, new Cell(0, 16, 32), List.of(new WireRouter.Stop(new Cell(63, 16, 32), false)), 400, 200_000).orElseThrow().spans());
    }

    @Test
    void mendsWhatHangsFromOneEndToTheOther() {
        // Along a wall, through the air to a post, on to the other wall, and down.
        room.blocks.add(new BlockKey(4, 0, 4));
        room.blocks.add(new BlockKey(4, 1, 4));
        Cell post = new Cell(36, 16, 36);
        WireRouter.Way way = WireRouter.lay(room, new Cell(0, 30, 36), List.of(new WireRouter.Stop(new Cell(0, 20, 36), false), new WireRouter.Stop(post, true), new WireRouter.Stop(new Cell(63, 20, 36), true),
                new WireRouter.Stop(new Cell(63, 2, 36), false)), 400, 10_000).orElseThrow();
        assertEquals(2, way.spans().size());
        assertEquals(way, WireRouter.mend(room, cells(way.corners()), way.spans()).orElseThrow());

        // Without the post it hangs from wall to wall.
        room.blocks.remove(new BlockKey(4, 1, 4));
        WireRouter.Way mended = WireRouter.mend(room, cells(way.corners()), way.spans()).orElseThrow();
        assertEquals(List.of(Span.loose(new Cell(0, 20, 36), new Cell(63, 20, 36))), mended.spans());
        assertEquals(new Cell(63, 2, 36), mended.corners().getLast());
        // A wall in between leaves the way along surfaces.
        for (int y = 0; y < 4; y++) for (int z = 1; z < 8; z++) room.blocks.add(new BlockKey(4, y, z));
        assertEquals(List.of(), WireRouter.mend(room, cells(way.corners()), way.spans()).orElseThrow().spans());
    }

    private WireRouter.Way hung(Cell from, Cell to) { return WireRouter.lay(room, from, List.of(new WireRouter.Stop(to, true)), 400, 10_000).orElseThrow(); }

    private List<Cell> route(Cell from, Cell to) { return WireRouter.route(room, List.of(from, to), 400).orElseThrow(); }

    private static List<Cell> cells(List<Cell> corners) {
        PortKey end = new PortKey(new BlockKey(0, 0, 0), "p");
        return new Wire(UUID.randomUUID(), "wire", Bus.POWER, end, end, 1, corners).cells();
    }
}
