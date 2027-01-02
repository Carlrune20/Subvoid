package subvoid.sim.faction;

import java.util.Comparator;
import java.util.Set;

/**
 * One mail within a group.
 *
 * @param time when it was sent, in ticks since the first morning. Before the world began it is below 0
 * @param from who wrote it
 * @param site the site that it goes to, or {@link #ALL}
 * @param duty which of those there get it, or null for all of them
 * @param to who it is for, in words
 * @param text with its subject and everything else
 */
public record Mail(long time, Member from, long site, Duty duty, String to, String text) {
    /** Instead of a site: the whole group. */
    public static final long ALL = Long.MIN_VALUE;
    public static final Comparator<Mail> ORDER = Comparator.comparingLong(Mail::time).thenComparing(mail -> mail.from.handle());

    /** Whether a computer at a site has it. It keeps those that were sent from there, too.
     * @param duties of those who work at it, or none for a computer that everyone uses
     */
    public boolean in(long here, Set<Duty> duties) {
        if (site == ALL) return true;
        return site == here && (duty == null || duties.isEmpty() || duties.contains(duty)) || from.site() == here && (duties.isEmpty() || duties.contains(from.duty()));
    }
}
