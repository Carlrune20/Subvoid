package subvoid.api;

/**
 * A connection point on a block face.
 *
 * <p>{@code u} and {@code v} place it on the face in cells, 0 to 7. On the top and bottom they are x and z. On the north and
 * south they are x and y. On the west and east they are z and y.
 *
 * @param grade voltage class for power ports, 0 for the other buses. Only ports of equal grade connect.
 */
public record Port(String name, Bus bus, Flow flow, Side side, int u, int v, int grade) {
    private static final int LAST = Cell.PER_BLOCK - 1;

    public Port {
        if (u < 0 || u > LAST || v < 0 || v > LAST) throw new IllegalArgumentException("Port " + name + " is off its face");
    }

    public boolean fits(Port other) { return bus == other.bus && grade == other.grade; }

    /** The cell in front of this port, where a wire ends. */
    public Cell cell(BlockKey block) {
        Cell local = local();
        return new Cell(block.x() * Cell.PER_BLOCK + local.x(), block.y() * Cell.PER_BLOCK + local.y(), block.z() * Cell.PER_BLOCK + local.z());
    }

    /** This port after its block turns from facing north to facing another horizontal side. */
    public Port turned(Side facing) {
        int quarters = switch (facing) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> throw new IllegalArgumentException("Blocks only turn to horizontal sides");
        };
        Cell at = local();
        Side to = side;
        for (int i = 0; i < quarters; i++) {
            at = new Cell(LAST - at.z(), at.y(), at.x());
            to = switch (to) {
                case NORTH -> Side.EAST;
                case EAST -> Side.SOUTH;
                case SOUTH -> Side.WEST;
                case WEST -> Side.NORTH;
                default -> to;
            };
        }
        return new Port(name, bus, flow, to, to.dx == 0 ? at.x() : at.z(), to.dy == 0 ? at.y() : at.z(), grade);
    }

    private Cell local() {
        int out = side.dx + side.dy + side.dz > 0 ? Cell.PER_BLOCK : -1;
        if (side.dx != 0) return new Cell(out, v, u);
        return side.dy != 0 ? new Cell(u, out, v) : new Cell(u, v, out);
    }
}
