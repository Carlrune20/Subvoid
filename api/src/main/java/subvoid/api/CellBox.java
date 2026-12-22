package subvoid.api;

/** A box of cells. The minimum is inside the box and the maximum is just outside it. */
public record CellBox(int x0, int y0, int z0, int x1, int y1, int z1) {
    public static CellBox between(Cell a, Cell b) {
        return new CellBox(Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.min(a.z(), b.z()),
                Math.max(a.x(), b.x()) + 1, Math.max(a.y(), b.y()) + 1, Math.max(a.z(), b.z()) + 1);
    }

    public boolean isEmpty() { return x0 >= x1 || y0 >= y1 || z0 >= z1; }

    /** The part of this box inside another one. It may be empty. */
    public CellBox clip(CellBox to) {
        return new CellBox(Math.max(x0, to.x0), Math.max(y0, to.y0), Math.max(z0, to.z0),
                Math.min(x1, to.x1), Math.min(y1, to.y1), Math.min(z1, to.z1));
    }

    public CellBox grow(int cells) {
        return new CellBox(x0 - cells, y0 - cells, z0 - cells, x1 + cells, y1 + cells, z1 + cells);
    }
}
