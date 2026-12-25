package subvoid.sim.arms;

/**
 * A weapon for close fights.
 *
 * @param damage health that a blow takes, out of 100
 * @param reach how far it reaches, in blocks
 * @param ticks how long one blow takes
 * @param breath stamina that a blow costs
 * @param stagger how hard it pushes people back and slows them, from 0
 * @param blade whether it cuts, which causes bleeding and is stopped by other armor than blunt weapons
 * @param loudness how far it can be heard, where 1 is normal
 */
public record Melee(double damage, double reach, int ticks, double breath, double stagger, boolean blade, double loudness) {
    /** What is left of a blow for those who are out of breath. */
    private static final double WINDED = 0.6;
    private static final double TICK = 50, TIRED_SPEED = 1.4;

    public Melee {
        if (!(damage > 0) || !(reach > 0) || ticks <= 0 || !(breath >= 0) || !(stagger >= 0) || !(loudness >= 0)) throw new IllegalArgumentException("A weapon cannot work like this");
    }

    public double damage(boolean winded) { return winded ? damage * WINDED : damage; }

    public double millisBetweenBlows(boolean winded) { return ticks * TICK * (winded ? TIRED_SPEED : 1); }

    public Armor.Threat threat() { return blade ? Armor.Threat.BLADE : Armor.Threat.BLUNT; }
}
