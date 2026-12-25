package subvoid.sim.arms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ArmorTest {
    private static final Armor VEST = new Armor(1, 0.8, 0.6, 0.3, 5, 0);

    @Test
    void weakBulletsAreMostlyStopped() {
        assertEquals(4, VEST.bullet(1, 20), 1e-9);
        assertEquals(4, VEST.bullet(0, 20), 1e-9);
    }

    @Test
    void strongBulletsGoThroughAtFullDamage() {
        assertEquals(20, VEST.bullet(2, 20));
        assertTrue(VEST.stops(1));
        assertFalse(VEST.stops(2));
    }

    @Test
    void bladesAndPipesAreDifferent() {
        assertEquals(8, VEST.blow(Armor.Threat.BLADE, 20), 1e-9);
        assertEquals(14, VEST.blow(Armor.Threat.BLUNT, 20), 1e-9);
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
}
