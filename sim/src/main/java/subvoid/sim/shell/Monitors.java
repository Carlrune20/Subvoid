package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BinaryOperator;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Knows which monitor shows which session of a computer. A new monitor gets the first session that no other one shows, the largest
 * first, or session 1 if all are taken. After that only the command changes it, also if the monitor grows or shrinks.
 *
 * @param <P> a place for a screen
 */
public final class Monitors<P extends Comparable<? super P>> {
    /** Ticks for which a monitor that does not report is remembered. */
    private static final int FORGET_TICKS = 25;

    private static final class Monitor<P> {
        final Seat seat;
        Set<P> screens;
        /** Its size in screens, or 0 if it was loaded and did not report yet. */
        int wide, high;
        /** When it last reported, or -1 if it was loaded and did not yet. */
        long at = -1;

        Monitor(Seat seat, Set<P> screens) {
            this.seat = seat;
            this.screens = screens;
        }

        int size() { return wide * high; }

        void report(Report<P> report) {
            screens = report.screens;
            wide = report.wide;
            high = report.high;
            at = report.at;
        }
    }

    private record Report<P>(Set<P> screens, int wide, int high, long at) {}

    /** Tells how many letters fit across and down on a monitor of this many screens. */
    public interface Resolution {
        int[] of(int wide, int high);
    }

    private final Computer computer;
    /** By the place of their first screen. */
    private final TreeMap<P, Monitor<P>> monitors = new TreeMap<>();
    private final Map<P, Report<P>> reports = new TreeMap<>();

    public Monitors(Computer computer) { this.computer = computer; }

    /** Says that a monitor is there. All of them have to do this in the same tick, before {@link #settle}. */
    public void report(P first, Collection<P> screens, int wide, int high, long now) { reports.put(first, new Report<>(Set.copyOf(screens), wide, high, now)); }

    /** Takes note of what was reported. @param loaded whether something at this place could have reported */
    public void settle(long now, Predicate<P> loaded) {
        List<P> added = new ArrayList<>();
        reports.forEach((first, report) -> {
            Monitor<P> known = monitors.get(first);
            if (known == null) added.add(first);
            else known.report(report);
        });
        added.sort(Comparator.comparingInt((P first) -> -reports.get(first).wide * reports.get(first).high).thenComparing(Comparator.naturalOrder()));
        // A monitor that changed its shape goes on with what one of its screens showed before.
        List<P> fresh = new ArrayList<>();
        for (P first : added) {
            Report<P> report = reports.get(first);
            List<Monitor<P>> before = monitors.values().stream().filter(m -> m.at < report.at && !Collections.disjoint(m.screens, report.screens)).toList();
            if (before.isEmpty()) fresh.add(first);
            else {
                before.forEach(m -> computer.remove(m.seat));
                monitors.values().removeAll(before);
                add(first, before.stream().mapToInt(m -> m.seat.tty()).min().orElse(1));
            }
        }
        monitors.entrySet().removeIf(entry -> {
            Monitor<P> monitor = entry.getValue();
            if (reports.containsKey(entry.getKey())) return false;
            boolean replaced = reports.values().stream().anyMatch(report -> !Collections.disjoint(monitor.screens, report.screens));
            if (monitor.at < 0 || !loaded.test(entry.getKey())) monitor.at = now;
            if (!replaced && now - monitor.at <= FORGET_TICKS) return false;
            computer.remove(monitor.seat);
            return true;
        });
        for (P first : fresh) {
            Set<Integer> taken = monitors.values().stream().map(m -> m.seat.tty()).collect(Collectors.toCollection(HashSet::new));
            add(first, IntStream.rangeClosed(1, computer.ttys()).filter(tty -> !taken.contains(tty)).findFirst().orElse(1));
        }
        reports.clear();
    }

    private void add(P first, int tty) {
        Monitor<P> monitor = new Monitor<>(computer.monitor(), Set.of(first));
        monitor.seat.show(tty);
        if (reports.containsKey(first)) monitor.report(reports.get(first));
        monitors.put(first, monitor);
    }

    /** Gives each session the size of the largest monitor that shows it. */
    public void fit(Resolution resolution) {
        monitors.values().stream().filter(m -> m.wide > 0).collect(Collectors.toMap(m -> m.seat.tty(), m -> m, BinaryOperator.maxBy(Comparator.comparingInt(Monitor<P>::size)))).values().forEach(m -> {
            int[] size = resolution.of(m.wide, m.high);
            m.seat.resize(size[0], size[1]);
        });
    }

    /** What the monitor with this first screen shows, or null if it is not known yet. */
    public Seat at(P first) { return monitors.containsKey(first) ? monitors.get(first).seat : null; }

    /** The first screen of the monitor for which this is lowest, or null without any. */
    public P nearest(ToDoubleFunction<P> distance) {
        return monitors.entrySet().stream().min(Comparator.comparingDouble((Map.Entry<P, Monitor<P>> e) -> e.getValue().screens.stream().mapToDouble(distance).min().orElse(Double.MAX_VALUE))).map(Map.Entry::getKey).orElse(null);
    }

    /** The session of each monitor, to save them. */
    public Map<P, Integer> saved() { return monitors.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().seat.tty())); }

    public void load(Map<P, Integer> saved) {
        monitors.values().forEach(monitor -> computer.remove(monitor.seat));
        monitors.clear();
        saved.forEach(this::add);
    }
}
