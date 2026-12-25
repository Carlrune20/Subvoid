package subvoid.sim.body;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import subvoid.sim.body.Vitals.Fatigue;

class VitalsTest {
    private static final int SECOND = 20, MINUTE = 60 * SECOND;

    /** Lets time pass and returns the change in health. */
    private static int pass(Vitals vitals, int ticks, boolean hurt, boolean sprinting) {
        int health = 0;
        for (int i = 0; i < ticks; i++) health += vitals.tick(hurt, sprinting);
        return health;
    }

    @Test
    void fullHungerLastsTwoHours() {
        Vitals vitals = new Vitals();
        pass(vitals, 119 * MINUTE, false, false);
        assertTrue(vitals.hunger() > 0);
        pass(vitals, 2 * MINUTE, false, false);
        assertEquals(0, vitals.hunger());
    }

    @Test
    void woundsHealOnlyWhenWellFed() {
        assertEquals(12, pass(new Vitals(), MINUTE, true, false), 1);
        assertEquals(0, pass(new Vitals(59, 100, 0, 0), MINUTE, true, false));
        assertEquals(0, pass(new Vitals(), MINUTE, false, false));
    }

    @Test
    void healingStartsSomeTimeAfterAHit() {
        Vitals vitals = new Vitals();
        vitals.hit(5, true);
        assertEquals(0, pass(vitals, 9 * SECOND, true, false));
        assertTrue(pass(vitals, 30 * SECOND, true, false) > 0);
    }

    @Test
    void starvingCostsHealth() { assertEquals(-15, pass(new Vitals(0, 100, 0, 0), MINUTE, true, false), 1); }

    @Test
    void deepWoundsBleedUntilTheyClotOrGetABandage() {
        Vitals vitals = new Vitals();
        vitals.hit(9, true);
        vitals.hit(50, false);
        assertEquals(0, vitals.bleeding());
        vitals.hit(30, true);
        vitals.hit(10, true);
        vitals.hit(10, true);
        assertEquals(3, vitals.bleeding());
        assertEquals(-12, pass(vitals, 10 * SECOND, true, false), 1);
        pass(vitals, 36 * SECOND, true, false);
        assertEquals(2, vitals.bleeding());
        vitals.bandage();
        assertEquals(0, pass(vitals, 5 * SECOND, false, false));
    }

    @Test
    void tiredPeopleSprintLess() {
        assertEquals(14, sprint(100), 1);
        assertEquals(7, sprint(40), 1);
        assertEquals(3.5, sprint(20), 1);
        assertEquals(Fatigue.MILD, new Vitals(40, 100, 0, 0).fatigue());
        assertEquals(Fatigue.HEAVY, new Vitals(20, 100, 0, 0).fatigue());
    }

    /** How many seconds someone can sprint for. */
    private static double sprint(double hunger) {
        Vitals vitals = new Vitals(hunger, 100, 0, 0);
        int ticks = 0;
        while (vitals.canSprint()) {
            vitals.tick(false, true);
            ticks++;
        }
        vitals.tick(false, false);
        assertFalse(vitals.canSprint());
        pass(vitals, 5 * SECOND, false, false);
        assertTrue(vitals.canSprint());
        return (double) ticks / SECOND;
    }

    @Test
    void painkillersWearOff() {
        Vitals vitals = new Vitals();
        vitals.takePainkillers();
        pass(vitals, Vitals.PAINKILLER_TICKS - 1, false, false);
        assertEquals(1, vitals.painkillers());
        pass(vitals, 2, false, false);
        assertEquals(0, vitals.painkillers());
    }
}
