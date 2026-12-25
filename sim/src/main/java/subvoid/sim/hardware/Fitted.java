package subvoid.sim.hardware;

/** A part in a computer, with its damage. */
public record Fitted(Part part, int damage) {
    /** Damage at which a part stops working, and at which it starts to work badly. */
    public static final int BROKEN = 100, WORN = 50;

    public boolean broken() { return damage >= BROKEN; }

    boolean worn() { return damage >= WORN; }

    /** One of its numbers, or less if it is worn. */
    int number(int at) { return worn() ? part.number(at) / 2 : part.number(at); }
}
