package subvoid.sim.light;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GlowTest {
    private static final int WHITE = Glow.COLORS.get("white"), RED = Glow.COLORS.get("red"), AMBER = Glow.COLORS.get("amber");
    private static final Glow OFF = new Glow(false, WHITE, 100), DIM = new Glow(true, RED, 40);

    @Test
    void switchesWithoutLosingItsColor() {
        assertEquals(new Glow(false, RED, 40), DIM.told("0"));
        assertEquals(DIM, DIM.told("off").told("1"));
        assertEquals(new Glow(false, RED, 40), DIM.told(""));
    }

    @Test
    void takesColorsInEveryForm() {
        assertEquals(new Glow(true, RED, 100), OFF.told("red"));
        assertEquals(new Glow(true, 0xFF8000, 100), OFF.told("ff8000"));
        assertEquals(new Glow(true, 0xFF8000, 100), OFF.told("#FF8000"));
        assertEquals(new Glow(true, 0xFF8000, 100), OFF.told("255 128 0"));
        assertEquals(new Glow(true, 0xFF8000, 25), OFF.told("999,128,0 25%"));
    }

    @Test
    void takesBrightness() {
        assertEquals(new Glow(true, AMBER, 70), DIM.told("Amber 70%"));
        assertEquals(new Glow(true, RED, 100), DIM.told("250%"));
        assertEquals(DIM, DIM.told("0%").told("1"));
    }

    @Test
    void ignoresWhatItDoesNotUnderstand() {
        for (String order : new String[] {"turn 90", "red blurple", "2", "10 20", "%", "-5%"}) assertEquals(DIM, DIM.told(order), order);
    }

    @Test
    void namesItsColor() {
        assertEquals("amber", new Glow(true, AMBER, 1).name());
        assertEquals("000a0b", new Glow(true, 0x000A0B, 1).name());
    }

    @Test
    void reachesAsFarAsItIsBright() {
        assertEquals(14, OFF.told("1").level(14));
        assertEquals(6, DIM.level(14));
        assertEquals(1, new Glow(true, RED, 1).level(14));
        assertEquals(0, OFF.level(14));
        assertEquals(7, OFF.told("800000").level(14));
        assertEquals(0, OFF.told("0 0 0").level(14));
    }
}
