package subvoid.sim.faction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class TrafficTest {
    private static final int DAY = Script.DAY;

    @Test
    void everyMailIsComplete() {
        Set<String> texts = new HashSet<>();
        int count = 0;
        for (int seed = 0; seed < 5; seed++) for (Mail mail : new Traffic(FormationTest.group(seed)).between(-40L * DAY, 40L * DAY)) {
            assertFalse(mail.text().matches("(?s).*[\\[\\]{}|].*"), mail.text());
            assertTrue(mail.text().lines().allMatch(line -> line.length() <= 90), mail.text());
            texts.add(mail.text());
            count++;
        }
        assertTrue(count > 8_000, count + " mails");
        assertTrue(texts.size() > count * 0.95, "Only " + texts.size() + " of " + count + " mails are different");
    }

    @Test
    void theSameTimeHasTheSameMails() {
        Traffic one = new Traffic(FormationTest.group(4)), other = new Traffic(FormationTest.group(4));
        List<Mail> whole = one.between(-DAY, 3 * DAY);
        List<Mail> parts = new java.util.ArrayList<>();
        for (long at = -DAY; at < 3 * DAY; at += 700) parts.addAll(other.between(at, Math.min(3 * DAY, at + 700)));
        assertEquals(whole, parts);
    }

    @Test
    void everySiteHasMail() {
        Traffic traffic = new Traffic(FormationTest.group(4));
        for (Garrison site : traffic.group().sites()) {
            List<Mail> box = traffic.last(site.id(), Set.of(), 0, 20);
            assertEquals(20, box.size());
            long days = -Math.floorDiv(box.getFirst().time(), DAY);
            System.out.println(site.title() + ": 20 mails in " + days + " days, " + box.stream().mapToInt(mail -> mail.text().length()).sum() + " letters, " + traffic.last(site.id(), EnumSet.of(Duty.SYSTEMS), 0, 20).size() + " for systems");
            assertTrue(box.stream().allMatch(mail -> mail.in(site.id(), Set.of())));
        }
        traffic.last(0, EnumSet.of(Duty.COMMAND), 0, 3).forEach(mail -> System.out.println("From: " + mail.from().handle() + "\n" + Traffic.when(mail.time()) + "\n" + mail.text() + "---"));
    }

    @Test
    void anAlarmGoesAroundAndSendsNobody() {
        Traffic traffic = new Traffic(FormationTest.group(2));
        List<Mail> open = traffic.about(new Traffic.Alarm(5000, 6, "the hut", 1, -1)), over = traffic.about(new Traffic.Alarm(5000, 6, "the hut", 1, 2));
        assertEquals(open, over.subList(0, open.size()));
        assertEquals(open.size() + 1, over.size());
        assertEquals(5000, open.getFirst().time());
        assertTrue(open.getFirst().text().contains("ALARM " + traffic.group().site(6).name()), open.getFirst().text());
        over.forEach(mail -> System.out.println(mail.text()));
    }

    @Test
    void everyScriptCanHappen() {
        Set<String> names = new HashSet<>();
        Script.read("arcs").forEach(script -> assertTrue(script.parts().size() > 2 && names.add(script.name()), script.name()));
        Stream.concat(Script.read("singles").stream(), Script.read("notices").stream()).forEach(script -> assertTrue(script.parts().size() == 1 && names.add(script.name()), script.name()));
        Traffic.all().forEach(script -> script.parts().forEach(part -> assertTrue(part.from().equals("a") && script.name().equals("report") || script.cast().stream().anyMatch(role -> role.name().equals(part.from())), script.name() + " has nobody called " + part.from())));
    }

    @Test
    void everyRoomHasItsOwnLog() {
        Traffic traffic = new Traffic(FormationTest.group(4));
        Garrison site = traffic.group().sites().get(1);
        for (String job : Journal.jobs()) {
            Journal journal = new Journal(traffic, site, job, Set.of(), 3);
            for (int day = -12; day < 3; day++) {
                List<String> log = journal.day(day, 8, Long.MAX_VALUE);
                assertTrue(log.size() >= 8, job);
                assertEquals(log, log.stream().sorted(java.util.Comparator.comparing(line -> line.substring(0, 4))).toList());
                assertFalse(String.join("", log).matches(".*[\\[\\]{}|].*"), job + log);
            }
            assertTrue(journal.day(0, 8, 0).size() < journal.day(0, 8, Long.MAX_VALUE).size(), "The log of today has what did not happen yet");
            assertEquals(10, journal.paper(1, 10).size());
        }
        System.out.println(Journal.name(0) + "\n" + String.join("\n", new Journal(traffic, site, "machines", Set.of(), 3).day(0, 8, Long.MAX_VALUE)));
    }
}
