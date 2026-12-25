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

    private List<Cell> route(Cell from, Cell to) { return WireRouter.route(room, List.of(from, to), 400).orElseThrow(); }

    private static List<Cell> cells(List<Cell> corners) {
        PortKey end = new PortKey(new BlockKey(0, 0, 0), "p");
        return new Wire(UUID.randomUUID(), "wire", Bus.POWER, end, end, 1, corners).cells();
    }
}
