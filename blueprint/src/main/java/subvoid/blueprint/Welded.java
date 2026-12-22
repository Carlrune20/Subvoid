/*
 * Adapted from SuperGlueSelectionHelper and Contraption in Create, https://github.com/Creators-of-Create/Create
 * at commit c09e7a396d1a979ccd8637fd85551fa54132c33a, src/main/java/com/simibubi/create/content/contraptions
 * Copyright (c) The Create Team / The Creators of Create. MIT licence, see licenses/Create.md.
 */
package subvoid.blueprint;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import subvoid.api.BlockKey;
import subvoid.api.Side;

/**
 * Blocks that move as one. A weld covers a box, and joins every two blocks in it that touch. What hangs on a welded block comes along.
 *
 * @param blocks what moves
 * @param welds the boxes that hold it together
 */
public record Welded(Set<BlockKey> blocks, Set<Area> welds) {
    public static final int MAX_BLOCKS = 512;
    /** The two corners of a weld are closer to each other than this. */
    public static final int REACH = 24;

    /** The world or site that the welds are in. */
    public interface Blocks {
        /** Whether something here can be carried, unlike air or water. */
        boolean movable(BlockKey at);

        /** The side that a lamp, a button or the like hangs on, or null for a block that stands by itself. */
        Side hangsOn(BlockKey at);

        /** The boxes that cover a position. */
        Collection<Area> welds(BlockKey at);

        /** Whether the block can be welded on this side. Something that hangs on another block holds only there. */
        default boolean holds(BlockKey at, Side side) {
            Side support = hangsOn(at);
            return support == null ? movable(at) : support == side;
        }
    }

    /** Collects what moves together with a block. It stops soon after {@link #MAX_BLOCKS}, so a larger result is not complete. */
    public static Welded to(BlockKey first, Blocks world) {
        Set<BlockKey> blocks = new LinkedHashSet<>();
        Set<Area> welds = new LinkedHashSet<>();
        if (!world.movable(first)) return new Welded(blocks, welds);
        blocks.add(first);
        Deque<BlockKey> open = new ArrayDeque<>(blocks);
        while (!open.isEmpty() && blocks.size() <= MAX_BLOCKS) {
            BlockKey at = open.poll();
            Collection<Area> here = world.welds(at);
            for (Side side : Side.values()) {
                BlockKey next = at.next(side);
                if (!world.movable(next)) continue;
                List<Area> joins = here.stream().filter(area -> area.contains(next)).toList();
                welds.addAll(joins);
                if ((!joins.isEmpty() || world.hangsOn(next) == side.opposite()) && blocks.add(next)) open.add(next);
            }
        }
        return new Welded(blocks, welds);
    }

    /** The blocks that a new weld between two corners would join, starting from the first. Existing welds count too. */
    public static Set<BlockKey> joined(BlockKey first, BlockKey last, Blocks world) {
        Area box = Area.between(first, last);
        Set<BlockKey> blocks = new LinkedHashSet<>(List.of(first));
        Deque<BlockKey> open = new ArrayDeque<>(blocks);
        while (!open.isEmpty()) {
            BlockKey at = open.poll();
            Collection<Area> here = world.welds(at);
            for (Side side : Side.values()) {
                BlockKey next = at.next(side);
                if (!box.contains(next) && here.stream().noneMatch(area -> area.contains(next))) continue;
                if (world.movable(next) && world.holds(at, side) && world.holds(next, side.opposite()) && blocks.add(next)) open.add(next);
            }
        }
        return blocks;
    }

    /** The welds that travel with the blocks. Each one shrinks to the blocks that it holds. */
    public List<Area> trimmed() {
        return welds.stream().map(weld -> blocks.stream().filter(weld::contains).map(at -> new Area(at, at))
                .reduce((a, b) -> new Area(Area.between(a.min(), b.min()).min(), Area.between(a.max(), b.max()).max())).orElse(null))
                .filter(Objects::nonNull).filter(area -> !area.min().equals(area.max())).distinct().toList();
    }

    public static boolean inReach(BlockKey first, BlockKey last) {
        BlockKey way = last.minus(first);
        return way.x() * way.x() + way.y() * way.y() + way.z() * way.z() < REACH * REACH;
    }

    /** Refuses boxes that are too large to be meant. */
    public static void check(Area area) {
        if (!inReach(area.min(), area.max())) throw new IllegalArgumentException("The corners of a weld must be less than " + REACH + " blocks apart");
    }
}
