package subvoid.sim.net;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import subvoid.api.Frame;

/**
 * What a computer knows about networks: its address, who is near it, and the way to everyone else. A router has several ports
 * with a subnet on each, passes packets on between them, gives out addresses and knows names.
 *
 * <p>Machines on one network still send each other plain frames by name. Whatever goes to an address, or to a name with a dot in it,
 * travels as a {@link Packet}, and arrives as a frame from the address of its sender.
 */
public final class Net {
    /** Sends a frame from one of the ports. */
    public interface Line {
        void send(String port, Frame frame);
    }

    /** A subnet that someone further away leads to. @param place where that is, or nothing if it is in the same place */
    public record Route(Subnet net, int steps, String via, String port, String area, String place) {}

    /** A computer that a router gave an address to, or that told it its own. */
    public record Lease(String name, Ip ip) {}

    public static final String TRACE = "trace", HOP = "hop", GATE = "gate", ROUTE = "route", NAME = "name", NAMED = "named", NOTHING = "-";
    private static final String LEASE = "lease", WHO = "who", HERE = "here", NETS = "nets", NETWORK = "net";
    /** Topics of the frames that it takes. */
    public static final Set<String> TOPICS = Set.of(Packet.TOPIC, GATE, LEASE, WHO, HERE, ROUTE);
    /** Topics that only make sense across routers, and never reach the computer. */
    private static final Set<String> INNER = Set.of(TRACE, HOP, NAME, NAMED, NETS, NETWORK);

    /** In ticks: how often routers call, when one that is silent is gone, how often computers call back, and how long the way to someone is known. */
    private static final int CALL = 20, SILENCE = 90, REPORT = 400, KNOWN = 1200, ROUTE_TICKS = 10, ROUTE_SILENCE = 1200, ROUTE_OLD = 400, HOLD = 40;
    private static final int MAX_HELD = 8, MAX_STEPS = 8, MAX_KNOWN = 256;
    /** Addresses that routers give out in a usual subnet, counted from its first. The others are free for those who choose their own. */
    private static final int LEASE_FROM = 100, LEASE_TO = 199;

    private static final class Known<T> {
        final T what;
        int age;

        Known(T what) { this.what = what; }
    }

    private record Held(Packet packet, int until) {}

    /** One port, and the subnet that is on it. */
    private static final class Leg {
        final String port;
        Address own;
        String area = "";
        /** Names of computers, by their address. */
        final Map<Ip, Known<String>> near = new HashMap<>();
        /** Packets for computers that did not say yet where they are. */
        final Map<Ip, Deque<Held>> held = new HashMap<>();
        /** Other routers on it, and how long they are silent. */
        final Map<String, Known<Ip>> routers = new TreeMap<>();

        Leg(String port) { this.port = port; }
    }

    private final Line line;
    /** Gets what other computers sent to this one. */
    private final Consumer<Frame> taken;
    private final Map<String, Leg> legs = new LinkedHashMap<>();
    private boolean routes;
    private String self = "", place = "";
    private int time;

    // A computer that is no router
    private Address chosen;
    private String gate;
    /** The address of that router. */
    private Address offered;
    private int gateSilent, reported;
    /** Addresses of names with a dot, and those it asked for lately. */
    private final Map<String, Known<Ip>> names = new HashMap<>();
    private final Map<String, Deque<Held>> asked = new HashMap<>();
    private final Set<String> unknown = new HashSet<>();

    // A router
    private final Map<Subnet, Known<Route>> far = new LinkedHashMap<>();
    private final Map<String, Lease> leases = new TreeMap<>();
    /** The port where it last heard a machine. */
    private final Map<String, String> where = new HashMap<>();
    private Firewall firewall = new Firewall("", name -> null);
    private final Set<String> refused = new HashSet<>();
    private Consumer<String> log = text -> {};
    private int next, leaseChanges;

    // What it was asked to find out
    private final TreeMap<Integer, String> hops = new TreeMap<>();
    private final Map<String, Route> networks = new LinkedHashMap<>();

    public Net(Line line, Consumer<Frame> taken) {
        this.line = line;
        this.taken = taken;
        legs.put("data", new Leg("data"));
    }

    /** Makes it a router with these ports. */
    public void router(List<String> ports) {
        routes = true;
        legs.clear();
        for (String port : ports) legs.put(port, new Leg(port));
    }

    public boolean router() { return routes; }

    /** Its name on the wires. */
    public void self(String self) { this.self = self; }

    /** Forgets everything but how it was set up. */
    public void reset() {
        for (Leg leg : legs.values()) {
            leg.near.clear();
            leg.held.clear();
            leg.routers.clear();
            if (!routes) leg.own = chosen;
        }
        gate = null;
        names.clear();
        asked.clear();
        unknown.clear();
        far.clear();
        where.clear();
        refused.clear();
        hops.clear();
        networks.clear();
        time = 0;
    }

    // Settings

    /** Chooses an address, or takes what a router gives it if this is null. */
    public void choose(Address address) {
        if (address == null ? chosen == null : address.equals(chosen)) return;
        chosen = address;
        Leg leg = leg();
        leg.own = address;
        leg.near.clear();
        gate = null;
    }

    /**
     * What is in the file with the subnets of a router: a line with {@code place} and a name, and a port, an address and a name on each other one. A port that only leads to other
     * routers can have {@link #NOTHING} for its address. Returns the lines that say nothing. */
    public List<String> subnets(String text) {
        List<String> mistakes = new ArrayList<>();
        place = "";
        Map<String, Address> now = new HashMap<>();
        Map<String, String> areas = new HashMap<>();
        for (String line : text.lines().map(line -> line.replaceFirst("#.*", "").strip()).filter(line -> !line.isEmpty()).toList()) {
            String[] words = line.split("\\s+");
            Address address = words.length < 2 ? null : Address.parse(words[1]);
            if (words.length == 2 && words[0].equals("place") && named(words[1])) place = words[1];
            else if ((address != null || words.length > 1 && words[1].equals(NOTHING)) && legs.containsKey(words[0]) && words.length <= 3 && (words.length == 2 || named(words[2]))) {
                now.put(words[0], address);
                areas.put(words[0], words.length == 3 ? words[2] : "net" + words[0]);
            } else mistakes.add(line);
        }
        for (Leg leg : legs.values()) {
            Address address = now.get(leg.port);
            if (address == null || !address.equals(leg.own)) leg.near.clear();
            leg.own = address;
            leg.area = areas.getOrDefault(leg.port, "");
        }
        return mistakes;
    }

    private static boolean named(String word) { return word.matches("[A-Za-z0-9_-]{1,24}"); }

    /** The subnet of a router that has this name, or null. */
    public Subnet area(String name) { return legs.values().stream().filter(leg -> leg.own != null && leg.area.equals(name)).map(leg -> leg.own.subnet()).findFirst().orElse(null); }

    public void firewall(Firewall firewall) { this.firewall = firewall; }

    public void log(Consumer<String> log) { this.log = log; }

    /** Addresses that a router knows, by the port they are on and the names of the computers. */
    public Map<String, Lease> leases() { return leases; }

    /** Goes up each time those change. */
    public int leaseChanges() { return leaseChanges; }

    public String place() { return place; }

    // What people can see

    /** The address of a computer that is no router, or null while it has none. */
    public Address address() { return leg().own; }

    public Address address(String port) { return legs.get(port).own; }

    public String area(int port) { return List.copyOf(legs.values()).get(port).area; }

    public List<String> ports() { return List.copyOf(legs.keySet()); }

    /** The name of the router it uses, or null. */
    public String gate() { return gate; }

    /** What the router calls this network, or nothing. */
    public String area() { return leg().area; }

    public List<Route> routes() { return far.values().stream().map(known -> known.what).toList(); }

    /** Whether an address is its own. */
    public boolean own(Ip ip) { return legs.values().stream().anyMatch(leg -> leg.own != null && leg.own.ip().equals(ip)); }

    private Leg leg() { return legs.values().iterator().next(); }

    // Sending

    /** Sends a frame to a machine on its own network, or to an address or a name somewhere else. */
    public void send(Frame frame) {
        String to = frame.to();
        Ip ip = Ip.parse(to);
        if (ip == null && far(to)) {
            ip = known(to);
            if (ip == null) {
                ask(to, new Packet(new Ip(0), new Ip(0), Packet.MOST, frame.topic(), frame.body()));
                return;
            }
        }
        if (ip != null) send(ip, frame.topic(), frame.body());
        else if (!routes) line.send(leg().port, frame);
        else if (where.containsKey(to)) line.send(where.get(to), frame);
        else legs.keySet().forEach(port -> line.send(port, frame));
    }

    /** Whether a name means a computer behind a router. Places of machines have commas in them. */
    public static boolean far(String name) { return name.matches("[A-Za-z0-9_-]+(\\.[A-Za-z0-9_-]+){1,2}"); }

    /** The address of a name with a dot, or null if it does not know it yet. */
    public Ip known(String name) { return names.containsKey(name) ? names.get(name).what : null; }

    /** Whether the router said that there is nobody with this name. */
    public boolean unknown(String name) { return unknown.contains(name); }

    private void send(Ip to, String topic, String body) {
        Ip from = from(to);
        if (from != null) pass(new Packet(from, to, Packet.MOST, topic, body));
    }

    /** Which of its addresses others should answer to. */
    private Ip from(Ip to) {
        Leg direct = direct(to);
        if (direct != null) return direct.own.ip();
        Route route = route(to);
        if (route != null && legs.get(route.port).own != null) return legs.get(route.port).own.ip();
        return legs.values().stream().filter(leg -> leg.own != null).map(leg -> leg.own.ip()).findFirst().orElse(null);
    }

    private Leg direct(Ip to) { return legs.values().stream().filter(leg -> leg.own != null && leg.own.subnet().contains(to)).findFirst().orElse(null); }

    private Route route(Ip to) { return far.values().stream().map(known -> known.what).filter(route -> route.net.contains(to)).max(Comparator.comparingInt(route -> route.net.length())).orElse(null); }

    /** Sends a packet on its way. */
    private void pass(Packet packet) {
        Leg direct = direct(packet.to());
        if (direct != null) {
            if (packet.to().equals(direct.own.subnet().everyone())) frame(direct, Frame.EVERYONE, Packet.TOPIC, packet.toString());
            else if (direct.near.containsKey(packet.to())) frame(direct, direct.near.get(packet.to()).what, Packet.TOPIC, packet.toString());
            else hold(direct, packet);
            return;
        }
        Route route = route(packet.to());
        if (route != null) line.send(route.port, new Frame(self, route.via, Packet.TOPIC, packet.toString()));
        else if (!routes && gate != null) frame(leg(), gate, Packet.TOPIC, packet.toString());
    }

    private void frame(Leg leg, String to, String topic, String body) { line.send(leg.port, new Frame(self, to, topic, body)); }

    private void hold(Leg leg, Packet packet) {
        Deque<Held> held = leg.held.get(packet.to());
        if (held == null) {
            if (leg.held.size() >= MAX_KNOWN) return;
            leg.held.put(packet.to(), held = new ArrayDeque<>());
            frame(leg, Frame.EVERYONE, WHO, packet.to().toString());
        }
        if (held.size() < MAX_HELD) held.add(new Held(packet, time + HOLD));
    }

    private void near(Leg leg, Ip ip, String name) {
        if (leg.near.size() < MAX_KNOWN || leg.near.containsKey(ip)) leg.near.put(ip, new Known<>(name));
        Deque<Held> held = leg.held.remove(ip);
        if (held != null) held.forEach(each -> frame(leg, name, Packet.TOPIC, each.packet.toString()));
    }

    /** Asks for the address of a name. @param packet what goes there once it is known, or null */
    private void ask(String name, Packet packet) {
        Deque<Held> held = asked.get(name);
        if (held == null) {
            if (asked.size() >= MAX_KNOWN) return;
            asked.put(name, held = new ArrayDeque<>());
            unknown.remove(name);
            if (routes) lookup(new Packet(from(new Ip(0)) == null ? new Ip(0) : from(new Ip(0)), new Ip(0), Packet.MOST, NAME, name));
            else if (gate != null && address() != null) frame(leg(), gate, Packet.TOPIC, new Packet(address().ip(), offered.ip(), Packet.MOST, NAME, name).toString());
        }
        if (packet != null && held.size() < MAX_HELD) held.add(new Held(packet, time + HOLD));
    }

    private void named(String name, Ip ip) {
        Deque<Held> held = asked.remove(name);
        if (ip == null) {
            if (unknown.size() < MAX_KNOWN) unknown.add(name);
            return;
        }
        if (names.size() < MAX_KNOWN) names.put(name, new Known<>(ip));
        if (held != null) held.forEach(each -> send(ip, each.packet.topic(), each.packet.body()));
    }

    // Finding out

    /** Starts to look for the routers on the way to an address or a name. */
    public void trace(String to, int step) {
        if (step == 1) hops.clear();
        Ip ip = Ip.parse(to) == null ? known(to) : Ip.parse(to);
        if (ip == null) ask(to, null);
        else if (from(ip) != null) pass(new Packet(from(ip), ip, step, TRACE, String.valueOf(step)));
    }

    /** Who answered to each step of the last trace. The last one ends in a dot. */
    public Map<Integer, String> hops() { return hops; }

    /** Asks its router which networks there are. */
    public void survey() {
        networks.clear();
        if (!routes && gate != null && address() != null) frame(leg(), gate, Packet.TOPIC, new Packet(address().ip(), offered.ip(), Packet.MOST, NETS, NOTHING).toString());
    }

    public List<Route> networks() { return routes ? all() : List.copyOf(networks.values()); }

    /** Every network that a router can reach, its own first. */
    private List<Route> all() {
        List<Route> all = new ArrayList<>();
        for (Leg leg : legs.values()) if (leg.own != null) all.add(new Route(leg.own.subnet(), 0, self, leg.port, leg.area, ""));
        all.addAll(routes());
        return all;
    }

    // Hearing

    /** Takes a frame with one of its topics. */
    public void heard(String port, Frame frame) {
        Leg leg = legs.get(port);
        if (leg == null || frame.from().equals(self)) return;
        meet(port, frame.from());
        if (!frame.to().equals(self) && !frame.to().equals(Frame.EVERYONE)) return;
        switch (frame.topic()) {
            case GATE -> called(leg, frame);
            case LEASE -> lease(leg, frame);
            case WHO -> { if (leg.own != null && frame.body().equals(leg.own.ip().toString())) frame(leg, frame.from(), HERE, frame.body()); }
            case HERE -> {
                Ip ip = Ip.parse(frame.body());
                if (ip != null) near(leg, ip, frame.from());
            }
            case ROUTE -> { if (routes) learn(leg, frame); }
            case Packet.TOPIC -> {
                Packet packet = Packet.parse(frame.body());
                if (packet != null) take(leg, frame.from(), packet);
            }
            default -> {}
        }
    }

    /** Remembers where a machine is, if this is a router. */
    public void meet(String port, String name) { if (routes && (where.size() < 4 * MAX_KNOWN || where.containsKey(name))) where.put(name, port); }

    /** A router says that it is there. */
    private void called(Leg leg, Frame frame) {
        String[] words = frame.body().split(" ");
        Address address = Address.parse(words[0]);
        leg.routers.put(frame.from(), new Known<>(address == null ? new Ip(0) : address.ip()));
        if (routes || address == null || gate != null && !gate.equals(frame.from())) return;
        // One that chose its own address only uses a router of its own subnet
        if (chosen != null && !chosen.subnet().equals(address.subnet())) return;
        boolean fresh = gate == null;
        gate = frame.from();
        offered = address;
        gateSilent = 0;
        near(leg, address.ip(), gate);
        leg.area = words.length > 1 ? words[1] : "";
        if (chosen == null && leg.own != null && !leg.own.subnet().equals(address.subnet())) leg.own = null;
        if (!fresh && leg.own != null && reported++ < REPORT / CALL) return;
        reported = 0;
        names.clear();
        frame(leg, gate, LEASE, leg.own == null ? NOTHING : leg.own.ip().toString());
    }

    private void lease(Leg leg, Frame frame) {
        Ip ip = Ip.parse(frame.body());
        if (!routes) {
            if (frame.from().equals(gate) && ip != null && chosen == null && offered.subnet().usable(ip)) leg.own = new Address(ip, offered.subnet());
            return;
        }
        if (leg.own == null) return;
        Subnet subnet = leg.own.subnet();
        String name = frame.from(), key = leg.port + " " + name;
        Lease before = leases.get(key);
        if (ip == null || !subnet.usable(ip) || taken(ip, name)) ip = before != null && subnet.usable(before.ip) && !taken(before.ip, name) ? before.ip : free(subnet, name, each -> !taken(each, name));
        if (ip == null) return;
        near(leg, ip, name);
        if (before == null || !before.ip.equals(ip)) {
            leases.put(key, new Lease(name, ip));
            leaseChanges++;
        }
        frame(leg, name, LEASE, ip.toString());
    }

    private boolean taken(Ip ip, String name) { return own(ip) || leases.values().stream().anyMatch(lease -> lease.ip.equals(ip) && !lease.name.equals(name)); }

    /** An address that nobody has. The same name gets the same one where that is possible. */
    public static Ip free(Subnet subnet, String name, Predicate<Ip> free) {
        int from = subnet.size() > LEASE_TO ? LEASE_FROM : 2, count = (subnet.size() > LEASE_TO ? LEASE_TO : subnet.size() - 2) - from + 1;
        if (count <= 0) return null;
        int start = Math.floorMod(name.hashCode(), count);
        return IntStream.range(0, count).mapToObj(i -> subnet.first().plus(from + (start + i) % count)).filter(free).findFirst().orElse(null);
    }

    private void take(Leg leg, String via, Packet packet) {
        if (leg.own != null && leg.own.subnet().contains(packet.from()) && !via.equals(gate)) near(leg, packet.from(), via);
        boolean everyone = leg.own != null && packet.to().equals(leg.own.subnet().everyone()), mine = own(packet.to()) || everyone;
        if (!mine && !routes) return;
        // What stays on one subnet never needs a router, so rules are not about that
        boolean crosses = leg.own == null || !leg.own.subnet().contains(packet.to());
        if (routes && crosses && !firewall.passes(packet)) {
            if (refused.size() < MAX_KNOWN && refused.add(packet.from() + " " + packet.to())) log.accept("refused " + packet.from() + " to " + packet.to());
            return;
        }
        if (routes && packet.topic().equals(NAME)) {
            lookup(packet);
            return;
        }
        if (mine) {
            arrive(packet);
            return;
        }
        Packet passed = packet.passed();
        if (passed.left() > 0) pass(passed);
        else if (packet.topic().equals(TRACE) && from(packet.from()) != null) pass(packet.answer(from(packet.from()), HOP, packet.body()));
    }

    private void arrive(Packet packet) {
        if (!INNER.contains(packet.topic())) {
            taken.accept(new Frame(packet.from().toString(), self, packet.topic(), packet.body()));
            return;
        }
        String[] words = packet.body().split(" ");
        switch (packet.topic()) {
            case TRACE -> pass(packet.answer(from(packet.from()), HOP, packet.body() + " ."));
            case HOP -> { if (words[0].matches("[1-9]")) hops.put(Integer.parseInt(words[0]), packet.from() + (words.length > 1 ? "." : "")); }
            case NAMED -> { if (words.length == 2) named(words[0], Ip.parse(words[1])); }
            case NETS -> { if (routes) all().forEach(route -> pass(packet.answer(from(packet.from()), NETWORK, tell(route, route.steps)))); }
            case NETWORK -> {
                Route route = route(words, "", "");
                if (route != null && networks.size() < MAX_KNOWN) networks.put(route.net.toString(), route);
            }
            default -> {}
        }
    }

    /** Finds the address for a name, or the router that knows it. */
    private void lookup(Packet question) {
        String[] parts = question.body().split("\\.");
        if (parts.length < 2) return;
        String area = parts[1], there = parts.length > 2 && !parts[2].equals(place) ? parts[2] : "";
        Subnet own = there.isEmpty() ? area(area) : null;
        if (own != null) {
            Lease lease = leases.values().stream().filter(each -> each.name.equals(parts[0]) && own.contains(each.ip)).findFirst().orElse(null);
            tell(question, lease != null ? lease.ip : parts[0].equals(self) ? direct(own.first()).own.ip() : null);
            return;
        }
        Route route = routes().stream().filter(each -> each.place.equals(there) && (each.area.equals(area) || each.area.equals(NOTHING))).findFirst().orElse(null);
        if (route == null) tell(question, null);
        // Each router on the way looks for itself
        else if (question.left() > 1) pass(new Packet(question.from(), route.net.first().plus(1), question.left() - 1, NAME, question.body()));
    }

    private void tell(Packet question, Ip ip) {
        if (own(question.from()) || question.from().bits() == 0) named(question.body(), ip);
        else if (from(question.from()) != null) pass(question.answer(from(question.from()), NAMED, question.body() + " " + (ip == null ? NOTHING : ip)));
    }

    // Routes. Routers tell each other what they reach, and how many routers are on the way

    /** What routers tell each other about a subnet. */
    public static String tell(Route route, int steps) { return route.net + " " + steps + " " + (route.area.isEmpty() ? NOTHING : route.area) + " " + (route.place.isEmpty() ? NOTHING : route.place); }

    /** Reads that again. Null if it says nothing. */
    public static Route told(String text) { return route(text.split(" "), "", ""); }

    private static Route route(String[] words, String via, String port) {
        Subnet net = words.length < 4 ? null : Subnet.parse(words[0]);
        return net == null || !words[1].matches("[0-9]") ? null : new Route(net, Integer.parseInt(words[1]), via, port, words[2], words[3].equals(NOTHING) ? "" : words[3]);
    }

    private void learn(Leg leg, Frame frame) {
        Route told = route(frame.body().split(" "), frame.from(), leg.port);
        if (told == null || told.steps > MAX_STEPS || legs.values().stream().anyMatch(each -> each.own != null && each.own.subnet().equals(told.net))) return;
        Known<Route> before = far.get(told.net);
        String here = told.place.equals(place) ? "" : told.place;
        if (before == null ? far.size() < MAX_KNOWN : before.what.via.equals(told.via) || told.steps < before.what.steps || before.age > ROUTE_OLD) far.put(told.net, new Known<>(new Route(told.net, told.steps, told.via, told.port, told.area, here)));
    }

    /** Passes on one route to the other routers on each port. */
    private void spread() {
        List<Route> all = all();
        if (all.isEmpty()) return;
        Route route = all.get(next++ % all.size());
        // What others told it does not go back to where it came from, or two routers would lead packets in circles after one of them lost its way
        for (Leg leg : legs.values()) if (!leg.routers.isEmpty() && (route.steps == 0 || !leg.port.equals(route.port)) && route.steps < MAX_STEPS)
            frame(leg, Frame.EVERYONE, ROUTE, tell(new Route(route.net, route.steps, route.via, route.port, route.area, route.place.isEmpty() ? place : route.place), route.steps + 1));
    }

    public void tick() {
        time++;
        for (Leg leg : legs.values()) {
            leg.near.values().removeIf(known -> ++known.age > KNOWN);
            leg.routers.values().removeIf(known -> ++known.age > SILENCE);
            leg.held.values().removeIf(held -> held.isEmpty() || held.peek().until < time);
        }
        names.values().removeIf(known -> ++known.age > KNOWN);
        asked.values().removeIf(held -> held.isEmpty() ? time % HOLD == 0 : held.peek().until < time);
        if (time % KNOWN == 0) {
            refused.clear();
            unknown.clear();
        }
        if (!routes) {
            if (gate != null && ++gateSilent > SILENCE) {
                gate = null;
                leg().area = "";
                if (chosen == null) leg().own = null;
            }
            return;
        }
        firewall.tick();
        far.values().removeIf(known -> ++known.age > ROUTE_SILENCE || !legs.get(known.what.port).routers.containsKey(known.what.via));
        if (time % CALL == 1) for (Leg leg : legs.values()) frame(leg, Frame.EVERYONE, GATE, leg.own == null ? NOTHING : leg.own + " " + leg.area);
        if (time % ROUTE_TICKS == 0) spread();
    }
}
