package subvoid.sim.hardware;

import java.util.Locale;

/** What a microcontroller is made of. Nothing in it can be changed but its firmware. */
public enum Chip {
    BASIC(Tier.BASIC, 20, 2048, 8192, 3, 0, 0),
    /** Works the machines that touch it. */
    INDUSTRIAL(Tier.INDUSTRIAL, 40, 4096, 16_384, 5, 2, 0),
    /** Keeps running through a pulse, and can keep its firmware secret. */
    MILITARY(Tier.MILITARY, 60, 8192, 16_384, 8, 0, 0),
    /** Has a radio. */
    ADVANCED(Tier.ADVANCED, 100, 16_384, 32_768, 10, 0, 48);

    public final Tier tier;
    public final int steps;
    /** Letters of firmware that it holds. */
    public final int firmware;
    /** Letters that a script can hold in variables. */
    final int memory;
    final int watts;
    /** Ticks between looking at the machines that touch it, or 0 if it cannot. */
    public final int control;
    /** The range of its radio in blocks, or 0. */
    public final int radio;

    Chip(Tier tier, int steps, int firmware, int memory, int watts, int control, int radio) {
        this.tier = tier;
        this.steps = steps;
        this.firmware = firmware;
        this.memory = memory;
        this.watts = watts;
        this.control = control;
        this.radio = radio;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** What people call it, such as "military chip". */
    public String title() { return id() + " chip"; }

    /** Whether it can keep others from reading what is on it. */
    public boolean locks() { return this == MILITARY; }
}
