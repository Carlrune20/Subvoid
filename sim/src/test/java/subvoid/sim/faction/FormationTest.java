package subvoid.sim.faction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FormationTest {
    static Formation group(long seed) {
        List<String> kinds = List.of("base", "plant", "lab", "warehouse", "warehouse", "outpost", "outpost", "outpost", "station", "airfield", "plant", "warehouse");
        List<Formation.Post> posts = new java.util.ArrayList<>();
        for (int i = 0; i < kinds.size(); i++) posts.add(new Formation.Post(i, kinds.get(i), i < 8 ? "Delta79-Des" : "BN0153-Mnts", i < 8 ? "Delta79" : "BN0153", 2, i == 0));
        return Formation.of(seed, posts);
    }

    @Test
    void everyoneHasTheirOwnName() {
        for (int seed = 0; seed < 20; seed++) {
            Formation group = group(seed);
            assertEquals(group, group(seed));
            assertTrue(group.name().endsWith("-Delta79"), group.name());
            Set<String> handles = new HashSet<>(), sites = new HashSet<>();
            int people = 0;
            for (Garrison site : group.sites()) {
                assertTrue(sites.add(site.name()));
                assertTrue(site.host().matches("[a-z0-9_-]{1,24}"), site.host());
                for (Member member : site.members()) {
                    assertTrue(handles.add(member.handle()), member.handle());
                    assertTrue(member.handle().matches("[\\p{L}0-9_]{3,20}"), member.handle());
                    people++;
                }
            }
            assertTrue(people > 150);
            assertEquals(1, group.sites().stream().flatMap(site -> site.members().stream()).filter(member -> member.rank() == Rank.PRIME).count());
        }
        System.out.println(group(3).name() + " " + group(3).sites().stream().map(Garrison::title).toList());
        System.out.println(group(3).head().members().stream().map(Member::handle).toList());
    }

    @Test
    void areasAreWideAndNamedByTheLand() {
        Names names = new Names(5);
        assertEquals(names.sector(100, 200), new Names(5).sector(100, 200));
        assertEquals(names.sector(100, 200).name() + "-Des", names.area(100, 200, "dune_desert"));
        assertEquals("Plns", Names.land("plains"));
        Set<String> found = new HashSet<>();
        int changes = 0;
        for (int x = 0; x < 15_000; x += 10) {
            if (!names.sector(x, 0).equals(names.sector(x + 10, 0))) changes++;
            found.add(names.sector(x, 0).name());
        }
        System.out.println(found);
        assertTrue(changes >= 6 && changes < 24, "Borders: " + changes);
        assertNotEquals(names.sector(0, 0).name(), new Names(6).sector(0, 0).name());
    }
}
