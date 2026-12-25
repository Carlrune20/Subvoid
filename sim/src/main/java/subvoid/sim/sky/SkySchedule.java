package subvoid.sim.sky;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.ToIntFunction;

/** Which sky stands over the world at which time. It depends on the time alone, so everyone on a server sees the same. */
public final class SkySchedule {
    public static final int DAY = 24000;
    /** How long one sky takes to fade into the next. */
    public static final int FADE = 1200;
    /** The first day starts in the middle of a dawn. Counting from a day earlier keeps every number positive. */
    private static final int SHIFT = DAY;

    /** The part of the day a sky is made for. */
    public enum When { DAWN, DAY, DUSK, NIGHT }

    private record Slot(int start, When when, int number, int perDay) {}

    private static final List<Slot> SLOTS = List.of(new Slot(2500, When.DAY, 0, 2), new Slot(6750, When.DAY, 1, 2), new Slot(11000, When.DUSK, 0, 1),
            new Slot(13800, When.NIGHT, 0, 2), new Slot(18300, When.NIGHT, 1, 2), new Slot(22800, When.DAWN, 0, 1));

    /** A sky by its place among all skies for its part of the day, and the number of the turn, which is never the same again. */
    public record Pick(When when, int index, long turn) {}

    /** The sky before, the sky now, and how far the fade between them is, from 0 to 1. */
    public record Moment(Pick before, Pick now, float faded) {}

    private SkySchedule() {}

    /** The skies at a time, where {@code count} tells how many there are for a part of the day. */
    public static Moment at(double time, ToIntFunction<When> count) {
        double shifted = Math.max(time, 0) + SHIFT;
        long day = (long) (shifted / DAY);
        double hour = shifted - day * DAY;
        int slot = SLOTS.size() - 1;
        while (slot >= 0 && SLOTS.get(slot).start > hour) slot--;
        if (slot < 0) {
            slot = SLOTS.size() - 1;
            day--;
            hour += DAY;
        }
        double t = Math.clamp((hour - SLOTS.get(slot).start) / FADE, 0, 1);
        Pick before = slot > 0 ? pick(SLOTS.get(slot - 1), day, count) : pick(SLOTS.getLast(), day - 1, count);
        return new Moment(before, pick(SLOTS.get(slot), day, count), (float) (t * t * (3 - 2 * t)));
    }

    /** Every sky has its turn before one comes again, and never twice in a row. */
    private static Pick pick(Slot slot, long day, ToIntFunction<When> count) {
        int skies = count.applyAsInt(slot.when);
        long turn = day * slot.perDay + slot.number;
        if (skies < 2) return new Pick(slot.when, 0, turn);
        List<Integer> order = order(slot.when, turn / skies, skies);
        if (order.getFirst().equals(order(slot.when, turn / skies - 1, skies).getLast())) Collections.swap(order, 0, 1);
        return new Pick(slot.when, order.get((int) (turn % skies)), turn);
    }

    private static List<Integer> order(When when, long round, int skies) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < skies; i++) order.add(i);
        Collections.shuffle(order, new Random(round * 7919 + when.ordinal() * 104729L));
        // With two skies a swap would put the first one last, so they simply take turns
        if (skies == 2) Collections.sort(order);
        return order;
    }
}
