package subvoid.api;

import java.nio.charset.StandardCharsets;

/** A small message on a data bus. */
public record Frame(String from, String to, String topic, String body) {
    /** Address that reaches every machine on the network. */
    public static final String EVERYONE = "*";

    public int size() { return bytes(from) + bytes(to) + bytes(topic) + bytes(body); }

    private static int bytes(String text) { return text.getBytes(StandardCharsets.UTF_8).length; }
}
