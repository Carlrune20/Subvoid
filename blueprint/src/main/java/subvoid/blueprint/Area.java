package subvoid.blueprint;

import java.util.function.Consumer;
import subvoid.api.BlockKey;

/** A box of blocks. Both corners are inside it. */
public record Area(BlockKey min, BlockKey max) {
    public static Area between(BlockKey a, BlockKey b) {
        return new Area(new BlockKey(Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.min(a.z(), b.z())),
                new BlockKey(Math.max(a.x(), b.x()), Math.max(a.y(), b.y()), Math.max(a.z(), b.z())));
    }

    /** Everything inside a site of this size. */
    public static Area of(BlockKey size) { return new Area(new BlockKey(0, 0, 0), new BlockKey(size.x() - 1, size.y() - 1, size.z() - 1)); }

    public BlockKey size() { return new BlockKey(max.x() - min.x() + 1, max.y() - min.y() + 1, max.z() - min.z() + 1); }

    public boolean contains(BlockKey at) {
        return at.x() >= min.x() && at.x() <= max.x() && at.y() >= min.y() && at.y() <= max.y() && at.z() >= min.z() && at.z() <= max.z();
    }

    /** Whether a block is part of the outer layer. */
    public boolean shell(BlockKey at) {
        return at.x() == min.x() || at.x() == max.x() || at.y() == min.y() || at.y() == max.y() || at.z() == min.z() || at.z() == max.z();
    }

    public void each(Consumer<BlockKey> action) {
        for (int y = min.y(); y <= max.y(); y++)
            for (int z = min.z(); z <= max.z(); z++)
                for (int x = min.x(); x <= max.x(); x++) action.accept(new BlockKey(x, y, z));
    }
}
