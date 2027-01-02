package subvoid.mod.places;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import subvoid.sim.faction.Duty;
import subvoid.sim.faction.Formation;
import subvoid.sim.faction.Garrison;
import subvoid.sim.faction.Journal;
import subvoid.sim.faction.Names;
import subvoid.sim.faction.Traffic;

/**
 * Who a building belongs to, when someone looks at it.
 *
 * @param traffic what its group writes
 * @param now ticks since the first morning
 */
public record Home(Traffic traffic, Garrison site, long now) {
    /** Kinds of places with so few computers that each of them gets all mail. */
    private static final Set<String> SMALL = Set.of("outpost", "warehouse", "station", "airfield");
    /** Who works at the computers of each kind of room. */
    private static final Map<String, Set<Duty>> ROOMS = Map.of("office", EnumSet.of(Duty.COMMAND, Duty.SUPPLY), "front", EnumSet.of(Duty.SECURITY), "kitchen", EnumSet.of(Duty.PROVISION), "science", EnumSet.of(Duty.RESEARCH), "machines", EnumSet.of(Duty.SYSTEMS),
            "guards", EnumSet.of(Duty.SECURITY), "medical", EnumSet.of(Duty.MEDICAL), Desk.GATEKEEPER, EnumSet.of(Duty.SIGNALS), "store", EnumSet.of(Duty.COMMAND, Duty.SECURITY));

    /** For a building that is on no map, such as one that someone put there with a command. Its group has other sites, which are nowhere. */
    static Home alone(long seed, String kind) {
        List<Formation.Post> posts = new ArrayList<>();
        String sector = new Names(seed).sector(0, 0).name();
        for (String each : List.of(kind, "base", "plant", "lab", "warehouse", "station", "outpost", "outpost")) posts.add(new Formation.Post(Atlas.NOWHERE + posts.size(), each, sector + "-Hlnd", sector, 2, posts.size() == 1));
        Formation group = Formation.of(seed, posts);
        return new Home(new Traffic(group), group.sites().getFirst(), 0);
    }

    /** @param job that of the computer */
    Set<Duty> duties(String job) { return duties(site, job); }

    public static Set<Duty> duties(Garrison site, String job) { return SMALL.contains(site.kind()) ? Set.of() : ROOMS.getOrDefault(job, Set.of()); }

    /** @param room a number that no other computer of the site has */
    Journal journal(String job, long room) { return new Journal(traffic, site, job, duties(job), room); }

    /** The day it is, counted from the first. */
    long today() { return Math.floorDiv(now + Traffic.MORNING, (long) Traffic.DAY); }
}
