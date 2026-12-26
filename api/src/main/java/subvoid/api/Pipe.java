package subvoid.api;

import java.util.Set;

/**
 * Makes all ports of one fluid bus on a machine a single place, which things flow through.
 *
 * @param capacity most that passes through it, in milliliters a tick. 0 is shut
 * @param shut sides that nothing goes through
 * @param holds whether the machine also takes or gives something there. It is asked by the name of the first of these ports
 */
public record Pipe(long capacity, boolean holds, Set<Side> shut) {
    public static final long WIDE = 1_000_000;

    public Pipe(long capacity, boolean holds) { this(capacity, holds, Set.of()); }

    /** A vessel, which things flow through as if it were not there. */
    public static Pipe vessel() { return new Pipe(WIDE, true); }
}
