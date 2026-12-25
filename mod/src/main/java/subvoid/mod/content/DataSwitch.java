package subvoid.mod.content;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Flow;
import subvoid.api.Frame;
import subvoid.api.Join;
import subvoid.api.Port;
import subvoid.api.Side;
import subvoid.mod.Convert;
import subvoid.mod.wiring.LevelNetwork;

/**
 * Connects data wires, nine on each face. Everything passes through it, and whoever writes a pin and a value to it reaches only what is
 * plugged in there. Its ports are named after their face and pin, as in 1.9.
 */
final class DataSwitch extends MachineBlockEntity {
    /** In the order of their numbers, as someone walks around it to the right, when it faces north. */
    private static final Side[] FACES = {Side.NORTH, Side.WEST, Side.SOUTH, Side.EAST, Side.UP, Side.DOWN};
    /** Pins in a row, and how many cells apart they are. */
    private static final int ROW = 3, STEP = 2;
    private static final int LOOK_TICKS = 20, MAX_WAITING = 64;

    private record Order(String pin, String value) {}

    /** Names of the machines behind each pin in use. */
    private Map<String, List<String>> plugged = Map.of();
    private final Deque<Order> waiting = new ArrayDeque<>();
    /** What it last sent to each pin. */
    private final Map<String, String> sent = new HashMap<>();
    private int next;

    DataSwitch(BlockPos pos, BlockState state) { super(pos, state); }

    /** Every pin when it faces north. Someone who looks at a face reads them like a page. For the top and bottom they stand in front of face 1. */
    static Port[] pins() {
        List<Port> pins = new ArrayList<>();
        for (int face = 0; face < FACES.length; face++) for (int i = 0; i < ROW * ROW; i++) {
            Side side = FACES[face];
            int column = 1 + STEP * (i % ROW), row = 1 + STEP * (i / ROW), back = 7 - column;
            pins.add(new Port(face + 1 + "." + (i + 1), Bus.DATA, Flow.BOTH, side, side == Side.WEST || side == Side.SOUTH ? column : back, side == Side.DOWN ? row : 7 - row, 0));
        }
        return pins.toArray(Port[]::new);
    }

    @Override public List<Join> joins() { return ports().stream().skip(1).map(port -> Join.direct(ports().getFirst().name(), port.name())).toList(); }

    /** How many pins are in use. */
    @Override protected String state() { return String.valueOf(plugged.size()); }

    /** Takes a pin and a value. Wall switches talk to every machine at once, and that is not for this one. */
    @Override
    public void receive(String port, Frame frame) {
        String[] order = frame.body().split(" ", 2);
        if (frame.topic().equals(Frame.SET) && frame.to().equals(address()) && order.length == 2 && waiting.size() < MAX_WAITING) waiting.add(new Order(order[0], order[1]));
    }

    @Override
    protected void run(Outbox outbox) {
        if (level.getGameTime() % LOOK_TICKS == 0 || !waiting.isEmpty()) look();
        for (Order order; (order = waiting.poll()) != null; ) {
            List<String> there = plugged.get(order.pin);
            if (there == null) continue;
            for (String machine : there) outbox.send(order.pin, new Frame(address(), machine, Frame.SET, order.value));
            sent.put(order.pin, order.value);
        }
        // One pin at a time, so that this fits through a wire next to everything else
        if (plugged.isEmpty() || level.getGameTime() % Math.max(1, LOOK_TICKS / plugged.size()) != 0) return;
        String pin = List.copyOf(plugged.keySet()).get(next++ % plugged.size());
        outbox.send(pin, new Frame(address(), Frame.EVERYONE, Frame.PIN, pin + " " + plugged.get(pin).getFirst()));
    }

    /** Finds out what is plugged in. */
    private void look() {
        LevelNetwork network = LevelNetwork.of((ServerLevel) level);
        Map<String, List<String>> now = new TreeMap<>();
        network.bus.plugged(Convert.key(worldPosition)).forEach((pin, blocks) -> now.put(pin, blocks.stream().map((BlockKey at) -> network.bus.machine(at).address()).toList()));
        plugged = now;
        sent.keySet().retainAll(now.keySet());
        active(!now.isEmpty());
    }

    /** What it last sent to a pin, or null. */
    @Nullable String sent(String pin) { return sent.get(pin); }

    @Override public String reading() { return plugged.size() + " of " + ports().size() + " pins in use"; }
}
