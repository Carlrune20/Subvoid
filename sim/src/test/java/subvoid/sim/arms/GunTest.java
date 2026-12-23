package subvoid.sim.arms;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GunTest {
    private static final Gun RIFLE = new Gun("5.56mm", 26, 2, 600, 30, true, 500, 60, new Gun.Aim(3, 0.2, 1, 0.5, 1.5, 5), 50, false, 500, "rifle");

    @Test
    void bulletsDropAndWeakenOnTheirWay() {
        assertEquals(0.196, RIFLE.drop(100), 0.001);
        assertEquals(4, RIFLE.drop(200) / RIFLE.drop(100), 1e-9);
        assertEquals(1, RIFLE.damageLeft(60));
        assertEquals(0.675, RIFLE.damageLeft(120), 1e-9);
        assertEquals(0.35, RIFLE.damageLeft(1000), 1e-9);
    }

    @Test
    void dirtyGunsJam() {
        assertEquals(0, RIFLE.jamChance(500));
        assertEquals(0.04, RIFLE.jamChance(1000), 1e-9);
        assertEquals(0.08, RIFLE.jamChance(9000), 1e-9);
    }

    @Test
    void ammoChangesTheGun() {
        assertEquals(13, new Ammo("5.56mm", 0.5, 1, 1, 0).damage(RIFLE));
        assertEquals(3, new Ammo("5.56mm", 0.5, 1, 1, 0).power(RIFLE));
        assertEquals(0, new Ammo("5.56mm", 1.5, -4, 1, 0).power(RIFLE));
    }

    @Test
    void chanceIsTheSameForEveryone() {
        assertArrayEquals(Luck.stray(7, 2, 3), Luck.stray(7, 2, 3));
        int jams = 0;
        double furthest = 0;
        for (int shot = 0; shot < 10_000; shot++) {
            if (Luck.jams(shot, 0.08)) jams++;
            double[] stray = Luck.stray(shot, 0, 3);
            furthest = Math.max(furthest, Math.hypot(stray[0], stray[1]));
        }
        assertTrue(jams > 700 && jams < 900, "Jammed " + jams + " times");
        assertTrue(furthest > 2.8 && furthest <= 3, "Strayed by " + furthest);
    }

    @Test
    void nobodyShootsFasterThanTheirGun() {
        Trigger trigger = new Trigger();
        int shots = 0;
        for (int now = 0; now < 10_000; now++) if (trigger.pull(now, 100)) shots++;
        // Ten a second, and a few that count as late ones.
        assertTrue(shots >= 100 && shots <= 103, "Shot " + shots + " times");
        assertTrue(trigger.pull(20_000, 100));
        assertTrue(trigger.pull(20_000, 100), "Two may come at once after a bad moment");
        assertTrue(trigger.pull(20_000, 100));
        assertFalse(trigger.pull(20_000, 100));
    }
}
