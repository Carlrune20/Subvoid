package subvoid.blueprint;

import java.util.List;
import subvoid.api.Cell;
import subvoid.api.PortKey;

/**
 * A wire in a site.
 *
 * @param stops places the wire was told to pass through
 * @param path its first cell, every turn, and its last cell
 */
public record SiteWire(String type, PortKey a, PortKey b, List<Cell> stops, List<Cell> path) {
    public SiteWire {
        stops = List.copyOf(stops);
        path = List.copyOf(path);
    }

    public boolean joins(PortKey one, PortKey other) { return a.equals(one) && b.equals(other) || a.equals(other) && b.equals(one); }
}
