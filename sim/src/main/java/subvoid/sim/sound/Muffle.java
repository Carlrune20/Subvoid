package subvoid.sim.sound;

/**
 * How much of a sound arrives, 0 to 1.
 *
 * @param gain of low sounds
 * @param treble what is left of high sounds after that
 */
public record Muffle(double gain, double treble) {
    public static final Muffle CLEAR = new Muffle(1, 1);
    /** No wall is ever so thick that nothing comes through, in decibels. The building itself carries some of it. */
    private static final double MOST = 26;
    private static final double THROUGH_TREBLE = 1.3, CORNER = 3, AIR = 0.12, CLOSE = 8;

    /** @param loss decibels of all blocks between the ear and the sound */
    public static Muffle through(double loss) {
        double lost = MOST * (1 - Math.exp(-loss / MOST));
        return new Muffle(level(-lost * 0.75), level(-lost * THROUGH_TREBLE));
    }

    /** Sound that comes around a corner. @param detour blocks it goes further than in a straight line */
    public static Muffle around(double detour) {
        double lost = CORNER + 2.5 * Math.sqrt(detour);
        return new Muffle(level(-lost * 0.6), level(-lost));
    }

    /** Air takes high sounds first. */
    public Muffle over(double distance) { return new Muffle(gain, treble * level(-AIR * Math.max(0, distance - CLOSE))); }

    /** The ear is under water. */
    public Muffle sunk() { return new Muffle(gain * 0.6, treble * 0.06); }

    public Muffle louder(Muffle other) { return other.gain > gain ? other : this; }

    /** From decibels. */
    public static double level(double decibels) { return Math.pow(10, decibels / 20); }
}
