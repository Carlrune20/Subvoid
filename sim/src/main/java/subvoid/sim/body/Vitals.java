package subvoid.sim.body;

/** How someone is doing, apart from their health. Everything runs from 0 to 100 and changes 20 times a second. */
public final class Vitals {
    public static final double MAX = 100;
    /** What people wake up with after they died. */
    public static final double RESPAWN_HUNGER = 60;
    public static final int WORST_BLEEDING = 3, PAINKILLER_TICKS = 3 * 60 * 20;

    /** Hunger at which the body heals itself, and those at which it gets tired. */
    private static final double HEALS = 60, MILD = 40, HEAVY = 20;
    private static final double SECOND = 20, HUNGER_PER_TICK = MAX / (2 * 60 * 60 * SECOND), SPRINTING_HUNGER = 3 * HUNGER_PER_TICK, JUMP_HUNGER = 0.01, HUNGER_PER_HEALING = 0.1;
    private static final double SPRINT_STAMINA = MAX / (14 * SECOND), JUMP_STAMINA = 4, REST_STAMINA = MAX / (7 * SECOND), RESTED = 0.3;
    private static final double HEALING = 0.2 / SECOND, STARVING = 0.25 / SECOND, BLEEDING = 0.4 / SECOND;
    /** Hits that hurt less than this do not bleed, and those above the second one bleed badly. */
    private static final double SCRATCH = 10, DEEP_WOUND = 30;
    private static final int CLOTTING = 45 * 20, CALM = 10 * 20, BREATH = 20;

    public enum Fatigue { NONE, MILD, HEAVY }

    private double hunger, stamina, health;
    private int bleeding, painkillers, clotting, sinceHurt = CALM, sinceEffort = BREATH;
    private boolean winded;

    public Vitals() { this(MAX, MAX, 0, 0); }

    public Vitals(double hunger, double stamina, int bleeding, int painkillers) { this(hunger, stamina, bleeding, painkillers, true); }

    public Vitals(double hunger, double stamina, int bleeding, int painkillers, boolean canSprint) {
        this.hunger = clamp(hunger);
        this.stamina = clamp(stamina);
        this.bleeding = Math.clamp(bleeding, 0, WORST_BLEEDING);
        this.painkillers = Math.max(0, painkillers);
        winded = !canSprint;
    }

    /** Lets a tick pass. Returns by how many whole points the health changes now. */
    public int tick(boolean hurt, boolean sprinting) { return tick(hurt, sprinting, 1); }

    /** @param effort how many times as much breath sprinting takes, which is more in heavy armor */
    public int tick(boolean hurt, boolean sprinting, double effort) {
        hunger = clamp(hunger - HUNGER_PER_TICK - (sprinting ? SPRINTING_HUNGER : 0));
        if (painkillers > 0) painkillers--;
        if (sinceHurt < CALM) sinceHurt++;
        breathe(sprinting, effort);
        if (bleeding > 0) {
            health -= bleeding * BLEEDING;
            if (++clotting >= CLOTTING) {
                bleeding--;
                clotting = 0;
            }
        }
        if (hunger <= 0) health -= STARVING;
        else if (!hurt) health = Math.min(health, 0);
        else if (heals()) {
            health += HEALING;
            hunger = clamp(hunger - HEALING * HUNGER_PER_HEALING);
        }
        int whole = (int) health;
        health -= whole;
        return whole;
    }

    private void breathe(boolean sprinting, double effort) {
        if (sprinting) {
            sinceEffort = 0;
            stamina -= SPRINT_STAMINA * effort;
        } else if (++sinceEffort > BREATH) stamina += REST_STAMINA;
        stamina = Math.clamp(stamina, 0, staminaLimit());
        if (stamina <= 0) winded = true;
        else if (stamina >= RESTED * staminaLimit()) winded = false;
    }

    private boolean heals() { return hunger >= HEALS && bleeding == 0 && sinceHurt >= CALM; }

    public void jump() { effort(JUMP_STAMINA, JUMP_HUNGER); }

    /** Does something that costs breath and hunger at once. */
    public void effort(double breath, double food) {
        hunger = clamp(hunger - food);
        stamina = clamp(stamina - breath);
        sinceEffort = 0;
    }

    /** Takes a hit of this much health. Only some hits can bleed. */
    public void hit(double damage, boolean bleeds) {
        sinceHurt = 0;
        if (!bleeds || damage < SCRATCH) return;
        bleeding = Math.min(WORST_BLEEDING, bleeding + (damage >= DEEP_WOUND ? 2 : 1));
        clotting = 0;
    }

    public void eat(double amount) { hunger = clamp(hunger + amount); }

    public void rest() {
        stamina = staminaLimit();
        winded = false;
    }

    public void bandage() { bleeding = 0; }

    public void takePainkillers() { painkillers = PAINKILLER_TICKS; }

    public Fatigue fatigue() { return hunger <= HEAVY ? Fatigue.HEAVY : hunger <= MILD ? Fatigue.MILD : Fatigue.NONE; }

    /** Tired people cannot sprint for as long. */
    public double staminaLimit() {
        return switch (fatigue()) {
            case NONE -> MAX;
            case MILD -> MAX / 2;
            case HEAVY -> MAX / 4;
        };
    }

    /** After running out of breath, it takes some rest before one can sprint again. */
    public boolean canSprint() { return !winded; }

    public double hunger() { return hunger; }

    public double stamina() { return stamina; }

    public int bleeding() { return bleeding; }

    /** Ticks until the painkillers stop working. */
    public int painkillers() { return painkillers; }

    private static double clamp(double value) { return Math.clamp(value, 0, MAX); }
}
