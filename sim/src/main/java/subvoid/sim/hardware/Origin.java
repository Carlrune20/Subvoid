package subvoid.sim.hardware;

/** Who made a part. It decides what the part can take. */
public enum Origin {
    OFFICE(60, 40),
    INDUSTRIAL(10, 5),
    MILITARY(10, 15),
    LABORATORY(90, 70);

    /** Damage from a pulse or a blast right next to it. A part breaks at {@link Fitted#BROKEN}. */
    final int pulse, shock;

    Origin(int pulse, int shock) {
        this.pulse = pulse;
        this.shock = shock;
    }

    /** Whether it keeps running through a pulse. */
    boolean shielded() { return this == INDUSTRIAL || this == MILITARY; }
}
