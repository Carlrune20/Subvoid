package subvoid.sim.arms;

/**
 * What one piece of armor does.
 *
 * @param tier the strongest bullets it stops, on the same scale as their power
 * @param bullets the share that it takes from those bullets
 * @param blades the share it takes from blades, teeth and claws
 * @param blunt the share it takes from pipes and fists
 * @param weight heavy armor makes people slow and tired
 * @param noise how much louder it makes steps
 */
public record Armor(int tier, double bullets, double blades, double blunt, double weight, double noise) {
    private static final double SLOWER = 0.01, BREATH = 0.04, CLIMB = 0.02, SLOWEST = 0.4;

    public enum Threat { BLADE, BLUNT }

    public Armor {
        for (double share : new double[] {bullets, blades, blunt}) if (!(share >= 0 && share <= 1)) throw new IllegalArgumentException("Expected a share from 0 to 1, got " + share);
        if (tier < 0 || !(weight >= 0) || !(noise >= 0)) throw new IllegalArgumentException("Armor cannot be like this");
    }

    /** Whether it stops bullets of this power. Stronger ones go through as if there was nothing. */
    public boolean stops(int power) { return power <= tier; }

    /** The damage of a bullet that is left. */
    public double bullet(int power, double damage) { return stops(power) ? damage * (1 - bullets) : damage; }

    /** The same for a blow. */
    public double blow(Threat threat, double damage) { return damage * (1 - (threat == Threat.BLADE ? blades : blunt)); }

    // What the weight of everything someone wears does to them

    /** The share of their speed that they lose. */
    public static double slower(double weight) { return Math.min(SLOWEST, weight * SLOWER); }

    /** How many times as much breath everything takes. */
    public static double breath(double weight) { return 1 + weight * BREATH; }

    /** How fast they climb, where 1 is normal. */
    public static double climb(double weight) { return Math.max(SLOWEST, 1 - weight * CLIMB); }
}
