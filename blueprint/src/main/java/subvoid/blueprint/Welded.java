package subvoid.blueprint;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import subvoid.api.BlockKey;

/**
 * Blocks that move as one. A weld covers a box, and holds every block in a box together. Boxes that share a block hold on to
 * each other.
 *
 * @param blocks what moves. Empty if the first block has no weld
 * @param welds the boxes that hold it together
 */
public record Welded(Set<BlockKey> blocks, Set<Area> welds) {
    public static final int MAX_BLOCKS = 512, MAX_EDGE = 16;

    /**
     * Collects what is welded to a block. It stops soon after {@link #MAX_BLOCKS}, so a larger result is not complete.
     *
     * @param weldsAt the boxes that cover a position
     * @param block whether there is a block at a position
     */
    public static Welded to(BlockKey first, Function<BlockKey, ? extends Collection<Area>> weldsAt, Predicate<BlockKey> block) {
        Set<BlockKey> blocks = new LinkedHashSet<>();
        Set<Area> welds = new LinkedHashSet<>();
        if (!block.test(first)) return new Welded(blocks, welds);
        Deque<BlockKey> open = new ArrayDeque<>(List.of(first));
        while (!open.isEmpty() && blocks.size() <= MAX_BLOCKS)
            for (Area area : weldsAt.apply(open.poll()))
                if (welds.add(area)) area.each(at -> { if (block.test(at) && blocks.add(at)) open.add(at); });
        return new Welded(blocks, welds);
    }

    /** Refuses boxes that are too large to be meant. */
    public static void check(Area area) {
        BlockKey size = area.size();
        if (Math.max(size.x(), Math.max(size.y(), size.z())) > MAX_EDGE) throw new IllegalArgumentException("A weld covers at most " + MAX_EDGE + " blocks along each edge");
    }
}
