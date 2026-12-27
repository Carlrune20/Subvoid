package subvoid.sim.arms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ModTest {
    private static final Gun RIFLE = new Gun("5.56", 26, 3, 650, 30, true, 300, 40, new Gun.Aim(3, 0.4, 0.8, 0.3, 1.2, 5), 44, false, "rifle");

    @Test
    void eachPartChangesWhatItShould() {
        assertEquals(1.8, Mod.LASER.on(RIFLE).aim().spread(), 1e-9);
        assertEquals(3, Mod.SCOPE.on(RIFLE).aim().zoom());
        assertTrue(Mod.SCOPE.on(RIFLE).aim().ticks() > RIFLE.aim().ticks());
        assertTrue(Mod.SIGHT.on(RIFLE).aim().aimedSpread() < RIFLE.aim().aimedSpread());
        assertTrue(Mod.GRIP.on(RIFLE).aim().kick() < RIFLE.aim().kick());
        assertEquals(36, Mod.SUPPRESSOR.on(RIFLE).range(), 1e-9);
    }

    @Test
    void everythingFitsTogether() {
        Gun gun = RIFLE;
        for (Mod mod : Mod.values()) gun = mod.on(gun);
        assertEquals(RIFLE.damage(), gun.damage());
        assertTrue(gun.aim().spread() >= gun.aim().aimedSpread());
    }
}
