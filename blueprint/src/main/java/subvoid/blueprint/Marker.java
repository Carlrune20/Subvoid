package subvoid.blueprint;

import subvoid.api.BlockKey;

/** A named place that the game fills in later. */
public record Marker(Kind kind, String name, BlockKey at) {
    public enum Kind {
        /** Where a container of loot goes. */
        LOOT,
        /** Where a creature or soldier appears. */
        SPAWN,
        /** Where a network node sits. Its name is part of the node's identity, so renaming one makes a new node. */
        NODE,
        /** A machine that gets a wire from the next piece of a building. {@code power} is for its power port and {@code data} for its data port. Any other name is a side
         * of the piece, and a gap in the wall there that the wires go through. */
        LINK
    }
}
