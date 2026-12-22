package subvoid.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GeometryTest {
    @Test
    void cellsBelowZeroBelongToTheRightBlock() {
        assertEquals(new BlockKey(-1, 0, -2), new Cell(-1, 7, -9).block());
    }

    @Test
    void portsSitJustOutsideTheirFace() {
        BlockKey block = new BlockKey(2, 0, -1);
        assertEquals(new Cell(19, 4, -9), port(Side.NORTH, 3, 4).cell(block));
        assertEquals(new Cell(24, 4, -5), port(Side.EAST, 3, 4).cell(block));
        assertEquals(new Cell(19, 8, -4), port(Side.UP, 3, 4).cell(block));
    }

    @Test
    void portsTurnWithTheirBlock() {
        Port north = port(Side.NORTH, 1, 5);
        assertEquals(port(Side.EAST, 1, 5), north.turned(Side.EAST));
        assertEquals(port(Side.SOUTH, 6, 5), north.turned(Side.SOUTH));
        assertEquals(port(Side.WEST, 6, 5), north.turned(Side.WEST));
        assertEquals(port(Side.UP, 6, 1), port(Side.UP, 1, 1).turned(Side.EAST));
    }

    @Test
    void portsTipOntoFloorsAndCeilings() {
        // Under a panel on the south wall, next to the wall.
        Port wall = port(Side.DOWN, 3, 7);
        // On the ceiling the panel looks down, and the wall is now above it.
        assertEquals(port(Side.SOUTH, 3, 7), wall.tipped(1));
        assertEquals(port(Side.NORTH, 3, 0), wall.tipped(3));
        assertEquals(wall, wall.tipped(3).tipped(1));
    }

    @Test
    void wireBoxesCoverEachCellOnce() {
        Wire wire = wire(new Cell(0, 0, 0), new Cell(5, 0, 0), new Cell(5, -3, 0), new Cell(5, -3, 9));
        int volume = wire.boxes().stream().mapToInt(b -> (b.x1() - b.x0()) * (b.y1() - b.y0()) * (b.z1() - b.z0())).sum();
        assertEquals(18, wire.cells().size());
        assertEquals(18, new HashSet<>(wire.cells()).size());
        assertEquals(18, volume);
        assertEquals(wire.corners(), Wire.corners(wire.cells()));
    }

    @Test
    void wiresCannotRunDiagonally() {
        assertThrows(IllegalArgumentException.class, () -> wire(new Cell(0, 0, 0), new Cell(1, 1, 0)));
    }

    private static Port port(Side side, int u, int v) { return new Port("p", Bus.POWER, Flow.BOTH, side, u, v, 1); }

    private static Wire wire(Cell... corners) {
        PortKey end = new PortKey(new BlockKey(0, 0, 0), "p");
        return new Wire(UUID.randomUUID(), "wire", Bus.POWER, end, end, 1, List.of(corners));
    }

    @Test
    void turnsAboutEveryAxis() {
        assertEquals(Side.EAST, Side.NORTH.about(Side.UP, 1));
        assertEquals(Side.WEST, Side.NORTH.about(Side.DOWN, 1));
        for (Side axis : Side.values()) {
            assertEquals(axis, axis.about(axis, 1));
            for (Side side : Side.values()) {
                assertEquals(side, side.about(axis, 1).about(axis, 3));
                assertEquals(side.about(axis, 3), side.about(axis.opposite(), 1));
                // A cell on one side of a block ends up on the side that this one turned to.
                Cell middle = new Cell(3, 4, 3), turned = middle.next(side).next(side).next(side).about(axis, 1), still = middle.about(axis, 1);
                Side to = side.about(axis, 1);
                assertEquals(still.next(to).next(to).next(to), turned);
            }
        }
    }
}
