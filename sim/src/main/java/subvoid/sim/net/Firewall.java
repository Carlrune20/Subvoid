package subvoid.sim.net;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Decides which packets a router lets through. The first rule that fits counts, and without one everything goes. Whoever gets
 * an answer to something that went through gets that too.
 */
public final class Firewall {
    /** How long it remembers that two computers talk, in ticks. */
    private static final int MEMORY = 1200;
    /** What a rule can be about. */
    static final String SSH = "ssh", PING = "ping", MAIL = "mail", ALL = "all";

    /** @param from who sends, or null for anyone */
    private record Rule(boolean allow, Subnet from, Subnet to, String what) {
        boolean fits(Packet packet, String about) { return (from == null || from.contains(packet.from())) && (to == null || to.contains(packet.to())) && (what.equals(ALL) || what.equals(about)); }
    }

    private final List<Rule> rules = new ArrayList<>();
    /** Lines that are no rules, for the log. */
    public final List<String> mistakes = new ArrayList<>();
    private final Map<String, Integer> talks = new HashMap<>();

    /**
     * @param text a rule on each line, such as {@code deny all 10.37.5.0/24 ssh}. What follows a # is a remark
     * @param areas finds the subnet with a name, or null
     */
    public Firewall(String text, Function<String, Subnet> areas) {
        for (String line : text.lines().map(line -> line.replaceFirst("#.*", "").strip()).filter(line -> !line.isEmpty()).toList()) {
            String[] words = line.split("\\s+");
            Subnet from = words.length < 3 ? null : subnet(words[1], areas), to = words.length < 3 ? null : subnet(words[2], areas);
            boolean right = words.length >= 3 && words.length <= 4 && words[0].matches("allow|deny") && (from != null || words[1].equals(ALL)) && (to != null || words[2].equals(ALL))
                    && (words.length == 3 || List.of(SSH, PING, MAIL, ALL).contains(words[3]));
            if (right) rules.add(new Rule(words[0].equals("allow"), from, to, words.length == 3 ? ALL : words[3]));
            else mistakes.add(line);
        }
    }

    private static Subnet subnet(String word, Function<String, Subnet> areas) {
        Ip ip = Ip.parse(word);
        if (ip != null) return new Subnet(ip, Subnet.SINGLE);
        Subnet subnet = Subnet.parse(word);
        return subnet != null ? subnet : areas.apply(word);
    }

    /** What a packet is about. Its answers are about the same. */
    private static String about(Packet packet) {
        return switch (packet.topic()) {
            case "link" -> SSH;
            case "ping", "pong", Net.TRACE, Net.HOP -> PING;
            case "post" -> MAIL;
            default -> packet.topic();
        };
    }

    private static String talk(Ip from, Ip to, String about, Packet packet) {
        // Each connection has a number, so that one of them does not open the way for others
        String number = about.equals(SSH) || about.equals(MAIL) ? packet.body().split(" ", 2)[0] : "";
        return from + " " + to + " " + about + " " + number;
    }

    public boolean passes(Packet packet) {
        String about = about(packet);
        boolean passes = talks.containsKey(talk(packet.to(), packet.from(), about, packet)) || rules.stream().filter(rule -> rule.fits(packet, about)).findFirst().map(Rule::allow).orElse(true);
        if (passes) talks.put(talk(packet.from(), packet.to(), about, packet), MEMORY);
        return passes;
    }

    public void tick() {
        talks.replaceAll((talk, left) -> left - 1);
        talks.values().removeIf(left -> left <= 0);
    }
}
