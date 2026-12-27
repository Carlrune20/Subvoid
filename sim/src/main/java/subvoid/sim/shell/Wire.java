package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import subvoid.api.Frame;
import subvoid.sim.net.Ip;
import subvoid.sim.net.Net;

/** What a computer has to do with other computers on its network: who is there, and connections in both directions. */
final class Wire {
    private static final String PING = "ping", PONG = "pong";
    static final Set<String> TOPICS = Set.of(PING, PONG, Stream.TOPIC, Stream.POST);
    private static final int MAX_VISITS = 4, MAX_ANSWERS = 64;

    /**
     * @param name what it calls itself, or nothing
     * @param ticks how long it took
     */
    record Answer(String system, String name, long ticks) {}

    private final Computer computer;
    private final Consumer<Frame> network;
    private final List<Stream> streams = new ArrayList<>();
    private final List<Visit> visits = new ArrayList<>();
    /** Who answered the last ping. */
    private final TreeMap<String, Answer> answers = new TreeMap<>();
    private long asked;

    Wire(Computer computer, Consumer<Frame> network) {
        this.computer = computer;
        this.network = network;
    }

    void reset() {
        streams.clear();
        visits.clear();
        answers.clear();
    }

    /** Asks a computer whether it is there. */
    void ping(String to) {
        answers.clear();
        asked = computer.uptime();
        network.accept(new Frame(computer.address(), to, PING, "?"));
    }

    private Answer answer(String text) {
        // Older systems and ghosts only say what they are
        int end = text.lastIndexOf(' ');
        boolean named = end > 0 && !text.substring(0, end).equals("Lodestar");
        return new Answer(named ? text.substring(0, end) : text, named ? text.substring(end + 1) : "", computer.uptime() - asked);
    }

    TreeMap<String, Answer> answers() { return answers; }

    /** Connects to another computer. @param topic what for */
    Stream connect(String name, String topic) throws ShellError {
        String address = computer.devices().address(name);
        Ip ip = Ip.parse(address);
        if (address.equals(computer.address()) || ip != null && computer.net.own(ip)) throw new ShellError("that is this computer");
        Stream stream = new Stream(address, Integer.toString(ThreadLocalRandom.current().nextInt(46_656, 1_679_616), 36), topic, network, computer::address);
        streams.add(stream);
        return stream;
    }

    void disconnect(Stream stream) {
        stream.close();
        streams.remove(stream);
    }

    private boolean open(String topic) {
        return !computer.simple() && computer.system() != null && !Lodestar.installer(computer.system()) && (topic.equals(Stream.POST) || !Lodestar.setting(computer.settings(), "remote", "on").equals("off"));
    }

    void heard(Frame frame) {
        boolean mine = frame.to().equals(computer.address());
        if (!mine && !frame.to().equals(Frame.EVERYONE)) return;
        switch (frame.topic()) {
            case PING -> { if (computer.root() != null) network.accept(new Frame(computer.address(), frame.from(), PONG, (computer.simple() ? "microcontroller" : "Lodestar " + Lodestar.VERSION) + " " + computer.host())); }
            case PONG -> { if (answers.size() < MAX_ANSWERS) answers.put(frame.from(), answer(frame.body())); }
            default -> {
                int space = frame.body().indexOf(' ');
                if (!mine || space < 0) return;
                String id = frame.body().substring(0, space), text = frame.body().substring(space + 1);
                Stream stream = find(frame.from(), id, frame.topic());
                if (stream == null && Stream.opens(text) && open(frame.topic()) && visits.size() < MAX_VISITS) {
                    stream = new Stream(frame.from(), id, frame.topic(), network, computer::address);
                    visits.add(new Visit(computer, stream));
                }
                if (stream != null) stream.heard(text);
                // One that has heard nothing yet only lost its first frame, and sends it again.
                else if (!text.startsWith("x") && !text.matches("(?s)(\\d+|-) 0( .*)?")) network.accept(new Frame(computer.address(), frame.from(), frame.topic(), id + " x"));
            }
        }
    }

    /** Whether an answer comes from whoever a stream was meant for. Answers to a name with a dot come from its address. */
    private boolean same(String asked, String peer) { return asked.equals(peer) || Net.far(asked) && peer.equals(String.valueOf(computer.net.known(asked))); }

    private Stream find(String peer, String id, String topic) {
        for (Stream stream : streams) if (same(stream.peer, peer) && stream.id.equals(id) && stream.topic.equals(topic)) return stream;
        for (Visit visit : visits) if (visit.stream.peer.equals(peer) && visit.stream.id.equals(id) && visit.stream.topic.equals(topic)) return visit.stream;
        return null;
    }

    void tick() {
        streams.forEach(Stream::tick);
        for (Visit visit : List.copyOf(visits)) if (visit.tick()) visits.remove(visit);
    }
}
