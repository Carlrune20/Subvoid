package subvoid.sim.sound;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MuffleTest {
    @Test
    void thickWallsTakeMore() {
        Muffle glass = Muffle.through(28), concrete = Muffle.through(45), bunker = Muffle.through(500);
        assertTrue(glass.gain() > concrete.gain() && concrete.gain() > bunker.gain());
        assertTrue(bunker.gain() > 0.08 && bunker.treble() < bunker.gain());
        assertEquals(Muffle.CLEAR, Muffle.through(0));
    }

    @Test
    void cornersAreLouderThanWalls() {
        Muffle corner = Muffle.around(2), wall = Muffle.through(45);
        assertEquals(corner, wall.louder(corner));
        assertEquals(corner, corner.louder(wall));
        assertTrue(Muffle.around(20).gain() < corner.gain());
    }

    @Test
    void airAndWaterTakeTreble() {
        assertEquals(1, Muffle.CLEAR.over(5).treble());
        assertTrue(Muffle.CLEAR.over(70).treble() < 0.5);
        assertEquals(1, Muffle.CLEAR.over(70).gain());
        assertTrue(Muffle.CLEAR.sunk().treble() < 0.1);
    }
}
