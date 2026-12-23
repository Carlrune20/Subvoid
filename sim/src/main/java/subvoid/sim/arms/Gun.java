package subvoid.sim.arms;

/**
 * What a gun can do, before its ammo changes that.
 *
 * @param caliber the ammo that fits, such as {@code 9mm}
 * @param damage health that one bullet takes, out of 100
 * @param power the strongest walls that a bullet gets through, on the same scale as the walls
 * @param rate shots in a minute
 * @param magazine rounds it holds
 * @param automatic whether it goes on shooting while the trigger is held
 * @param speed how fast bullets are, in blocks a second
 * @param range how far bullets keep all of their damage, in blocks
 * @param aim how well it can be aimed
 * @param reloadTicks how long it takes to fill the magazine, or to put in one round
 * @param oneByOne whether rounds go in one by one
 * @param cleanFor shots until dirt starts to matter. It is as bad as it gets after three times as many
 * @param sound what it sounds like
 */
public record Gun(String caliber, double damage, int power, int rate, int magazine, boolean automatic, double speed, double range, Aim aim, int reloadTicks, boolean oneByOne,
        int cleanFor, String sound) {
    /**
     * How well a gun can be aimed.
     *
     * @param spread how far bullets stray when shooting from the hip, in degrees
     * @param aimedSpread the same with the sights up
     * @param kick how far one shot throws the aim up, in degrees
     * @param sway the most that one shot throws it aside, in degrees
     * @param zoom how much closer things look with the sights up
     * @param ticks how long it takes to get the sights up
     */
    public record Aim(double spread, double aimedSpread, double kick, double sway, double zoom, int ticks) {
        public Aim {
            if (!(aimedSpread >= 0) || !(spread >= aimedSpread) || !(kick >= 0) || !(sway >= 0) || !(zoom >= 1) || ticks <= 0) throw new IllegalArgumentException("Aiming must not make a gun worse");
        }
    }

    private static final double WORST_JAMS = 0.08, GRAVITY = 9.8, FAR = 3, LEFT_FAR_AWAY = 0.35;

    public Gun {
        if (!(damage > 0) || power < 0 || rate <= 0 || magazine <= 0 || !(speed > 0) || !(range > 0) || reloadTicks <= 0 || cleanFor <= 0) throw new IllegalArgumentException("A gun cannot work like this");
    }

    public double millisBetweenShots() { return 60_000.0 / rate; }

    /** How far a bullet has dropped after flying this far. */
    public double drop(double distance) {
        double seconds = distance / speed;
        return GRAVITY / 2 * seconds * seconds;
    }

    /** The share of its damage that a bullet still has after flying this far. */
    public double damageLeft(double distance) {
        double lost = Math.clamp((distance - range) / (range * (FAR - 1)), 0, 1);
        return 1 - lost * (1 - LEFT_FAR_AWAY);
    }

    /** How clean a gun is after this many shots, from 1 to 0. It counts as clean for some time. */
    public double condition(int dirt) { return 1 - Math.clamp((double) (dirt - cleanFor) / (2 * cleanFor), 0, 1); }

    /** How likely it is that the next shot jams. */
    public double jamChance(int dirt) { return WORST_JAMS * (1 - condition(dirt)); }
}
