package subvoid.sim.hardware;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import subvoid.sim.hardware.Panels.Display;
import subvoid.sim.hardware.Panels.Spot;
import subvoid.sim.hardware.Rig.State;

class HardwareTest {
    /** Puts parts into the first places they fit in. */
    private static Build build(Housing housing, int damage, Part... parts) {
        List<Fitted> fitted = new ArrayList<>(Collections.nCopies(housing.places.size(), null));
        for (Part part : parts) {
            int place = 0;
            while (housing.places.get(place) != part.role.socket || fitted.get(place) != null) place++;
            fitted.set(place, new Fitted(part, damage));
        }
        return Build.of(housing, fitted);
    }

    private static Build office(Part... more) {
        List<Part> parts = new ArrayList<>(List.of(Part.OFFICE_BOARD, Part.OFFICE_SUPPLY, Part.OFFICE_PROCESSOR, Part.OFFICE_MEMORY));
        parts.addAll(Arrays.asList(more));
        return build(Housing.DESKTOP, 0, parts.toArray(Part[]::new));
    }

    /** Runs it at full load with all the power it wants. */
    private static State run(Rig rig, int ticks) {
        for (int i = 0; i < ticks; i++) {
            rig.powered(rig.demand());
            rig.tick(1);
        }
        return rig.state();
    }

    @Test
    void aComputerNeedsItsBasicParts() {
        assertEquals("no mainboard", build(Housing.DESKTOP, 0).problem());
        assertEquals("no power supply", build(Housing.DESKTOP, 0, Part.OFFICE_BOARD).problem());
        assertEquals("no processor", build(Housing.TERMINAL, 0).problem());
        assertEquals("no memory", build(Housing.TERMINAL, 0, Part.OFFICE_PROCESSOR).problem());
        assertNull(build(Housing.MICROCONTROLLER, 0).problem());
        assertNull(office().problem());
        assertNull(office().resolution(1, 1));
        assertFalse(office().network());
        assertArrayEquals(new int[] {96, 16}, office(Part.OFFICE_GRAPHICS).resolution(3, 1));
    }

    @Test
    void theBoardLimitsWhatTheCaseHasRoomFor() {
        Part[] two = {Part.OFFICE_PROCESSOR, Part.OFFICE_PROCESSOR, Part.OFFICE_MEMORY, Part.OFFICE_SUPPLY};
        assertEquals(100, build(Housing.RACK, 0, with(two, Part.OFFICE_BOARD)).steps());
        assertEquals(200, build(Housing.RACK, 0, with(two, Part.LABORATORY_BOARD)).steps());
    }

    private static Part[] with(Part[] parts, Part more) {
        Part[] all = Arrays.copyOf(parts, parts.length + 1);
        all[parts.length] = more;
        return all;
    }

    @Test
    void wornPartsDoLessAndBrokenPartsNothing() {
        Part[] parts = {Part.OFFICE_PROCESSOR, Part.OFFICE_MEMORY};
        assertEquals(50, build(Housing.TERMINAL, Fitted.WORN, parts).steps());
        assertEquals("no processor", build(Housing.TERMINAL, Fitted.BROKEN, parts).problem());
    }

    @Test
    void anOfficeComputerRunsForever() {
        Rig rig = new Rig(office(Part.OFFICE_GRAPHICS, Part.OFFICE_NETWORK));
        assertEquals(State.RUNNING, run(rig, 5000));
        assertTrue(rig.temperature() < 80, "It is " + rig.temperature());
        assertEquals(35_000, rig.draw(), 10);
    }

    @Test
    void aHotComputerSlowsDownAndThenShutsOff() {
        Part[] parts = {Part.LABORATORY_BOARD, Part.LABORATORY_PROCESSOR, Part.LABORATORY_MEMORY, Part.LABORATORY_SUPPLY};
        Rig rig = new Rig(build(Housing.RACK, 0, parts));
        boolean slow = false, off = false;
        for (int i = 0; i < 5000 && !off; i++) {
            rig.powered(rig.demand());
            off = rig.tick(1);
            slow |= rig.steps() == 150;
        }
        assertTrue(slow && off);
        assertEquals(State.OVERHEATED, rig.state());
        assertEquals(0, rig.demand());
        while (rig.state() == State.OVERHEATED) run(rig, 1);
        assertTrue(rig.temperature() < 50);

        Rig cooled = new Rig(build(Housing.RACK, 0, with(parts, Part.LABORATORY_COOLER)));
        assertEquals(State.RUNNING, run(cooled, 5000));
        assertEquals(300, cooled.steps());
    }

    @Test
    void aWeakSupplyGivesUpOnlyUnderLoad() {
        Rig rig = new Rig(build(Housing.RACK, 0, Part.LABORATORY_BOARD, Part.INDUSTRIAL_SUPPLY, Part.LABORATORY_PROCESSOR, Part.LABORATORY_MEMORY,
                Part.LABORATORY_GRAPHICS, Part.LABORATORY_COOLER, Part.LABORATORY_COOLER));
        for (int i = 0; i < 1000; i++) {
            rig.powered(rig.demand());
            rig.tick(0);
        }
        assertEquals(State.RUNNING, rig.state());
        assertEquals(State.OVERLOADED, run(rig, 30));
        int off = 0;
        while (run(rig, 1) != State.RUNNING) off++;
        assertTrue(off < 110);
    }

    @Test
    void someSuppliesRideOutShortCuts() {
        for (Part supply : List.of(Part.OFFICE_SUPPLY, Part.INDUSTRIAL_SUPPLY)) {
            Rig rig = new Rig(build(Housing.DESKTOP, 0, Part.OFFICE_BOARD, supply, Part.OFFICE_PROCESSOR, Part.OFFICE_MEMORY));
            run(rig, 10);
            for (int i = 0; i < 60; i++) {
                rig.powered(0);
                rig.tick(0);
            }
            assertEquals(supply == Part.INDUSTRIAL_SUPPLY ? State.RUNNING : State.NO_POWER, rig.state());
            rig.powered(0);
            rig.tick(0);
            assertEquals(State.NO_POWER, rig.state());
        }
    }

    @Test
    void screensJoinIntoRectangles() {
        assertEquals(new Display(0, 0, 1, 1), around(new Spot(0, 0), Set.of()));
        Set<Spot> wall = new HashSet<>();
        for (int x = 0; x < 3; x++) for (int y = 0; y < 2; y++) wall.add(new Spot(x, y));
        for (Spot spot : wall) assertEquals(new Display(0, 1, 3, 2), around(spot, wall));

        // One more screen below is a display of its own.
        Spot extra = new Spot(1, -1);
        wall.add(extra);
        assertEquals(new Display(1, -1, 1, 1), around(extra, wall));
        assertEquals(new Display(0, 1, 3, 2), around(new Spot(2, 0), wall));

        Set<Spot> row = new HashSet<>();
        for (int x = 0; x < 10; x++) row.add(new Spot(x, 0));
        assertEquals(new Display(0, 0, 8, 1), around(new Spot(7, 0), row));
        assertEquals(new Display(8, 0, 2, 1), around(new Spot(8, 0), row));
    }

    private static Display around(Spot at, Set<Spot> wall) {
        Display d = Panels.around(s -> wall.contains(new Spot(s.x() + at.x(), s.y() + at.y())));
        return new Display(d.x() + at.x(), d.y() + at.y(), d.wide(), d.high());
    }
}
