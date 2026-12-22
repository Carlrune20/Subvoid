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
        NODE
    }
}
