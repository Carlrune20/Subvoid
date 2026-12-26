package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import subvoid.api.Frame;
import subvoid.sim.net.Firewall;
import subvoid.sim.net.Ip;
import subvoid.sim.net.Net;
import subvoid.sim.net.Packet;
import subvoid.sim.net.Subnet;

/**
 * Answers for the computers of a place that is not loaded. They take mail and hand out what they share, from what is known about
 * them. Nobody can log in to them.
 */
public final class Absent {
    /** What is known about one computer. */
    public interface Host {
        String name();

        Ip ip();

        /** Whether it is more than a microcontroller. */
        boolean system();

        Map<String, String> shared();

        List<String> mailboxes();

        /** Keeps a letter until the computer is there. */
        void keep(String user, String from, String text);
    }

    /** @param host who answers */
    private record Talk(Host host, Stream stream) {}

    private static final int MOST = 16;

    private final String place;
    private final Map<Subnet, String> areas;
    private final List<Firewall> firewalls;
    private final Iterable<? extends Host> hosts;
    private final List<Talk> talks = new ArrayList<>();
    private Consumer<Packet> out = packet -> {};

    /** @param firewalls the rules of all its routers */
    public Absent(String place, Map<Subnet, String> areas, List<String> firewalls, Iterable<? extends Host> hosts) {
        this.place = place;
        this.areas = areas;
        this.hosts = hosts;
        this.firewalls = firewalls.stream().map(text -> new Firewall(text, name -> areas.entrySet().stream().filter(area -> area.getValue().equals(name)).map(Map.Entry::getKey).findFirst().orElse(null))).toList();
    }

    /** Whether someone is talking to it. */
    public boolean busy() { return !talks.isEmpty(); }

    public String place() { return place; }

    public Map<Subnet, String> areas() { return areas; }

    public boolean has(Ip ip) { return areas.keySet().stream().anyMatch(net -> net.contains(ip)); }

    /** Takes a packet for someone there. @param out carries the answers */
    public void heard(Packet packet, Consumer<Packet> out) {
        this.out = out;
        if (packet.topic().equals(Net.NAME)) {
            String[] parts = packet.body().split("\\.");
            String found = Net.NOTHING;
            for (Host host : hosts) if (parts.length > 1 && host.name().equals(parts[0]) && areas.entrySet().stream().anyMatch(area -> area.getValue().equals(parts[1]) && area.getKey().contains(host.ip()))) found = host.ip().toString();
            out.accept(packet.answer(packet.to(), Net.NAMED, packet.body() + " " + found));
            return;
        }
        for (Firewall firewall : firewalls) if (!firewall.passes(packet)) return;
        for (Host host : hosts) if (host.ip().equals(packet.to()) || areas.keySet().stream().anyMatch(net -> net.contains(host.ip()) && net.everyone().equals(packet.to()))) take(host, packet);
    }

    private void take(Host host, Packet packet) {
        switch (packet.topic()) {
            case "ping" -> send(new Packet(host.ip(), packet.from(), Packet.MOST, "pong", (host.system() ? "out of reach" : "microcontroller") + " " + host.name()));
            case Net.TRACE -> send(packet.answer(host.ip(), Net.HOP, packet.body() + " ."));
            case Stream.POST, Stream.TOPIC -> {
                String peer = packet.from().toString(), body = packet.body();
                int space = body.indexOf(' ');
                if (space < 0 || !host.system()) return;
                String id = body.substring(0, space), text = body.substring(space + 1);
                Talk talk = talks.stream().filter(each -> each.host.ip().equals(host.ip()) && each.stream.peer.equals(peer) && each.stream.id.equals(id)).findFirst().orElse(null);
                if (talk == null && Stream.opens(text) && talks.size() < MOST) {
                    talk = new Talk(host, new Stream(peer, id, packet.topic(), frame -> send(new Packet(host.ip(), packet.from(), Packet.MOST, frame.topic(), frame.body())), () -> host.ip().toString()));
                    talks.add(talk);
                }
                if (talk != null) talk.stream.heard(text);
            }
            default -> {}
        }
    }

    private void send(Packet packet) {
        // They have to remember who talks to whom
        for (Firewall firewall : firewalls) if (!firewall.passes(packet)) return;
        out.accept(packet);
    }

    public void tick() {
        firewalls.forEach(Firewall::tick);
        for (Talk talk : List.copyOf(talks)) {
            Stream stream = talk.stream;
            stream.tick();
            String message = stream.receive();
            if (message != null) {
                try {
                    stream.send(answer(talk.host, stream, message));
                } catch (ShellError e) {
                    stream.send("error " + e.getMessage());
                }
            }
            if (stream.over()) talks.remove(talk);
        }
    }

    private static String answer(Host host, Stream stream, String message) throws ShellError {
        String[] words = message.split(" ", 2);
        String text = words.length < 2 ? "" : words[1];
        if (stream.topic.equals(Stream.TOPIC)) throw new ShellError("too far away to log in. It takes mail, and fetch gets what it shares");
        if (words[0].equals("share")) return Post.share(host.shared(), text);
        String[] parts = text.split("\n", 2), ends = parts[0].split(" ", 2);
        if (!words[0].equals("mail") || parts.length < 2 || ends.length < 2) throw new ShellError("bad request");
        if (!host.mailboxes().contains(ends[0])) throw new ShellError(ends[0] + ": no such user");
        host.keep(ends[0], ends[1] + " (" + stream.peer + ")", parts[1]);
        return "done 0";
    }
}
