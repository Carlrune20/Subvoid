package subvoid.sim.arms;

/**
 * One kind of round.
 *
 * @param caliber which guns it fits
 * @param damage what it does to the damage of the gun, where 1 is no change
 * @param power what it adds to the power of the gun
 * @param pellets bullets in one round
 * @param scatter how far those spread from each other, in degrees
 */
public record Ammo(String caliber, double damage, int power, int pellets, double scatter) {
    public Ammo {
        if (!(damage > 0) || pellets < 1 || !(scatter >= 0)) throw new IllegalArgumentException("Ammo must do something");
    }

    public double damage(Gun gun) { return gun.damage() * damage; }

    public int power(Gun gun) { return Math.max(0, gun.power() + power); }
}
