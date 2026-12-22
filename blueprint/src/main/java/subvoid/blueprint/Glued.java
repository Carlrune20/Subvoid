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
 * Blocks that move as one. Glue covers boxes, and holds every block in a box together. Boxes that share a block hold on to
 * each other.
 *
 * @param blocks what moves. Empty if the first block has no glue
 * @param glue the boxes that hold it together
 */
public record Glued(Set<BlockKey> blocks, Set<Area> glue) {
    public static final int MAX_BLOCKS = 512, MAX_EDGE = 16;

    /**
     * Collects what is glued to a block. It stops soon after {@link #MAX_BLOCKS}, so a larger result is not complete.
     *
     * @param glueAt the boxes that cover a position
     * @param block whether there is a block at a position
     */
    public static Glued to(BlockKey first, Function<BlockKey, ? extends Collection<Area>> glueAt, Predicate<BlockKey> block) {
        Set<BlockKey> blocks = new LinkedHashSet<>();
        Set<Area> glue = new LinkedHashSet<>();
        if (!block.test(first)) return new Glued(blocks, glue);
        Deque<BlockKey> open = new ArrayDeque<>(List.of(first));
        while (!open.isEmpty() && blocks.size() <= MAX_BLOCKS)
            for (Area area : glueAt.apply(open.poll()))
                if (glue.add(area)) area.each(at -> { if (block.test(at) && blocks.add(at)) open.add(at); });
        return new Glued(blocks, glue);
    }

    /** Refuses boxes that are too large to be meant. */
    public static void check(Area area) {
        BlockKey size = area.size();
        if (Math.max(size.x(), Math.max(size.y(), size.z())) > MAX_EDGE) throw new IllegalArgumentException("Glue covers at most " + MAX_EDGE + " blocks along each edge");
    }
}
