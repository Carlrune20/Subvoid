package subvoid.sim.guard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GuardTest {
    private static double ticks(double perTick) { return 1 / perTick; }

    @Test
    void thoseWhoAreCloseAndInTheLightAreNoticedFirst() {
        double close = Notice.seen(6, 0, 15, 1, true, false), far = Notice.seen(30, 0, 15, 1, true, false);
        assertTrue(ticks(close) < 10, "Someone six blocks away takes " + ticks(close) + " ticks");
        assertTrue(ticks(far) > 30 && ticks(far) < 80, "Someone thirty blocks away takes " + ticks(far) + " ticks");
        assertTrue(Notice.seen(15, 0, 0, 1, true, false) < Notice.seen(15, 0, 15, 1, true, false) / 4);
        assertTrue(Notice.seen(15, 60, 15, 1, true, false) < Notice.seen(15, 0, 15, 1, true, false));
        assertTrue(Notice.seen(15, 0, 15, 1, false, false) < Notice.seen(15, 0, 15, 1, true, false));
    }

    @Test
    void nobodySeesBehindThemselvesUnlessTheyAreTouched() {
        assertEquals(0, Notice.seen(10, 150, 15, 1, true, true));
        assertEquals(0, Notice.seen(45, 0, 15, 1, true, false));
        assertTrue(Notice.seen(45, 0, 15, 1, true, true) > 0);
        assertTrue(Notice.seen(1, 180, 0, 1, false, false) > 0.1);
    }

    @Test
    void soundsFade() {
        assertEquals(1, Notice.heard(0, 60));
        assertEquals(0.5, Notice.heard(30, 60), 1e-9);
        assertEquals(0, Notice.heard(70, 60));
    }

    @Test
    void aimGetsBetterWithTimeAndLeadersAimBest() {
        Skill guard = Skill.GUARD;
        assertTrue(guard.error(0, 15, 0, 0, false) > 2.5 * guard.error(80, 15, 0, 0, false));
        assertTrue(Skill.LEADER.error(40, 15, 0, 0, false) < guard.error(40, 15, 0, 0, false));
        assertTrue(guard.error(40, 40, 0, 0, false) > guard.error(40, 10, 0, 0, false));
        assertTrue(guard.error(40, 15, 0.28, 0, false) > guard.error(40, 15, 0, 0, false) + 2);
        assertTrue(guard.error(40, 15, 0, 1, false) > 2 * guard.error(40, 15, 0, 0, false));
    }

    @Test
    void theDeathOfTheLeaderCausesPanicThatPassesButNotAllOfIt() {
        Nerves nerves = new Nerves();
        nerves.mateDied();
        assertFalse(nerves.panics());
        nerves.leaderDied();
        assertTrue(nerves.panics() && nerves.leaderless());
        int over = 0;
        while (!nerves.tick()) over++;
        assertTrue(over > 200 && over < 600, "The panic lasts " + over + " ticks");
        for (int i = 0; i < 5000; i++) nerves.tick();
        assertEquals(0.25, nerves.fear(), 1e-9);
        nerves.led();
        for (int i = 0; i < 5000; i++) nerves.tick();
        assertEquals(0, nerves.fear());
    }

    @Test
    void oneDeathIsAWarningAndTwoCloseADoorForAWhile() {
        Danger danger = new Danger(), other = new Danger();
        danger.add(0, 64, 0, Danger.DEATH, 100);
        assertTrue(danger.at(0, 64, 0, 100) > Danger.RISKY && danger.at(0, 64, 0, 100) < Danger.DEADLY);
        danger.add(1, 64, 0, Danger.DEATH, 120);
        assertTrue(danger.at(0, 64, 0, 120) > Danger.DEADLY);
        assertEquals(0, danger.at(8, 64, 0, 120));
        other.learn(danger);
        other.learn(danger);
        assertEquals(danger.at(0, 64, 0, 120), other.at(0, 64, 0, 120), 1e-9);
        assertTrue(danger.at(0, 64, 0, 1200) < Danger.DEADLY);
        assertTrue(danger.none(2000));
    }
}
