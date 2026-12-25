package subvoid.sim.hardware;

/** How advanced a part is, from the first tier to the last. Each computes more than the one before. All of them are for the first planet. */
public enum Tier {
    BASIC(60, 40),
    INDUSTRIAL(10, 5),
    MILITARY(10, 15),
    ADVANCED(90, 70);

    /** Damage from a pulse or a blast right next to it. A part breaks at {@link Fitted#BROKEN}. */
    final int pulse, shock;

    Tier(int pulse, int shock) {
        this.pulse = pulse;
        this.shock = shock;
    }

    /** Counted from 1. */
    public int number() { return ordinal() + 1; }

    /** Whether it keeps running through a pulse. */
    boolean shielded() { return this == INDUSTRIAL || this == MILITARY; }
}
