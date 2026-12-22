package subvoid.blueprint;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import subvoid.api.BlockKey;
import subvoid.api.Cell;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.Wire;

/** Routes and checks wires inside a site. They stay out of positions the site leaves alone, since terrain may be there. */
public final class SiteSpace implements WireRouter.Space {
    private final Site site;
    private final Catalog catalog;
    private final Set<Cell> taken = new HashSet<>();

    /** @param others wires to avoid */
    public SiteSpace(Site site, Catalog catalog, List<SiteWire> others) {
        this.site = site;
        this.catalog = catalog;
        for (SiteWire wire : others) taken.addAll(Wire.cells(wire.path()));
    }

    @Override
    public boolean solid(Cell cell) {
        BlockRef block = site.get(cell.block());
        Catalog.State state = block == null ? null : catalog.state(block);
        return state != null && state.solid(middle(cell.x()), middle(cell.y()), middle(cell.z()));
    }

    @Override
    public boolean taken(Cell cell) { return taken.contains(cell); }

    @Override
    public boolean closed(Cell cell) { return site.get(cell.block()) == null; }

    /** The port with this name, or null. */
    public Port port(PortKey key) {
        BlockRef block = site.get(key.block());
        Catalog.State state = block == null ? null : catalog.state(block);
        return state == null ? null : state.port(key.port());
    }

    /** Finds a path between two ports by way of the stops. */
    public Optional<List<Cell>> route(PortKey a, PortKey b, List<Cell> stops) {
        List<Cell> path = new java.util.ArrayList<>(List.of(port(a).cell(a.block())));
        path.addAll(stops);
        path.add(port(b).cell(b.block()));
        return WireRouter.route(this, path, WireRouter.MAX_LENGTH);
    }

    /** What is wrong with a wire, or null if the game would accept it. */
    public String fault(SiteWire wire) {
        Port a = port(wire.a()), b = port(wire.b());
        if (a == null || b == null) return "ends at a port that does not exist";
        Catalog.WireType type = catalog.wire(wire.type());
        if (type == null) return "is of an unknown type, " + wire.type();
        if (!a.fits(b) || type.bus() != a.bus()) return "joins ports that do not fit together";
        List<Cell> cells = Wire.cells(wire.path());
        if (!cells.getFirst().equals(a.cell(wire.a().block())) || !cells.getLast().equals(b.cell(wire.b().block()))) return "does not reach its ports";
        if (cells.size() - 1 > WireRouter.MAX_LENGTH) return "is longer than " + WireRouter.MAX_LENGTH / Cell.PER_BLOCK + " blocks";
        for (Cell cell : cells) {
            BlockKey at = cell.block();
            if (solid(cell)) return "is blocked at " + at.x() + " " + at.y() + " " + at.z();
            if (!WireRouter.supported(this, cell)) return "has nothing to hold it at " + at.x() + " " + at.y() + " " + at.z();
        }
        return null;
    }

    private static double middle(int cell) { return (Math.floorMod(cell, Cell.PER_BLOCK) + 0.5) / Cell.PER_BLOCK; }
}
