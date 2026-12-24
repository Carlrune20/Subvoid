package subvoid.sim.arms;

/**
 * What one piece of armor does.
 *
 * @param tier the strongest bullets it stops, on the same scale as their power
 * @param bullets the share that it takes from those bullets while it is whole
 * @param blades the share it takes from blades, teeth and claws
 * @param blunt the share it takes from pipes and fists
 * @param durability how much damage it can take before it is useless
 * @param weight heavy armor makes people slow and tired
 * @param noise how much louder it makes steps
 */
public record Armor(int tier, double bullets, double blades, double blunt, int durability, double weight, double noise) {
    /** What very worn armor still does, and how much a bullet damages it on its way through. */
    private static final double WORN = 0.4, PIERCED = 0.5;
    private static final double SLOWER = 0.01, BREATH = 0.04, CLIMB = 0.02, SLOWEST = 0.4;

    public enum Threat { BLADE, BLUNT }

    /**
     * What happens to a hit.
     *
     * @param through the damage that is left
     * @param wear how much of its durability the armor loses
     */
    public record Result(double through, double wear) {}

    public Armor {
        for (double share : new double[] {bullets, blades, blunt}) if (!(share >= 0 && share <= 1)) throw new IllegalArgumentException("Expected a share from 0 to 1, got " + share);
        if (tier < 0 || durability <= 0 || !(weight >= 0) || !(noise >= 0)) throw new IllegalArgumentException("Armor cannot be like this");
    }

    /** How whole it is, from 1 to 0. */
    public double condition(double worn) { return Math.clamp(1 - worn / durability, 0, 1); }

    /** Whether it still stops bullets of this power. */
    public boolean stops(int power, double worn) { return power <= tier && condition(worn) > 0; }

    public Result bullet(int power, double damage, double worn) {
        if (stops(power, worn)) return hit(damage, bullets, worn);
        return new Result(damage, condition(worn) > 0 ? damage * PIERCED : 0);
    }

    public Result blow(Threat threat, double damage, double worn) { return hit(damage, threat == Threat.BLADE ? blades : blunt, worn); }

    /** What is left of one of its shares when it is worn. */
    public double stopped(double share, double worn) {
        double condition = condition(worn);
        return condition == 0 ? 0 : share * (WORN + (1 - WORN) * condition);
    }

    private Result hit(double damage, double share, double worn) {
        double stopped = damage * stopped(share, worn);
        return new Result(damage - stopped, stopped);
    }

    // What the weight of everything someone wears does to them

    /** The share of their speed that they lose. */
    public static double slower(double weight) { return Math.min(SLOWEST, weight * SLOWER); }

    /** How many times as much breath everything takes. */
    public static double breath(double weight) { return 1 + weight * BREATH; }

    /** How fast they climb, where 1 is normal. */
    public static double climb(double weight) { return Math.max(SLOWEST, 1 - weight * CLIMB); }
}
