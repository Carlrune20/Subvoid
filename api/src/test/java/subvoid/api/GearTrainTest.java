package subvoid.api;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class GearTrainTest {
    private static GearTrain train(String gears) { return new GearTrain(GearTrain.parse(gears)); }

    private static Map<String, Double> ratios(String gears) { return train(gears).joins().stream().collect(Collectors.toMap(j -> j.a() + " " + j.b(), Join::ratio)); }

    @Test
    void anEmptyCaseIsAShaft() { assertEquals(Map.of("front back", 1.0), ratios("")); }

    @Test
    void sizesDecideTheSpeed() {
        assertEquals(Map.of("front back", 1.0, "front right", -2.0, "front up", -2.0), ratios("5:basic_large 6:basic_small 2:basic_small"));
        assertEquals(Map.of("front back", 1.0, "front left", -1.0), ratios("5:basic_medium 4:basic_medium"));
        // Two small gears are too far apart to touch.
        assertEquals(Map.of("front back", 1.0), ratios("5:basic_small 4:basic_small"));
    }

    @Test
    void gearsOnOnePinMakeTrains() {
        // Slowed down twice on the way from the top through the middle to the bottom.
        assertEquals(Map.of("front back", 1.0, "front up", -2.0, "front down", -0.5), ratios("2:basic_small 5:basic_large 5:basic_small 8:basic_large"));
        assertThrows(IllegalArgumentException.class, () -> train("5:basic_large 5:basic_small 5:basic_small"));
    }

    @Test
    void bigGearsNeedRoom() {
        // The second large gear has to go in front of the first.
        Gear[][] gears = GearTrain.parse("5:basic_large 6:basic_large");
        assertEquals(Gear.Size.LARGE, gears[5][1].size());
        assertThrows(IllegalArgumentException.class, () -> GearTrain.parse("5:basic_large 5:basic_large 6:basic_large"));
        assertThrows(IllegalArgumentException.class, () -> GearTrain.parse("0:basic_large"));
        assertThrows(IllegalArgumentException.class, () -> GearTrain.parse("1:wooden_large"));
    }

    @Test
    void gearsThatFightJam() {
        // Four in a square agree. With a different speed on the way around, they do not.
        assertEquals(1, ratios("1:basic_medium 2:basic_medium 4:basic_medium 5:basic_medium").get("front back"));
        List<Join> joins = train("1:basic_medium 2:basic_medium 4:basic_medium 5:basic_medium 5:basic_large 2:basic_small").joins();
        assertEquals(new Join("front", "front", 2, Join.UNLIMITED), joins.getFirst());
    }

    @Test
    void torqueGrowsAsSpeedFalls() {
        GearTrain train = train("5:basic_small 2:basic_large 2:basic_small 3:basic_large");
        // 20 comes in at the back, and 40 goes out at the top.
        double[][] torques = train.torques(shaft -> shaft.equals("back") ? 20 : shaft.equals("up") ? -40 : 0);
        assertArrayEquals(new double[] {20, 0}, torques[4]);
        assertArrayEquals(new double[] {40, 0}, torques[1]);
        assertEquals(1, Gear.of("basic_small").strain(20), 1e-9);
        assertEquals(1, Gear.of("basic_large").strain(40), 1e-9);
    }
}
