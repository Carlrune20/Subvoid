package subvoid.sim;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import subvoid.api.RotationResult;
import subvoid.api.RotationResult.State;
import subvoid.api.RotationSpec;
import subvoid.sim.RotationSolver.Link;

class RotationSolverTest {
    private static final RotationSpec MOTOR = new RotationSpec(180, 20, 0);

    @Test
    void gearsTradeSpeedForTorque() {
        var fast = solve(List.of(new Link(0, 1, 2)), MOTOR, load(10));
        assertEquals(360, fast[1].rpm(), 1e-9);
        assertEquals(1, fast[0].effort(), 1e-9);
        // Gears do not change the stress.
        assertEquals(3600, fast[1].stress(), 1e-6);
        assertEquals(3600, fast[0].capacity(), 1e-6);
        assertEquals(State.STALLED, solve(List.of(new Link(0, 1, 2)), MOTOR, load(11))[1].state());
        assertEquals(State.TURNING, solve(List.of(new Link(0, 1, 0.5)), MOTOR, load(40))[1].state());
    }

    @Test
    void sourcesInTheSameDirectionShareTheLoad() {
        assertEquals(State.STALLED, solve(List.of(new Link(0, 1, 1)), MOTOR, load(30))[1].state());
        assertEquals(State.TURNING, solve(List.of(new Link(0, 1, 1), new Link(1, 2, 1)), MOTOR, load(30), MOTOR)[1].state());
    }

    @Test
    void heavyLoadDropsToTheSlowerSourcesSpeed() {
        var r = solve(List.of(new Link(0, 1, 1), new Link(1, 2, 1)), MOTOR, load(50), new RotationSpec(60, 40, 0));
        assertEquals(60, r[1].rpm(), 1e-9);
    }

    @Test
    void opposingSourcesAndBadGearLoopsJam() {
        assertEquals(State.JAMMED, solve(List.of(new Link(0, 1, -1)), MOTOR, MOTOR)[0].state());
        assertEquals(State.JAMMED, solve(List.of(new Link(0, 1, 1), new Link(1, 2, 1), new Link(2, 0, 2)), MOTOR, load(1), load(1))[0].state());
    }

    @Test
    void peopleOnlyTurnWhatNoMachineTurns() {
        List<Link> links = List.of(new Link(0, 1, 1), new Link(1, 2, 1));
        RotationSpec person = RotationSpec.byHand(-40, 12), weak = new RotationSpec(180, 2, 0);
        var alone = solve(links, RotationSpec.NONE, load(10), person);
        assertEquals(-40, alone[1].rpm(), 1e-9);
        assertTrue(alone[1].hand());
        // They do not fight a motor, but take over from one that is too weak.
        var motor = solve(links, MOTOR, load(10), person);
        assertEquals(180, motor[1].rpm(), 1e-9);
        assertFalse(motor[1].hand());
        assertEquals(-40, solve(links, weak, load(10), person)[1].rpm(), 1e-9);
        assertEquals(State.STALLED, solve(links, weak, load(13), person)[1].state());
        assertEquals(State.JAMMED, solve(List.of(new Link(0, 1, 1)), person, RotationSpec.byHand(40, 12))[0].state());
    }

    @Test
    void nothingTurnsWithoutASource() { assertEquals(State.IDLE, solve(List.of(new Link(0, 1, 1)), load(1), load(1))[0].state()); }

    @Test
    void linksTellWhatTheyPassOn() {
        // A motor drives one load through a gear that halves its speed, and another one behind that.
        List<Link> links = List.of(new Link(0, 1, 0.5), new Link(2, 1, 1));
        assertArrayEquals(new double[] {10, -6}, RotationSolver.solve(new RotationSpec[] {MOTOR, load(14), load(6)}, links).torques(), 1e-9);
        // Stalled, everything carries what the motor can give.
        assertArrayEquals(new double[] {20, -20}, RotationSolver.solve(new RotationSpec[] {MOTOR, load(100), load(100)}, links).torques(), 1e-9);
    }

    private static RotationSpec load(double torque) { return new RotationSpec(0, 0, torque); }

    private static RotationResult[] solve(List<Link> links, RotationSpec... specs) { return RotationSolver.solve(specs, links).results(); }
}
