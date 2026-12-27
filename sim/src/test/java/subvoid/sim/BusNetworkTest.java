package subvoid.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Cell;
import subvoid.api.Chain;
import subvoid.api.Flow;
import subvoid.api.Frame;
import subvoid.api.Join;
import subvoid.api.Machine;
import subvoid.api.Pipe;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.Radio;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;
import subvoid.api.Side;
import subvoid.api.Wire;

class BusNetworkTest {
    private final BusNetwork network = new BusNetwork();

    private static class Box implements Machine {
        final List<Port> ports;
        final List<Frame> outbox = new ArrayList<>(), inbox = new ArrayList<>(), overheard = new ArrayList<>();
        String address = "";
        PowerSpec power = PowerSpec.NONE;
        PowerResult powered = PowerResult.NONE;
        RotationSpec rotation = RotationSpec.NONE;
        double rpm, torque, meshed;
        int teeth;
        List<Chain.Link> chains = List.of();
        List<Port> inner = List.of();
        final Map<String, Double> speeds = new HashMap<>(), angles = new HashMap<>();
        Radio radio;
        List<Join> joins = List.of();
        int overloads, owed, steps;

        Box(Port... ports) { this.ports = List.of(ports); }

        @Override public List<Port> ports() { return ports; }
        @Override public Radio radio() { return radio; }
        @Override public List<Join> joins() { return joins; }
        @Override public void overloaded(Join join) { overloads++; }
        @Override public String address() { return address; }
        @Override public void receive(String port, Frame frame) { inbox.add(frame); }
        @Override public void overhear(String port, Frame frame) { overheard.add(frame); }
        @Override public PowerSpec power(String port) { return power; }
        @Override public void powered(String port, PowerResult result) {
            powered = result;
            steps++;
        }

        @Override public int owed() { return owed; }
        @Override public void repaid(int ticks) { owed -= ticks; }
        @Override public RotationSpec rotation(String port) { return rotation; }
        @Override public int teeth() { return teeth; }
        @Override public List<Chain.Link> links() { return chains; }
        @Override public List<Port> inner() { return inner; }
        @Override public void meshed(String port, double torque) { meshed = torque; }
        @Override public void turned(String port, double rpm, double angle) { angles.put(port, angle); }
        @Override public void rotated(String port, RotationResult result) {
            rpm = result.rpm();
            speeds.put(port, rpm);
            torque += result.torque();
        }

        @Override public void control(Outbox out) {
            outbox.forEach(f -> out.send("p", f));
            outbox.clear();
        }
    }

    @Test
    void wiresCarryPowerUntilRemovedOrAnEndUnloads() {
        Box source = power(0, 1), load = power(5, 1);
        source.power = PowerSpec.source(100);
        load.power = PowerSpec.load(80, 0);
        Wire wire = wire(Bus.POWER, 0, 5, 1000);
        network.add(wire);
        network.tick();
        assertEquals(80, load.powered.received());

        network.remove(new BlockKey(0, 0, 0), source);
        network.tick();
        assertEquals(0, load.powered.received());
        network.add(new BlockKey(0, 0, 0), source);
        network.tick();
        assertEquals(80, load.powered.received());

        network.remove(wire.id());
        network.tick();
        assertEquals(0, load.powered.received());
    }

    @Test
    void wireInTwoChunksStaysUntilBothUnload() {
        Box source = power(0, 1), load = power(5, 1);
        source.power = PowerSpec.source(100);
        load.power = PowerSpec.load(80, 0);
        Wire wire = wire(Bus.POWER, 0, 5, 1000);
        network.add(wire);
        network.add(wire);
        network.remove(wire.id());
        network.tick();
        assertEquals(80, load.powered.received());
    }

    @Test
    void differentVoltagesDoNotConnect() {
        Box source = power(0, 1), load = power(5, 2);
        source.power = PowerSpec.source(100);
        load.power = PowerSpec.load(80, 0);
        network.add(wire(Bus.POWER, 0, 5, 1000));
        network.tick();
        assertEquals(0, load.powered.received());
    }

    @Test
    void touchingShaftsTurnTogether() {
        Box motor = new Box(new Port("p", Bus.ROTATION, Flow.OUT, Side.EAST, 3, 3, 0));
        Box fan = new Box(new Port("p", Bus.ROTATION, Flow.IN, Side.WEST, 3, 3, 0));
        Box apart = new Box(new Port("p", Bus.ROTATION, Flow.IN, Side.WEST, 3, 3, 0));
        motor.rotation = new RotationSpec(120, 5, 0);
        network.add(new BlockKey(1, 0, 0), fan);
        network.add(new BlockKey(0, 0, 0), motor);
        network.add(new BlockKey(2, 0, 0), apart);
        network.tick();
        assertEquals(120, fan.rpm);
        assertEquals(0, apart.rpm);
    }

    @Test
    void gearsBesideEachOtherMesh() {
        Box small = shaft(0, 0, 8), large = shaft(0, 1, 16), apart = shaft(0, 2, 16), other = shaft(1, 0, 0);
        other.rotation = new RotationSpec(120, 5, 0);
        large.rotation = new RotationSpec(0, 0, 2); // On each of its two ports.
        network.tick();
        assertEquals(120, small.rpm);
        assertEquals(-60, large.rpm);
        assertEquals(0, apart.rpm);
        assertEquals(2, small.meshed);
        assertEquals(4, large.meshed);
        assertEquals(0, small.torque);
        assertEquals(4, large.torque);
    }

    @Test
    void aSmallCogwheelMeshesWithALargeOneAtADiagonal() {
        Box small = shaft(0, 0, 0, 12), large = shaft(0, 1, 1, 24), back = shaft(0, 0, 2, 12), beside = shaft(0, 1, 2, 24), ahead = shaft(1, -1, 0, 24);
        small.rotation = new RotationSpec(120, 5, 0);
        network.tick();
        assertEquals(-60, large.rpm);
        assertEquals(120, back.rpm);
        // Side by side, a small and a large one do not mesh, and neither do two that are not in one plane.
        assertEquals(0, beside.rpm);
        assertEquals(0, ahead.rpm);
    }

    @Test
    void aChainTiesWheelsTogether() {
        Box motor = shaft(0, 0, 0, 0), far = shaft(0, 6, 5, 0), oneSided = shaft(0, 3, 0, 0), tooFar = shaft(0, 0, 17, 0);
        motor.rotation = new RotationSpec(120, 5, 0);
        far.rotation = new RotationSpec(0, 0, 1); // On each of its two ports.
        motor.chains = List.of(new Chain.Link(0, "a", new BlockKey(0, 6, 5), 3, 12));
        far.chains = List.of(new Chain.Link(3, "a", new BlockKey(0, -6, -5), 0, 24));
        oneSided.chains = List.of(new Chain.Link(0, "a", new BlockKey(0, -3, 0), 0, 12));
        network.tick();
        assertEquals(60, far.rpm);
        assertEquals(2, far.meshed);
        assertEquals(1, motor.meshed);
        assertEquals(0, oneSided.rpm);
        motor.chains = List.of(new Chain.Link(0, "a", new BlockKey(0, 0, 17), 0, 12));
        tooFar.chains = List.of(new Chain.Link(0, "a", new BlockKey(0, 0, -17), 0, 12));
        network.add(new BlockKey(0, 0, 0), motor);
        network.tick();
        assertEquals(0, far.rpm);
        assertEquals(0, tooFar.rpm);
    }

    @Test
    void chainsReachShaftsInsideAMachine() {
        // Two inner shafts of one machine. One is joined to its port, and nothing outside touches either.
        Box motor = shaft(0, 0, 0, 0), box = shaft(1, 0, 0, 0), beside = shaft(2, 0, 0, 0);
        motor.rotation = new RotationSpec(120, 5, 0);
        box.joins = List.of(Join.direct("a", "one"));
        box.inner = List.of(new Port("one", Bus.ROTATION, Flow.BOTH, Side.EAST, 3, 3, 0), new Port("two", Bus.ROTATION, Flow.BOTH, Side.EAST, 3, 3, 0));
        box.chains = List.of(new Chain.Link(0, "one", new BlockKey(0, 0, 0), 1, 8), new Chain.Link(1, "two", new BlockKey(0, 0, 0), 0, 16));
        network.tick();
        assertEquals(60, box.speeds.get("two"));
        assertEquals(0, beside.rpm);
    }

    @Test
    void framesReachTheirAddressOneTickLater() {
        Box a = data(0, "a"), b = data(5, "b"), c = data(9, "c");
        network.add(wire(Bus.DATA, 0, 5, 1000));
        network.add(wire(Bus.DATA, 5, 9, 1000));
        a.outbox.add(new Frame("a", "c", "hello", ""));
        a.outbox.add(new Frame("a", Frame.EVERYONE, "all", ""));
        network.tick();
        assertTrue(c.inbox.isEmpty());
        network.tick();
        assertEquals(List.of("hello", "all"), c.inbox.stream().map(Frame::topic).toList());
        assertEquals(List.of("all"), b.inbox.stream().map(Frame::topic).toList());
    }

    @Test
    void neighborsOverhearFramesButNotThroughASwitch() {
        Box a = data(0, "a"), b = data(5, "b"), tap = data(9, "tap"), far = data(13, "far");
        network.add(wire(Bus.DATA, 0, 5, 1000));
        network.add(wire(Bus.DATA, 5, 9, 1000));
        network.add(wire(Bus.DATA, 9, 13, 1000));
        a.outbox.add(new Frame("a", "b", "hello", ""));
        a.outbox.add(new Frame("a", Frame.EVERYONE, "all", ""));
        network.tick();
        network.tick();
        assertEquals(List.of("hello"), tap.overheard.stream().map(Frame::topic).toList());
        assertTrue(far.overheard.isEmpty() && a.overheard.isEmpty() && b.overheard.isEmpty());

        // One machine with three ports, and the first joins the others.
        BusNetwork other = new BusNetwork();
        List<Box> around = new ArrayList<>();
        Box box = new Box(new Port("0", Bus.DATA, Flow.BOTH, Side.UP, 1, 3, 0), new Port("1", Bus.DATA, Flow.BOTH, Side.UP, 3, 3, 0), new Port("2", Bus.DATA, Flow.BOTH, Side.UP, 5, 3, 0));
        box.joins = List.of(Join.direct("0", "1"), Join.direct("0", "2"));
        other.add(new BlockKey(0, 0, 0), box);
        for (int i = 0; i < 3; i++) {
            Box end = new Box(new Port("p", Bus.DATA, Flow.BOTH, Side.UP, 3, 3, 0));
            end.address = "end" + i;
            around.add(end);
            other.add(new BlockKey(5 + i, 0, 0), end);
            other.add(new Wire(UUID.randomUUID(), "wire", Bus.DATA, new PortKey(new BlockKey(0, 0, 0), "" + i), new PortKey(new BlockKey(5 + i, 0, 0), "p"), 1000, List.of(new Cell(1 + 2 * i, 8, 3), new Cell((5 + i) * 8 + 3, 8, 3))));
        }
        around.get(1).outbox.add(new Frame("end1", "end2", "hello", ""));
        other.tick();
        other.tick();
        assertEquals(1, around.get(2).inbox.size());
        assertTrue(around.getFirst().overheard.isEmpty());
    }

    @Test
    void changesElsewhereLoseNoFrames() {
        Box a = data(0, "a"), b = data(5, "b");
        network.add(wire(Bus.DATA, 0, 5, 1000));
        a.outbox.add(new Frame("a", "b", "hello", ""));
        network.tick();
        data(9, "c");
        network.tick();
        assertEquals(1, b.inbox.size());
    }

    @Test
    void framesOutliveChangesToTheirNetwork() {
        Box a = data(0, "a"), b = data(5, "b");
        network.add(wire(Bus.DATA, 0, 5, 1000));
        a.outbox.add(new Frame("a", "b", "first", ""));
        a.outbox.add(new Frame("a", Frame.EVERYONE, "second", ""));
        network.tick();
        Box c = data(9, "c");
        network.add(wire(Bus.DATA, 5, 9, 1000));
        network.tick();
        assertEquals(List.of("first", "second"), b.inbox.stream().map(Frame::topic).toList());
        assertEquals(List.of("second"), c.inbox.stream().map(Frame::topic).toList());

        a.outbox.add(new Frame("a", "b", "third", ""));
        network.tick();
        network.remove(new BlockKey(0, 0, 0), a);
        network.tick();
        assertEquals(2, b.inbox.size());
    }

    @Test
    void slowLinksMakeFramesWait() {
        Box a = data(0, "a"), b = data(5, "b");
        network.add(wire(Bus.DATA, 0, 5, 12));
        for (int i = 0; i < 3; i++) a.outbox.add(new Frame("a", "b", "0123456", ""));
        network.tick();
        for (int i = 1; i <= 3; i++) {
            network.tick();
            assertEquals(i, b.inbox.size());
        }
    }

    @Test
    void framesToEveryoneWaitForRoomToo() {
        Box a = data(0, "a"), b = data(5, "b"), c = data(9, "c");
        network.add(wire(Bus.DATA, 0, 5, 1000));
        network.add(wire(Bus.DATA, 5, 9, 12));
        for (int i = 0; i < 3; i++) a.outbox.add(new Frame("a", Frame.EVERYONE, "012345" + i, ""));
        network.tick();
        for (int i = 1; i <= 3; i++) {
            network.tick();
            assertEquals(3, b.inbox.size());
            assertEquals(i, c.inbox.size());
        }
        assertEquals(List.of("0123450", "0123451", "0123452"), c.inbox.stream().map(Frame::topic).toList());
    }

    @Test
    void overloadedWiresBurnUnlessABreakerIsWeaker() {
        Box source = power(0, 1), load = power(5, 1);
        source.power = PowerSpec.source(1000);
        load.power = PowerSpec.load(800, 0);
        Wire wire = wire(Bus.POWER, 0, 5, 500);
        network.add(wire);
        for (int i = 1; i < BusNetwork.BURN_TICKS; i++) network.tick();
        assertEquals(List.of(), network.takeBurnt());
        network.tick();
        assertEquals(List.of(wire), network.takeBurnt());
        assertEquals(List.of(), network.takeBurnt());

        network.remove(wire.id());
        Box breaker = new Box(new Port("p", Bus.POWER, Flow.BOTH, Side.UP, 3, 3, 1), new Port("q", Bus.POWER, Flow.BOTH, Side.DOWN, 3, 3, 1));
        breaker.joins = List.of(Join.limited("p", "q", 400));
        network.add(new BlockKey(2, 0, 0), breaker);
        network.add(wire(Bus.POWER, 0, 2, 500));
        network.add(new Wire(UUID.randomUUID(), "wire", Bus.POWER, new PortKey(new BlockKey(2, 0, 0), "q"), new PortKey(new BlockKey(5, 0, 0), "p"), 500, List.of(new Cell(0, 0, 0))));
        for (int i = 0; i < 2 * BusNetwork.BURN_TICKS; i++) network.tick();
        assertEquals(2 * BusNetwork.BURN_TICKS, breaker.overloads);
        assertEquals(List.of(), network.takeBurnt());
    }

    @Test
    void missedTicksAreMadeUpForTogether() {
        Box source = power(0, 1), battery = power(5, 1);
        source.power = PowerSpec.source(1000);
        network.add(wire(Bus.POWER, 0, 5, 500));
        battery.owed = 100;
        for (int i = 0; i < 10; i++) network.tick();
        // Both sides run the extra ticks, so nothing is made from nothing.
        assertEquals(110, battery.steps);
        assertEquals(110, source.steps);
        assertEquals(0, battery.owed);
    }

    @Test
    void radiosNeedTheSameChannelAndRange() {
        Box a = data(0, "a"), near = data(5, "near"), far = data(50, "far"), other = data(6, "other");
        a.radio = near.radio = new Radio(1, 10);
        far.radio = new Radio(1, 100);
        other.radio = new Radio(2, 100);
        a.outbox.add(new Frame("a", Frame.EVERYONE, "hi", ""));
        network.tick();
        network.tick();
        assertEquals(1, near.inbox.size());
        assertEquals(0, far.inbox.size() + other.inbox.size());
    }

    @Test
    void shaftsStandSoThatTheyFitTogether() {
        Box motor = shaft(0, 0, 24), small = shaft(0, 1, 1, 12), beside = shaft(1, 0, 0);
        motor.rotation = new RotationSpec(7, 100, 0);
        for (int i = 0; i < 10; i++) network.tick();
        assertEquals(21, motor.angles.get("a"), 1e-9);
        assertEquals(21, beside.angles.get("b"), 1e-9);
        assertEquals(-42, small.angles.get("a"), 1e-9);

        // Something new takes the angle of what it touches.
        Box late = shaft(2, 0, 0);
        network.tick();
        assertEquals(23.1, late.angles.get("a"), 1e-9);

        // One that turned by itself does as little as it can to fit again.
        network.remove(new BlockKey(1, 0, 0), beside);
        for (int i = 0; i < 100; i++) network.tick();
        assertEquals(23.1, late.angles.get("a"), 1e-9);
        network.add(new BlockKey(1, 0, 0), beside);
        network.tick();
        assertEquals(0, Math.IEEEremainder(motor.angles.get("a") - late.angles.get("a"), 90), 1e-6);
        assertTrue(Math.abs(late.angles.get("a") - 23.1) < 50);
    }

    @Test
    void aGearshiftKeepsTheAngleWhenItReverses() {
        Box motor = shaft(0, 0, 0), shift = shaft(1, 0, 0), after = shaft(2, 0, 0);
        motor.rotation = new RotationSpec(10, 100, 0);
        shift.joins = List.of(Join.loose("a", "b", 1));
        for (int i = 0; i < 9; i++) network.tick();
        assertEquals(27, after.angles.get("a"), 1e-9);
        shift.joins = List.of(Join.loose("a", "b", -1));
        network.add(new BlockKey(1, 0, 0), shift);
        for (int i = 0; i < 9; i++) network.tick();
        assertEquals(54, motor.angles.get("a"), 1e-9);
        assertEquals(0, after.angles.get("a"), 1e-9);
    }

    /** A shaft along x. */
    private Box shaft(int x, int y, int teeth) { return shaft(x, y, 0, teeth); }

    private Box shaft(int x, int y, int z, int teeth) {
        Box box = new Box(new Port("a", Bus.ROTATION, Flow.BOTH, Side.WEST, 3, 3, 0), new Port("b", Bus.ROTATION, Flow.BOTH, Side.EAST, 3, 3, 0));
        box.joins = List.of(Join.gear("a", "b", 1));
        box.teeth = teeth;
        network.add(new BlockKey(x, y, z), box);
        return box;
    }

    private Box power(int x, int grade) {
        Box box = new Box(new Port("p", Bus.POWER, Flow.BOTH, Side.UP, 3, 3, grade));
        network.add(new BlockKey(x, 0, 0), box);
        return box;
    }

    private Box data(int x, String address) {
        Box box = new Box(new Port("p", Bus.DATA, Flow.BOTH, Side.UP, 3, 3, 0));
        box.address = address;
        network.add(new BlockKey(x, 0, 0), box);
        return box;
    }

    private static Wire wire(Bus bus, int fromX, int toX, long capacity) {
        return new Wire(UUID.randomUUID(), "wire", bus, new PortKey(new BlockKey(fromX, 0, 0), "p"), new PortKey(new BlockKey(toX, 0, 0), "p"),
                capacity, List.of(new Cell(fromX * 8 + 3, 8, 3), new Cell(toX * 8 + 3, 8, 3)));
    }

    /** A box that holds and wants water or steam. */
    private static class Vessel extends Box {
        PowerSpec flow = PowerSpec.NONE;
        PowerResult flowed = PowerResult.NONE;
        Pipe pipe;

        Vessel(Pipe pipe, Port... ports) {
            super(ports);
            this.pipe = pipe;
        }

        @Override public Pipe pipe(Bus bus) { return pipe; }
        @Override public PowerSpec flow(String port) { return flow; }
        @Override public void flowed(String port, PowerResult result) { flowed = result; }
    }

    private static Port[] around(Bus bus) { return java.util.Arrays.stream(Side.values()).map(side -> new Port(side.name(), bus, Flow.BOTH, side, 3, 3, 0)).toArray(Port[]::new); }

    /** Pipes along x from 1 on, with a source at 0, a sink at the end and another one on a branch in the middle. */
    @Test
    void pipesShareWhatTheirNarrowestPartLetsThrough() {
        Vessel end = new Vessel(Pipe.vessel(), around(Bus.WATER)), branch = new Vessel(Pipe.vessel(), around(Bus.WATER)), steam = new Vessel(Pipe.vessel(), around(Bus.STEAM));
        end.flow = branch.flow = steam.flow = PowerSpec.load(3000, 0);
        network.add(new BlockKey(0, 0, 0), new Vessel(null, new Port("out", Bus.WATER, Flow.OUT, Side.EAST, 3, 3, 0)) {
            { flow = PowerSpec.source(5000); }
        });
        for (int x = 1; x < 9; x++) network.add(new BlockKey(x, 0, 0), new Vessel(new Pipe(x == 2 ? 1000 : 2000, false), around(Bus.WATER)));
        network.add(new BlockKey(9, 0, 0), end);
        network.add(new BlockKey(5, 1, 0), branch);
        network.add(new BlockKey(5, -1, 0), steam);
        network.tick();
        assertEquals(500, end.flowed.received(), 5);
        assertEquals(1000, end.flowed.received() + branch.flowed.received());
        assertEquals(0, steam.flowed.received());
    }

    @Test
    void aBoilerOnlyTakesWaterUnderPressure() {
        Vessel tank = new Vessel(Pipe.vessel(), around(Bus.WATER)), boiler = new Vessel(Pipe.vessel(), around(Bus.WATER)), pump = new Vessel(null, new Port("out", Bus.WATER, Flow.OUT, Side.WEST, 3, 3, 0));
        tank.flow = PowerSpec.battery(500, 500);
        boiler.flow = PowerSpec.load(100, 0).underPressure();
        network.add(new BlockKey(0, 0, 0), tank);
        network.add(new BlockKey(1, 0, 0), new Vessel(new Pipe(2000, false), around(Bus.WATER)));
        network.add(new BlockKey(2, 0, 0), boiler);
        network.tick();
        assertEquals(0, boiler.flowed.received());
        pump.flow = PowerSpec.source(300).underPressure();
        network.add(new BlockKey(3, 0, 0), pump);
        network.tick();
        assertEquals(100, boiler.flowed.received());
        assertEquals(200, tank.flowed.charged());
    }
}
