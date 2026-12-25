package subvoid.api;

import java.nio.charset.StandardCharsets;

/** A small message on a data bus. */
public record Frame(String from, String to, String topic, String body) {
    /** Address that reaches every machine on the network. */
    public static final String EVERYONE = "*";

    /** Tells a machine what to do. The body is a number, where 0 is off and 1 is on. */
    public static final String SET = "set";
    /** Tells the network what a machine is and how it is doing. The body is its kind, a space, and a number. */
    public static final String STATE = "state";
    /** Tells the network what is plugged into one pin of a data switch. The body is the pin, a space, and the name of the machine. */
    public static final String PIN = "pin";
    /** Asks an elevator to come. The body is the height of the floor. */
    public static final String CALL = "call";
    /** Tells an elevator that it can stop at a floor. The body is its height. */
    public static final String STOP = "stop";

    public int size() { return bytes(from) + bytes(to) + bytes(topic) + bytes(body); }

    private static int bytes(String text) { return text.getBytes(StandardCharsets.UTF_8).length; }
}
