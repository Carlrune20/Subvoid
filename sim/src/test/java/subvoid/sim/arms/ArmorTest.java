package subvoid.sim.arms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ArmorTest {
    private static final Armor VEST = new Armor(1, 0.8, 0.6, 0.3, 200, 5, 0);

    @Test
    void weakBulletsAreMostlyStopped() {
        assertEquals(new Armor.Result(4, 16), rounded(VEST.bullet(1, 20, 0)));
        assertEquals(new Armor.Result(4, 16), rounded(VEST.bullet(0, 20, 0)));
    }

    @Test
    void strongBulletsGoThroughAtFullDamage() {
        assertEquals(new Armor.Result(20, 10), VEST.bullet(2, 20, 0));
        assertFalse(VEST.stops(2, 0));
    }

    @Test
    void wornArmorStopsLessAndThenNothing() {
        assertEquals(new Armor.Result(8.8, 11.2), rounded(VEST.bullet(1, 20, 100)));
        assertTrue(VEST.stops(1, 199));
        assertEquals(new Armor.Result(20, 0), VEST.bullet(1, 20, 200));
        assertEquals(new Armor.Result(20, 0), VEST.bullet(2, 20, 500));
    }

    @Test
    void bladesAndPipesAreDifferent() {
        assertEquals(new Armor.Result(8, 12), rounded(VEST.blow(Armor.Threat.BLADE, 20, 0)));
        assertEquals(new Armor.Result(14, 6), rounded(VEST.blow(Armor.Threat.BLUNT, 20, 0)));
    }

    @Test
    void weightHasLimits() {
        assertEquals(0.12, Armor.slower(12), 1e-9);
        assertEquals(1.48, Armor.breath(12), 1e-9);
        assertEquals(0.76, Armor.climb(12), 1e-9);
        assertEquals(0.4, Armor.climb(500), 1e-9);
        assertEquals(1, Armor.climb(0));
    }

    @Test
    void breathlessPeopleHitSlowerAndWeaker() {
        Melee pipe = new Melee(25, 3, 20, 10, 1, false, 1);
        assertEquals(15, pipe.damage(true), 1e-9);
        assertEquals(1000, pipe.millisBetweenBlows(false), 1e-9);
        assertEquals(1400, pipe.millisBetweenBlows(true), 1e-9);
    }

    private static Armor.Result rounded(Armor.Result r) { return new Armor.Result(Math.round(r.through() * 1000) / 1000.0, Math.round(r.wear() * 1000) / 1000.0); }
}
