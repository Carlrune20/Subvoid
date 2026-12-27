package subvoid.sim.arms;

import java.util.function.UnaryOperator;

/** Something that can be fitted to a gun, and what it changes. */
public enum Mod {
    /** A bright line from below the barrel, for those who shoot from the hip. */
    LASER(aim -> new Gun.Aim(Math.max(aim.aimedSpread(), aim.spread() * 0.6), aim.aimedSpread(), aim.kick(), aim.sway(), aim.zoom(), aim.ticks())),
    SIGHT(aim -> new Gun.Aim(aim.spread(), aim.aimedSpread() * 0.85, aim.kick(), aim.sway(), Math.max(aim.zoom(), 1.3), Math.max(1, aim.ticks() - 1))),
    /** Brings things much closer, but takes longer to get up. */
    SCOPE(aim -> new Gun.Aim(aim.spread(), aim.aimedSpread() * 0.6, aim.kick(), aim.sway(), Math.max(aim.zoom(), 3), aim.ticks() + 2)),
    /** Shots are not heard from far away. */
    SUPPRESSOR(aim -> new Gun.Aim(aim.spread(), aim.aimedSpread(), aim.kick() * 0.9, aim.sway(), aim.zoom(), aim.ticks() + 1)),
    GRIP(aim -> new Gun.Aim(aim.spread(), aim.aimedSpread(), aim.kick() * 0.8, aim.sway() * 0.7, aim.zoom(), aim.ticks()));

    private static final double SLOWER = 0.9;

    private final UnaryOperator<Gun.Aim> aim;

    Mod(UnaryOperator<Gun.Aim> aim) { this.aim = aim; }

    /** The same gun with this on it. */
    public Gun on(Gun gun) {
        return new Gun(gun.caliber(), gun.damage(), gun.power(), gun.rate(), gun.magazine(), gun.automatic(), gun.speed(), this == SUPPRESSOR ? gun.range() * SLOWER : gun.range(), aim.apply(gun.aim()), gun.reloadTicks(), gun.oneByOne(), gun.sound());
    }
}
