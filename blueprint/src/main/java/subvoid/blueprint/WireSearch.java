package subvoid.blueprint;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import subvoid.api.Cell;
import subvoid.api.Side;

/**
 * Finds the cheapest way from one cell to another. A long wire looks at hundreds of thousands of places, so each of them is only a few numbers in arrays, and
 * a place is known by its number in the order in which the search came by.
 */
final class WireSearch {
    /** What it costs to go into a cell, or 0 if no wire can. */
    interface Price { int of(Cell cell); }

    /** Cells are counted from the start of the way. None that is further away than this fits into a number. */
    private static final int REACH = 511, BITS = 10;
    private static final int SIDES = 6, NO_SIDE = 6;
    private static final int NEVER = -1;

    /** Numbers by a key, in a table that is at most half full. */
    private static final class Table {
        private long[] keys = new long[1 << 12];
        private int[] values = new int[keys.length];
        private int size;

        Table() { Arrays.fill(keys, NEVER); }

        /** Where a key is, or where it goes. */
        private int slot(long key) {
            int slot = Long.hashCode(key * 0x9E3779B97F4A7C15L) & keys.length - 1;
            while (keys[slot] != NEVER && keys[slot] != key) slot = slot + 1 & keys.length - 1;
            return slot;
        }

        int get(long key) {
            int slot = slot(key);
            return keys[slot] == key ? values[slot] : NEVER;
        }

        void put(long key, int value) {
            if (2 * ++size > keys.length) {
                long[] old = keys;
                int[] had = values;
                keys = new long[2 * old.length];
                values = new int[keys.length];
                Arrays.fill(keys, NEVER);
                for (int i = 0; i < old.length; i++) if (old[i] != NEVER) {
                    int slot = slot(old[i]);
                    keys[slot] = old[i];
                    values[slot] = had[i];
                }
            }
            int slot = slot(key);
            keys[slot] = key;
            values[slot] = value;
        }
    }

    private final Cell from, to;
    private final int perCell, turn;
    private final Price price;
    private final Table places = new Table(), prices = new Table();
    /** For each place: where it is and how the way came there, what that cost, and the place before it. */
    private long[] keys = new long[1 << 12];
    private int[] costs = new int[keys.length], before = new int[keys.length];
    private int count;
    /** A heap of places to go on from. The best is first: that with the lowest estimate, and of those the one that got furthest. */
    private long[] ranks = new long[1 << 12];
    private int[] waiting = new int[ranks.length];
    private int open;

    /**
     * @param perCell the least that a cell costs
     * @param turn what a turn costs
     */
    WireSearch(Cell from, Cell to, int perCell, int turn, Price price) {
        this.from = from;
        this.to = to;
        this.perCell = perCell;
        this.turn = turn;
        this.price = price;
    }

    /** All cells on the way, or null if there is none or if the search gave up after looking at {@code effort} places. */
    List<Cell> run(int effort) {
        reach(key(from) * (SIDES + 1) + NO_SIDE, 0, NEVER, from);
        while (open > 0 && count < effort) {
            int cost = Integer.MAX_VALUE - (int) ranks[0], at = pop();
            if (cost > costs[at]) continue;
            Cell cell = cell(keys[at] / (SIDES + 1));
            if (cell.equals(to)) return way(at);
            int arrived = (int) (keys[at] % (SIDES + 1));
            for (int i = 0; i < SIDES; i++) {
                Side side = Side.of(i);
                if (arrived != NO_SIDE && Side.of(arrived) == side.opposite()) continue;
                Cell next = cell.next(side);
                if (Math.abs(next.x() - from.x()) > REACH || Math.abs(next.y() - from.y()) > REACH || Math.abs(next.z() - from.z()) > REACH) continue;
                long key = key(next);
                int step = next.equals(to) ? perCell : price(key, next);
                if (step > 0) reach(key * (SIDES + 1) + i, cost + step + (arrived == NO_SIDE || arrived == i ? 0 : turn), at, next);
            }
        }
        return null;
    }

    private int price(long key, Cell cell) {
        int known = prices.get(key);
        if (known == NEVER) prices.put(key, known = price.of(cell));
        return known;
    }

    private void reach(long key, int cost, int from, Cell cell) {
        int place = places.get(key);
        if (place != NEVER && costs[place] <= cost) return;
        if (place == NEVER) {
            if (count == keys.length) {
                keys = Arrays.copyOf(keys, 2 * count);
                costs = Arrays.copyOf(costs, 2 * count);
                before = Arrays.copyOf(before, 2 * count);
            }
            place = count++;
            keys[place] = key;
            places.put(key, place);
        }
        costs[place] = cost;
        before[place] = from;
        push((long) (cost + perCell * cell.distance(to)) << Integer.SIZE | Integer.MAX_VALUE - cost, place);
    }

    private List<Cell> way(int end) {
        List<Cell> way = new ArrayList<>();
        for (int at = end; at != NEVER; at = before[at]) way.add(cell(keys[at] / (SIDES + 1)));
        Collections.reverse(way);
        return way;
    }

    private long key(Cell cell) { return ((long) (cell.x() - from.x() + REACH) << BITS | cell.y() - from.y() + REACH) << BITS | cell.z() - from.z() + REACH; }

    private Cell cell(long key) {
        int mask = (1 << BITS) - 1;
        return new Cell((int) (key >> 2 * BITS) - REACH + from.x(), (int) (key >> BITS & mask) - REACH + from.y(), (int) (key & mask) - REACH + from.z());
    }

    private void push(long rank, int place) {
        if (open == ranks.length) {
            ranks = Arrays.copyOf(ranks, 2 * open);
            waiting = Arrays.copyOf(waiting, 2 * open);
        }
        int at = open++;
        while (at > 0 && ranks[(at - 1) / 2] > rank) {
            ranks[at] = ranks[(at - 1) / 2];
            waiting[at] = waiting[(at - 1) / 2];
            at = (at - 1) / 2;
        }
        ranks[at] = rank;
        waiting[at] = place;
    }

    private int pop() {
        int first = waiting[0], place = waiting[--open], at = 0;
        long rank = ranks[open];
        while (2 * at + 1 < open) {
            int child = 2 * at + 1;
            if (child + 1 < open && ranks[child + 1] < ranks[child]) child++;
            if (ranks[child] >= rank) break;
            ranks[at] = ranks[child];
            waiting[at] = waiting[child];
            at = child;
        }
        ranks[at] = rank;
        waiting[at] = place;
        return first;
    }
}
