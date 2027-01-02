package subvoid.sim.faction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * One group of the faction: what it is called, its sites and everyone in it. All of it follows from its seed and its sites, so it is the same whenever it is asked for.
 *
 * @param name such as Ares-Delta79
 */
public record Formation(long seed, String name, List<Garrison> sites) {
    /** What the map knows about a site.
     * @param area where it is
     * @param sector the same without the kind of land
     * @param strength how important it is
     */
    public record Post(long id, String kind, String area, String sector, int strength, boolean head) {}

    /** How many belong to a site of each kind. Not all of them are there at the same time. */
    private static final Map<String, Integer> STRENGTH = Map.of("base", 34, "lab", 26, "plant", 20, "airfield", 18, "station", 14, "warehouse", 11, "outpost", 6);
    private static final int OTHERS = 8, SQUAD = 8, ARBITERS = 3, PEOPLE = 201;
    /** What the others at a site do, as often as it stands here. */
    private static final List<Duty> USUAL = List.of(Duty.SECURITY, Duty.SIGNALS, Duty.SYSTEMS, Duty.SECURITY, Duty.SUPPLY, Duty.SECURITY, Duty.PROVISION, Duty.SECURITY, Duty.MEDICAL, Duty.SYSTEMS);
    private static final List<Duty> STAFF = List.of(Duty.SECURITY, Duty.SUPPLY, Duty.SIGNALS);

    public static Formation of(long seed, List<Post> posts) {
        List<String> names = Names.sites(seed, posts.size());
        Random random = Seeds.random(seed, PEOPLE);
        Handles handles = new Handles(random);
        List<Garrison> sites = new ArrayList<>();
        for (int i = 0; i < posts.size(); i++) {
            Post post = posts.get(i);
            sites.add(new Garrison(post.id, post.kind, names.get(i), post.area, post.head, people(post, handles, random)));
        }
        return new Formation(seed, Names.group(seed, sector(posts)), List.copyOf(sites));
    }

    private static String sector(List<Post> posts) {
        Map<String, Integer> weights = new HashMap<>();
        for (Post post : posts) weights.merge(post.sector, post.strength + (post.head ? 2 : 0), Integer::sum);
        return weights.entrySet().stream().max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey())).map(Map.Entry::getKey).orElse("Null00");
    }

    private static List<Member> people(Post post, Handles handles, Random random) {
        int count = STRENGTH.getOrDefault(post.kind, OTHERS), squads = Math.max(1, count / SQUAD);
        List<Member> people = new ArrayList<>();
        people.add(new Member(0, post.id, handles.next(), post.head ? Rank.PRIME : Rank.WARDEN, Duty.COMMAND));
        if (post.head) for (int i = 0; i < ARBITERS; i++) people.add(new Member(people.size(), post.id, handles.next(), Rank.ARBITER, STAFF.get(i)));
        for (int i = 0; i < squads; i++) people.add(new Member(people.size(), post.id, handles.next(), Rank.VECTOR, Duty.SECURITY));
        for (int i = 0; people.size() < count; i++) {
            Duty duty = USUAL.get(i % USUAL.size());
            if (post.kind.equals("lab") && i % 3 == 1) duty = Duty.RESEARCH;
            people.add(new Member(people.size(), post.id, handles.next(), duty == Duty.SECURITY && random.nextInt(3) > 0 ? Rank.UNIT : Rank.OPERATOR, duty));
        }
        return List.copyOf(people);
    }

    public Garrison head() { return sites.stream().filter(Garrison::head).findFirst().orElse(sites.getFirst()); }

    /** Null if it has no such site. */
    public Garrison site(long id) { return sites.stream().filter(site -> site.id() == id).findFirst().orElse(null); }
}
