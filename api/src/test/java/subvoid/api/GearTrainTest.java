package subvoid.api;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class GearTrainTest {
    /** The sides of a corner gearbox that faces north: its left is the east. */
    private static final List<Side> NORTH = List.of(Side.UP, Side.WEST, Side.DOWN, Side.EAST);

    @Test
    void aChainedShaftJoinsIn() {
        Gear[] gears = NineShafts.parse("1b:basic_small 2b:basic_large 5f:basic_small 9f:basic_medium").gears();
        GearTrain train = NineShafts.train(gears, gear -> gear == NineShafts.named("2b") || gear == NineShafts.named("5f"));
        // The second shaft is reached by its chain alone, and turns the first.
        assertTrue(train.joins().isEmpty());
        double[] speeds = train.speeds(port -> port.equals("shaft2") ? 60 : 0);
        assertEquals(-120, speeds[0], 1e-9);
        assertEquals(0, speeds[8]);
        assertEquals("front", NineShafts.port(NineShafts.named("5f")));
    }

    private static GearTrain nine(String gears) { return NineShafts.train(NineShafts.parse(gears).gears()); }

    private static Map<String, Double> ratios(GearTrain train) { return train.joins().stream().collect(Collectors.toMap(j -> j.a() + " " + j.b(), Join::ratio)); }

    private static Map<String, Double> corner(String gears) { return ratios(CornerShafts.train(CornerShafts.parse(gears).gears(), NORTH)); }

    @Test
    void theMiddleShaftsOnlyTurnEachOtherThroughGears() {
        assertEquals(Map.of(), ratios(nine("")));
        assertEquals(Map.of(), ratios(nine("5b:basic_medium 5f:basic_medium 2:shaft")));
        assertEquals(Map.of(), ratios(nine("5b:basic_medium 2b:basic_medium 5f:basic_medium")));
    }

    @Test
    void sizesDecideTheSpeed() {
        assertEquals(Map.of("back front", 1.0), ratios(nine("5b:basic_medium 2b:basic_medium 2f:basic_medium 5f:basic_medium")));
        assertEquals(Map.of("back front", 0.25), ratios(nine("5b:basic_small 2b:basic_large 2f:basic_small 5f:basic_large")));
        assertEquals(Map.of("back front", 4.0), ratios(nine("5b:basic_large 6b:basic_small 6f:basic_large 5f:basic_small")));
        assertEquals(Map.of("back front", 0.5), ratios(nine("5b:basic_medium 4b:basic_medium 4f:basic_small 5f:basic_large")));
        // Two small gears are too far apart to touch.
        assertEquals(Map.of(), ratios(nine("5b:basic_small 4b:basic_small 4f:basic_medium 5f:basic_medium")));
    }

    @Test
    void theFrontTurnsTheSameWayByAnyRoute() {
        assertEquals(Map.of("back front", 1.0), ratios(nine("5b:basic_medium 2b:basic_medium 1b:basic_medium 1f:basic_medium 4f:basic_medium 5f:basic_medium")));
    }

    @Test
    void bigGearsNeedRoom() {
        // The second large gear has to go in front of the first.
        assertEquals(Gear.Size.LARGE, NineShafts.parse("5:basic_large 6:basic_large").gears()[NineShafts.gear(5, 1)].size());
        GearTrain.Layout layout = NineShafts.parse("3:shaft 1:basic_small");
        assertTrue(layout.shafts()[0] && layout.shafts()[2] && layout.shafts()[NineShafts.MIDDLE] && !layout.shafts()[1]);
        for (String wrong : List.of("5:basic_large 5:basic_large 6:basic_large", "5b:basic_large 6b:basic_large", "0:basic_large", "1:wooden_large", "1:basic_small_cogwheel"))
            assertThrows(IllegalArgumentException.class, () -> NineShafts.parse(wrong), wrong);
    }

    @Test
    void gearsThatFightJam() {
        // Four in a square agree. With a different speed on the way around, they do not.
        assertEquals(Map.of(), ratios(nine("1b:basic_medium 2b:basic_medium 4b:basic_medium 5b:basic_medium")));
        List<Join> joins = nine("1b:basic_medium 2b:basic_medium 4b:basic_medium 5b:basic_medium 1f:basic_large 2f:basic_small").joins();
        assertEquals(List.of(new Join("back", "back", 2, Join.UNLIMITED)), joins);
    }

    @Test
    void torqueGrowsAsSpeedFalls() {
        GearTrain train = nine("5b:basic_small 2b:basic_large 2f:basic_small 5f:basic_large");
        // 20 comes in at the back, and 80 goes out at the front.
        double[] torques = train.torques(port -> port.equals("back") ? 20 : -80), speeds = train.speeds(port -> port.equals("back") ? 180 : 45);
        assertArrayEquals(new double[] {20, 80}, new double[] {torques[NineShafts.gear(4, 0)], torques[NineShafts.gear(4, 1)]}, 1e-9);
        assertArrayEquals(new double[] {40, 40}, new double[] {torques[NineShafts.gear(1, 0)], torques[NineShafts.gear(1, 1)]}, 1e-9);
        assertArrayEquals(new double[] {-90, 180, 45}, new double[] {speeds[1], speeds[NineShafts.MIDDLE], speeds[NineShafts.PLACES]}, 1e-9);
        assertEquals(1, Gear.of("basic_small").strain(20), 1e-9);
        assertEquals(1, Gear.of("basic_large").strain(40), 1e-9);
        assertEquals(1, Gear.of("basic_large_cogwheel").strain(60), 1e-9);
    }

    @Test
    void aRingTurnsOppositeSidesOppositeWays() {
        String large = ":basic_large";
        // Left is the east and up is up, so both count the same way. Right is the west.
        assertEquals(Map.of("up right", 1.0, "up down", -1.0, "up left", -1.0), corner("up" + large + " right" + large + " down" + large + " left" + large));
        // Nothing connects two sides that face each other, or a shaft without a gear.
        assertEquals(Map.of(), corner("left" + large + " right" + large + " up:shaft"));
        assertEquals(Map.of("down left", 2.0), corner("left:basic_small down" + large));
        assertThrows(IllegalArgumentException.class, () -> CornerShafts.parse("left:basic_small right:basic_large"));
        assertThrows(IllegalArgumentException.class, () -> CornerShafts.parse("front:basic_small"));
    }

    @Test
    void onlyCogwheelsGoOnShaftsInTheOpen() {
        assertEquals(24, Gear.cogwheel("basic_large_cogwheel").size().teeth);
        assertThrows(IllegalArgumentException.class, () -> Gear.cogwheel("basic_large"));
        assertFalse(Gear.of("basic_large").size().cogwheel);
        assertEquals(Gear.DIAGONAL, Gear.between(new BlockKey(0, 1, -1)));
    }
}
