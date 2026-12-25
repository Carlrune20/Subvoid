package subvoid.api;

import java.util.ArrayList;
import java.util.List;

/** The rules for a chain between two toothed wheels. Both turn the same way, and the one with fewer teeth turns faster. */
public final class Chain {
    /** Longest distance between two wheels, in blocks. */
    public static final int REACH = 16;

    /**
     * One end of a chain, as the machine there sees it. The machine at the other end has to say the same.
     *
     * @param wheel which wheel of this machine it runs on
     * @param port the rotation port or inner shaft that the wheel turns with
     * @param way from this block to the other. Nothing if both wheels are in one gearbox
     * @param to which wheel of the machine over there
     * @param teeth of the wheel at this end
     */
    public record Link(int wheel, String port, BlockKey way, int to, int teeth) {}

    /**
     * What a site says about a chain.
     *
     * @param from name of a gear in this gearbox, or nothing for the cogwheel on a shaft
     * @param to the same for the other end
     */
    public record Plan(String from, BlockKey way, String to) {
        @Override public String toString() { return (from + " " + way.x() + " " + way.y() + " " + way.z() + " " + to).strip(); }
    }

    private Chain() {}

    /** Whether a chain can go this way from one shaft to another that is parallel to it. */
    public static boolean fits(Side shaft, BlockKey way) {
        long square = (long) way.x() * way.x() + (long) way.y() * way.y() + (long) way.z() * way.z();
        return shaft.dx * way.x() + shaft.dy * way.y() + shaft.dz * way.z() == 0 && square <= REACH * REACH;
    }

    /**
     * Reads chains with semicolons between them. Each is the way to the other block, such as {@code 0 4 0} for four blocks up. The name of
     * a gear goes before it if this is a gearbox, and after it if the other is one, such as {@code 1f 0 0 0 5f}.
     *
     * @throws IllegalArgumentException if it is something else
     */
    public static List<Plan> parse(String text) {
        List<Plan> plans = new ArrayList<>();
        for (String each : text.split(";")) {
            if (each.isBlank()) continue;
            if (!each.strip().matches("([1-9]?[a-z]+ +)?-?\\d{1,3} +-?\\d{1,3} +-?\\d{1,3}( +[1-9]?[a-z]+)?")) throw new IllegalArgumentException("Write a chain as the way to the other wheel, such as 0 4 0 or 1f 0 0 0 5f");
            String[] words = each.strip().split(" +");
            int first = words[0].matches("-?\\d+") ? 0 : 1;
            plans.add(new Plan(first == 0 ? "" : words[0], new BlockKey(Integer.parseInt(words[first]), Integer.parseInt(words[first + 1]), Integer.parseInt(words[first + 2])), words.length > first + 3 ? words[first + 3] : ""));
        }
        return plans;
    }

    /** Puts chains the way {@link #parse} reads them. */
    public static String write(List<Plan> plans) { return String.join("; ", plans.stream().map(Plan::toString).toList()); }
}
