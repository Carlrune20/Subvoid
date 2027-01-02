package subvoid.mod.content;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.api.Frame;
import subvoid.api.Machine;
import subvoid.api.PortKey;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.mod.Convert;
import subvoid.mod.wiring.LevelNetwork;
import subvoid.sim.net.Net;
import subvoid.sim.net.Packet;
import subvoid.sim.shell.Absent;

/**
 * Links the router that it is wired to with those of other places, as far as {@link Directory#RANGE}. It needs open sky. Only what routers say goes
 * through it. For places that are not loaded it answers itself, with what the world knows about them.
 *
 * <p>Dishes only talk to others on the same network, and pass on what they hear there, so that a network is as large as the chain of its dishes. Whoever knows its name
 * can join it. Those without a network have one together.
 */
public final class Dish extends MachineBlockEntity {
    /** Finds places that nobody visited yet, and tells the world's directory about them. */
    public static BiConsumer<ServerLevel, BlockPos> surveyor = (level, pos) -> {};

    /** Setting with the name of its network. */
    public static final String NETWORK = "network";

    private static final long DEMAND = 100_000;
    private static final int LOOK_TICKS = 20, REPAIR_TICKS = 200, ROUTE_TICKS = 5, MAX_WAITING = 64;
    /** Bytes that come down each tick. */
    private static final int BANDWIDTH = 192;
    /** Ticks after which a silent router is gone, and what was behind it. */
    private static final int SILENCE = 200, OLD = 1200;
    private static final String NAMES = "[A-Za-z0-9][A-Za-z0-9_-]{0,23}|-", NONE = "-";

    /** A place that is not loaded. */
    private record Far(String name, Absent answers, List<Net.Route> nets, int version) {}

    /** Who last carried something from a router, and when. The way is a dish, or null for a place that is not loaded. */
    private record Way(Dish dish, long when) {}

    private record Heard(Net.Route route, long when) {}

    private boolean powered, clear = true, sky;
    private int damaged, next;
    /** Other dishes that work. */
    private List<Dish> others = List.of();
    private final Map<BlockPos, Far> far = new TreeMap<>();
    /** Routers in other places, by their name. */
    private final Map<String, Way> ways = new HashMap<>();
    /** What the routers on its own wires lead to. */
    private final Map<String, Heard> behind = new TreeMap<>();
    private final Deque<Frame> waiting = new ArrayDeque<>();

    Dish(BlockPos pos, BlockState state) { super(pos, state); }

    @Override public PowerSpec power(String port) { return port.equals("power") ? PowerSpec.load(DEMAND, 1) : PowerSpec.NONE; }
    @Override public void powered(String port, PowerResult result) { if (port.equals("power")) powered = result.received() * 2 >= DEMAND; }
    /** How many places it reaches. */
    @Override protected String state() { return String.valueOf(active() ? others.size() + far.size() : 0); }
    @Override public void pulse(double strength) { damaged = REPAIR_TICKS; }
    /** Whether it has power and can talk. */
    public boolean works() { return active(); }

    /** The name of its network, or nothing. */
    public String network() { return setting(NETWORK); }

    @Override public Set<String> settingNames() { return Set.of(NAME, NETWORK); }

    @Override public boolean reaches(String address) { return active() && ways.containsKey(address); }

    @Override
    public void receive(String port, Frame frame) {
        if (frame.topic().equals(Frame.SET) && frame.to().equals(address())) {
            join(frame.body().strip());
            return;
        }
        boolean everyone = frame.to().equals(Frame.EVERYONE);
        // What another dish on the same wires brought here does not go up again
        if (!active() || !Net.TOPICS.contains(frame.topic()) || ways.containsKey(frame.from()) || !everyone && !ways.containsKey(frame.to())) return;
        long now = level.getGameTime();
        if (frame.topic().equals(Net.ROUTE)) {
            Net.Route route = Net.told(frame.body());
            if (route != null) behind.put(route.net().toString(), new Heard(route, now));
        }
        if (everyone) {
            for (Dish other : others) if (!other.isRemoved()) other.arrive(this, frame);
            return;
        }
        Way way = ways.get(frame.to());
        if (way.dish != null) way.dish.arrive(this, frame);
        else for (Far place : far.values()) if (place.name.equals(frame.to()) && frame.topic().equals(Packet.TOPIC)) {
            Packet packet = Packet.parse(frame.body());
            if (packet != null) place.answers.heard(packet, answer -> bring(new Frame(place.name, frame.from(), Packet.TOPIC, answer.toString())));
        }
    }

    /** Goes to another network, or to the one without a name. */
    private void join(String network) {
        if (!network.matches(NAMES) || network.equals(network())) return;
        configure(NETWORK, network.equals(NONE) ? "" : network);
        ways.clear();
        far.clear();
        others = List.of();
        waiting.clear();
    }

    /** Takes what another dish sends. */
    private void arrive(Dish from, Frame frame) {
        if (!active()) return;
        ways.put(frame.from(), new Way(from, level.getGameTime()));
        bring(frame);
    }

    private void bring(Frame frame) { if (waiting.size() < MAX_WAITING) waiting.add(frame); }

    @Override
    protected void run(Outbox outbox) {
        if (damaged > 0) damaged--;
        long now = level.getGameTime();
        ServerLevel server = (ServerLevel) level;
        if ((now + worldPosition.hashCode()) % LOOK_TICKS == 0) look(server, now);
        boolean on = powered && clear && sky && damaged == 0;
        active(on);
        if (!on) {
            waiting.clear();
            ways.clear();
            far.clear();
            return;
        }
        for (Far place : far.values()) place.answers.tick();
        if (now % ROUTE_TICKS == 0) announce();
        for (int left = BANDWIDTH; !waiting.isEmpty() && left > 0; ) {
            left -= waiting.peek().size();
            outbox.send("data", waiting.poll());
        }
        // Routers only tell others about their networks if one is there
        if (now % LOOK_TICKS == 0) outbox.send("data", new Frame(address(), Frame.EVERYONE, Net.GATE, Net.NOTHING));
    }

    private void look(ServerLevel server, long now) {
        clear = !Devices.jammed(server, worldPosition);
        sky = server.canSeeSky(worldPosition.above());
        if (!active()) return;
        surveyor.accept(server, worldPosition);
        Directory directory = Directory.of(server);
        behind.values().removeIf(heard -> now - heard.when > OLD);
        directory.dish(worldPosition, network(), behind.values().stream().map(Heard::route).toList());
        ways.values().removeIf(way -> now - way.when > SILENCE);
        var bus = LevelNetwork.of(server).bus;
        var near = bus.connected(new PortKey(Convert.key(worldPosition), "data"));
        Map<BlockPos, Dish> here = new HashMap<>();
        for (Machine machine : bus.machines()) if (machine instanceof Dish dish && dish.active() && dish.network().equals(network())) here.put(dish.worldPosition, dish);
        List<BlockPos> reached = directory.reached(worldPosition, pos -> here.containsKey(pos) || directory.absent(server, pos));
        others = reached.stream().map(here::get).filter(dish -> dish != null && !near.contains(Convert.key(dish.worldPosition))).toList();
        List<BlockPos> absent = reached.stream().filter(pos -> !here.containsKey(pos) && !directory.behind(pos).isEmpty()).toList();
        far.keySet().retainAll(absent);
        for (BlockPos pos : absent) {
            Far before = far.get(pos);
            if (before == null || before.version != directory.version() && !before.answers.busy()) far.put(pos, new Far("sky-" + Router.number(pos), directory.answers(pos), directory.behind(pos), directory.version()));
            ways.put(far.get(pos).name, new Way(null, now));
            bring(new Frame(far.get(pos).name, Frame.EVERYONE, Net.GATE, Net.NOTHING));
        }
    }

    /** Tells its router about one network in a place that is not loaded. */
    private void announce() {
        List<Frame> all = new ArrayList<>();
        for (Far place : far.values()) for (Net.Route route : place.nets) all.add(new Frame(place.name, Frame.EVERYONE, Net.ROUTE, Net.tell(route, route.steps())));
        if (!all.isEmpty()) bring(all.get(next++ % all.size()));
    }

    @Override
    protected void broken() { if (level instanceof ServerLevel server) Directory.of(server).forget(worldPosition); }

    @Override
    public String reading() { return !powered ? "no power" : !sky ? "needs open sky" : damaged > 0 ? "knocked out" : !clear ? "jammed" : (network().isEmpty() ? "" : "network " + network() + ", ") + "reaches " + (others.size() + far.size()) + " places"; }
}
