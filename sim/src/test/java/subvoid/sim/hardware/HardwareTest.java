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
        return Build.of(housing, fitted, 0);
    }

    private static Build basic(Part... more) {
        List<Part> parts = new ArrayList<>(List.of(Part.BASIC_BOARD, Part.BASIC_SUPPLY, Part.BASIC_PROCESSOR, Part.BASIC_MEMORY));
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
        assertEquals("no power supply", build(Housing.DESKTOP, 0, Part.BASIC_BOARD).problem());
        assertEquals("no processor", build(Housing.TERMINAL, 0).problem());
        assertEquals("no memory", build(Housing.TERMINAL, 0, Part.BASIC_PROCESSOR).problem());
        assertNull(build(Housing.INDUSTRIAL_MICROCONTROLLER, 0).problem());
        assertNull(basic().problem());
        assertNull(basic().resolution(1, 1));
        assertFalse(basic().network());
        assertArrayEquals(new int[] {96, 16}, basic(Part.BASIC_GRAPHICS).resolution(3, 1));
    }

    @Test
    void eachGraphicsCardRunsTwoSessions() {
        assertEquals(0, basic().ttys());
        assertEquals(2, basic(Part.BASIC_GRAPHICS).ttys());
        assertEquals(6, build(Housing.RACK, 0, Part.ADVANCED_BOARD, Part.BASIC_GRAPHICS, Part.BASIC_GRAPHICS, Part.ADVANCED_GRAPHICS, Part.BASIC_NETWORK).ttys());
        assertEquals(2, build(Housing.TERMINAL, 0).ttys());
        assertEquals(1, build(Housing.BASIC_MICROCONTROLLER, 0).ttys());
    }

    @Test
    void theBoardLimitsWhatTheCaseHasRoomFor() {
        Part[] two = {Part.BASIC_PROCESSOR, Part.BASIC_PROCESSOR, Part.BASIC_MEMORY, Part.BASIC_SUPPLY};
        assertEquals(100, build(Housing.RACK, 0, with(two, Part.BASIC_BOARD)).steps());
        assertEquals(200, build(Housing.RACK, 0, with(two, Part.ADVANCED_BOARD)).steps());
        int nvme = Housing.DESKTOP.places.indexOf(Socket.M2), sata = Housing.DESKTOP.places.indexOf(Socket.SATA);
        assertFalse(Housing.DESKTOP.connected(nvme, Part.BASIC_BOARD));
        assertTrue(Housing.DESKTOP.connected(nvme, Part.INDUSTRIAL_BOARD));
        assertFalse(Housing.DESKTOP.connected(sata + 1, Part.BASIC_BOARD));
    }

    private static Part[] with(Part[] parts, Part more) {
        Part[] all = Arrays.copyOf(parts, parts.length + 1);
        all[parts.length] = more;
        return all;
    }

    @Test
    void wornPartsDoLessAndBrokenPartsNothing() {
        Part[] parts = {Part.BASIC_PROCESSOR, Part.BASIC_MEMORY};
        assertEquals(50, build(Housing.TERMINAL, Fitted.WORN, parts).steps());
        assertEquals("no processor", build(Housing.TERMINAL, Fitted.BROKEN, parts).problem());
    }

    @Test
    void aBasicComputerRunsForever() {
        Rig rig = new Rig(basic(Part.BASIC_GRAPHICS, Part.BASIC_NETWORK));
        assertEquals(State.RUNNING, run(rig, 5000));
        assertTrue(rig.temperature() < 80, "It is " + rig.temperature());
        assertEquals(35_000, rig.draw(), 10);
    }

    @Test
    void aHotComputerSlowsDownAndThenShutsOff() {
        Part[] parts = {Part.ADVANCED_BOARD, Part.ADVANCED_PROCESSOR, Part.ADVANCED_MEMORY, Part.ADVANCED_SUPPLY};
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

        Rig cooled = new Rig(build(Housing.RACK, 0, with(parts, Part.ADVANCED_COOLER)));
        assertEquals(State.RUNNING, run(cooled, 5000));
        assertEquals(300, cooled.steps());
    }

    @Test
    void aWeakSupplyGivesUpOnlyUnderLoad() {
        Rig rig = new Rig(build(Housing.RACK, 0, Part.ADVANCED_BOARD, Part.BASIC_SUPPLY, Part.ADVANCED_PROCESSOR, Part.ADVANCED_MEMORY,
                Part.ADVANCED_GRAPHICS, Part.ADVANCED_COOLER, Part.ADVANCED_COOLER));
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
        for (Part supply : List.of(Part.BASIC_SUPPLY, Part.ADVANCED_SUPPLY)) {
            Rig rig = new Rig(build(Housing.DESKTOP, 0, Part.BASIC_BOARD, supply, Part.BASIC_PROCESSOR, Part.BASIC_MEMORY));
            run(rig, 10);
            for (int i = 0; i < 60; i++) {
                rig.powered(0);
                rig.tick(0);
            }
            assertEquals(supply == Part.ADVANCED_SUPPLY ? State.RUNNING : State.NO_POWER, rig.state());
            rig.powered(0);
            rig.tick(0);
            assertEquals(State.NO_POWER, rig.state());
        }
    }

    @Test
    void eachTierDoesMoreThanTheOneBefore() {
        for (Part part : Part.values()) for (Part better : Part.values())
            if (part.role == better.role && part.tier.number() < better.tier.number() && part.role != Part.Role.CONTROL)
                assertTrue(better.number(0) >= part.number(0) && (part.role == Part.Role.BOARD || better.number(0) > part.number(0)), better + " and " + part);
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
