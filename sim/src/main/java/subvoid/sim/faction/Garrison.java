package subvoid.sim.faction;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Everyone who belongs to one site, and what the site is called.
 *
 * @param id that of the site
 * @param kind such as {@code base} or {@code outpost}
 * @param name such as Cinder-41. No other site of its group has it
 * @param area where it stands, such as Delta79-Des
 * @param head whether the whole group is commanded from here
 * @param members whoever answers for the site comes first, and the leaders of squads next
 */
public record Garrison(long id, String kind, String name, String area, boolean head, List<Member> members) {
    private static final Map<String, String> TITLES = Map.of("base", "Base", "plant", "Power Plant", "lab", "Research Complex", "airfield", "Airfield", "station", "Freight Station", "warehouse", "Depot", "outpost", "Outpost");

    /** Its name on the networks. */
    public String host() { return name.toLowerCase(Locale.ROOT); }

    /** What it is, and its name. */
    public String title() { return TITLES.getOrDefault(kind, "Site") + " " + name; }

    public Member warden() { return members.getFirst(); }

    /** Those with a duty. If nobody has it here, whoever answers for the site does it. */
    public List<Member> on(Duty duty) {
        List<Member> found = members.stream().filter(member -> member.duty() == duty).toList();
        return found.isEmpty() ? List.of(warden()) : found;
    }
}
