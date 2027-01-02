package subvoid.mod.guard;

import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.arms.Bullets;
import subvoid.mod.arms.GunInput;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Loaded;
import subvoid.mod.arms.Shooting;
import subvoid.sim.arms.Gun;
import subvoid.sim.guard.Danger;

/** One fight of a guard: run to cover, hide, come out, shoot, and move on before anyone comes around the corner. */
final class Fight {
    private enum Phase { RUN, HIDE, OUT, OPEN, PUSH }

    private static final int RUNS = 100, EXPOSED = 8, BLIND = 30, HURT = 30, AGAIN = 40, ORDERS = 140, CALLS = 130, SPRAYS = 100, SHORT = 6, PUSHES = 50, CHARGES = 240, WAITS = 50;
    private static final double RUN = 1.25, STEP = 0.9, THERE = 0.3, LAST_STEP = 1.7, HALF = 0.4, MIDDLE = 16, CLOSER = 9, FARTHER = 26, HIP = 3, FACING = 8, NEAR_MISS = 2, BESIDE = 0.12, CORNER = 3, BOUND = 26;

    private final Guard me;
    private final Mind mind;
    private final RandomSource random;
    private Phase phase = Phase.OPEN;
    private Cover.@Nullable Spot spot;
    private int left, exposed, blind, turns, search, hurt, orders, calls, spray, reload, blocked, charges, waited;
    private @Nullable Vec3 inside;
    private boolean flanks, flees;
    /** Rounds left in this burst, ticks until the next one, and when the gun is ready again, in milliseconds. */
    private int burst, pause;
    private double ready;

    Fight(Guard me, Mind mind) {
        this.me = me;
        this.mind = mind;
        random = me.getRandom();
        orders = ORDERS / 3;
        calls = CALLS;
        pause = me.skill().reaction() + random.nextInt(6);
    }

    void tick() {
        if (hurt > 0) hurt--;
        if (spray > 0) spray--;
        if (charges > 0) charges--;
        if (search > 0) search--;
        reload();
        talk();
        if (phase != Phase.RUN && phase != Phase.PUSH || me.getNavigation().isDone()) mind.stare(target());
        else me.getLookControl().setLookAt(mind.lastSeen().x, mind.lastSeen().y + 1.4, mind.lastSeen().z, 20, 20);
        switch (phase) {
            case OPEN -> open();
            case RUN -> run();
            case HIDE -> hide();
            case OUT -> out();
            case PUSH -> push();
        }
    }

    /** Goes on to where they were going with the others, so that nobody stops in a doorway. */
    void push(Vec3 to) {
        inside = to;
        phase(Phase.PUSH, PUSHES);
        me.getNavigation().moveTo(me.getNavigation().createPath(BlockPos.containing(to), 1), RUN);
    }

    private void push() {
        mind.ready(true);
        if (left-- <= 0 || me.getNavigation().isDone() || inside == null || me.position().distanceTo(inside) < LAST_STEP) {
            search = 0;
            phase(Phase.OPEN, 0);
            return;
        }
        if (mind.sees()) shoot(HIP / 2);
    }

    /** Whether someone keeps the enemy busy while they run. If not, they ask for it and wait a moment. */
    private boolean covered() {
        if (reload > 0 || flees || me.nerves.panics() || waited > WAITS) return true;
        List<Guard> near = me.mates().stream().filter(mate -> mate.distanceTo(me) < BOUND && mate.mind.mood() == Mind.Mood.FIGHTING && !mate.nerves.panics()).toList();
        if (near.isEmpty() || near.stream().anyMatch(mate -> mate.mind.shoots())) return true;
        if (waited++ == 0) {
            Guard mate = near.get(random.nextInt(near.size()));
            mate.mind.order(false);
            mate.reply(Call.COVERING);
        }
        return false;
    }

    boolean shoots() { return phase == Phase.OUT && (mind.sees() || spray > 0) && reload == 0; }

    /** The part of the enemy that can be seen, or where they were. */
    private Vec3 target() {
        LivingEntity enemy = Objects.requireNonNull(mind.enemy());
        if (!mind.sees()) return mind.lastSeen().add(0, 1.3, 0);
        Vec3 chest = enemy.position().add(0, enemy.getBbHeight() * 0.65, 0);
        return Cover.clear(me.level(), me.getEyePosition(), chest) ? chest : enemy.getEyePosition();
    }

    private Vec3 threat() { return mind.sees() ? Objects.requireNonNull(mind.enemy()).getEyePosition() : mind.lastSeen().add(0, 1.62, 0); }

    // Where to be

    private void phase(Phase next, int ticks) {
        phase = next;
        left = ticks;
        exposed = blind = 0;
    }

    /** Looks for cover and runs there. Returns whether there is any. */
    private boolean move(Call call) {
        if (search > 0) return false;
        search = AGAIN;
        List<BlockPos> taken = me.mates().stream().map(mate -> mate.mind.mood() == Mind.Mood.FIGHTING ? mate.mind.place() : null).filter(Objects::nonNull).toList();
        Vec3 around = null;
        if (flanks) around = me.mates().stream().filter(Guard::leader).findFirst().map(Guard::position).orElse(null);
        double range = flees ? FARTHER : flanks ? CLOSER : me.outfit() == Outfit.BREACH ? CLOSER : me.outfit() == Outfit.VANGUARD ? FARTHER : MIDDLE;
        Cover.Spot next = Cover.find(me, new Cover.Wish(threat(), range, around, flees), taken);
        flanks = false;
        if (next == null) return false;
        spot = next;
        turns = 0;
        if (me.blockPosition().equals(spot.at())) {
            phase(Phase.HIDE, 10 + random.nextInt(20));
            return true;
        }
        me.duck(false);
        walk(spot.at(), RUN);
        phase(Phase.RUN, RUNS);
        if (call != null) me.say(call);
        return true;
    }

    /** Goes to the middle of a block. Paths end a little before that, so the last step is taken without one. Returns whether they are there. */
    private boolean walk(BlockPos to, double speed) {
        Vec3 middle = to.getBottomCenter();
        double far = me.position().distanceTo(middle);
        if (far < THERE) return true;
        if (far < LAST_STEP) {
            me.getNavigation().stop();
            me.getMoveControl().setWantedPosition(middle.x, middle.y, middle.z, speed);
        } else if (me.getNavigation().isDone()) me.getNavigation().moveTo(middle.x, middle.y, middle.z, speed);
        return false;
    }

    @Nullable BlockPos place() { return spot == null ? null : spot.at(); }

    /** No cover, or none yet: keeps moving and shoots. */
    private void open() {
        me.duck(false);
        if (move(Call.COVER)) return;
        mind.ready(true);
        if (me.getNavigation().isDone() && !mind.sees() && mind.unseen() > BLIND && left-- <= 0) {
            left = 20;
            mind.regroup();
            return;
        } else if (mind.sees()) {
            me.getNavigation().stop();
            me.getMoveControl().strafe(me.distanceTo(Objects.requireNonNull(mind.enemy())) < CLOSER ? -0.3f : 0, (me.tickCount + me.getId() * 13) / 30 % 2 == 0 ? 0.45f : -0.45f);
        }
        shoot(0);
    }

    private void run() {
        Cover.Spot to = Objects.requireNonNull(spot);
        mind.ready(false);
        if (walk(to.at(), RUN)) phase(Phase.HIDE, flees ? 60 + random.nextInt(60) : 8 + random.nextInt(20));
        else if (left-- <= 0) phase(Phase.OPEN, 0);
        else if (mind.sees() && reload == 0 && Math.abs(Mth.wrapDegrees(yaw(target()) - me.yHeadRot)) < FACING) shoot(HIP);
    }

    private void hide() {
        Cover.Spot here = Objects.requireNonNull(spot);
        me.duck(here.low());
        mind.ready(false);
        walk(here.at(), STEP);
        // Someone who can see them here is around the corner.
        exposed = mind.sees() ? exposed + 1 : 0;
        if (exposed > EXPOSED) {
            exposed = 0;
            if (reload > 0 || !close() && random.nextBoolean()) { if (move(Call.MOVING)) return; }
            if (reload == 0) come();
            return;
        }
        Loaded loaded = Guns.loaded(me.getMainHandItem());
        Gun gun = Guns.gun(me.getMainHandItem());
        if (gun != null && reload == 0 && loaded.rounds() < gun.magazine() * HALF) begin();
        if (reload > 0 || left-- > 0) return;
        boolean moves = flanks || flees || turns >= 2 + (me.getId() & 1) || mind.unseen() > 2 * BLIND + 40 && !me.nerves.panics();
        flees = false;
        if (moves && mind.unseen() < 2 * BLIND && !covered()) return;
        waited = 0;
        if (moves && move(Call.MOVING)) return;
        // Someone was hit right there, so the enemy is waiting for the next one.
        if (here.aside() != null && mind.danger.at(here.aside().getX() + 0.5, here.aside().getY(), here.aside().getZ() + 0.5, me.level().getGameTime()) >= Danger.DEADLY) {
            search = 0;
            if (!move(Call.MOVING)) phase(Phase.HIDE, 3 * WAITS);
            return;
        }
        come();
    }

    private boolean close() { return mind.lastSeen().distanceTo(me.position()) < CLOSER; }

    /** Out of cover, to shoot. */
    private void come() {
        me.duck(false);
        turns++;
        phase(Phase.OUT, (me.nerves.panics() ? 20 : 45) + random.nextInt(35));
        pause = Math.max(pause, me.skill().reaction() / 2 + random.nextInt(6));
    }

    private void out() {
        mind.ready(true);
        if (spot != null && spot.aside() != null) walk(spot.aside(), STEP);
        blind = mind.sees() ? 0 : blind + 1;
        shoot(0);
        if (left-- > 0 && blind < BLIND + spray && hurt == 0 && reload == 0) return;
        if (spot == null) phase(Phase.OPEN, 0);
        else phase(Phase.HIDE, (int) ((12 + random.nextInt(28)) * (1 + me.nerves.fear())));
    }

    void hurt() {
        // Those who stay out after a hit get hit again.
        if (phase == Phase.OUT) {
            hurt = HURT;
            turns += 2;
        }
        else if (phase == Phase.HIDE) left += 10;
    }

    void panic() {
        flees = random.nextFloat() < 0.6f;
        search = 0;
        if (flees) {
            me.say(Call.PULL_BACK);
            move(null);
        } else me.say(Call.PANIC);
    }

    // The squad

    private void talk() {
        if (me.tickCount % 20 == 0 && mind.sees()) mind.share();
        if (calls-- <= 0 && mind.sees()) {
            // Without orders people forget to tell each other things.
            calls = me.nerves.panics() ? 3 * CALLS : me.nerves.leaderless() ? 2 * CALLS : CALLS;
            mind.callOut(Call.STILL_THERE);
        }
        // Everyone hears when the shooting stops, and sees why.
        if (charges == 0 && mind.sees() && !me.nerves.panics() && Shooting.stance(Objects.requireNonNull(mind.enemy())).reloading() && me.say(Call.THEY_RELOAD)) {
            charges = CHARGES;
            List<Guard> ready = me.mates().stream().filter(mate -> mate.distanceTo(me) < Call.THEY_RELOAD.reach() && mate.mind.mood() == Mind.Mood.FIGHTING && !mate.nerves.panics()).toList();
            for (Guard mate : ready) mate.mind.order(ready.size() > 1 && mate == ready.getFirst());
        }
        if (!me.leader() || orders-- > 0) return;
        orders = ORDERS;
        List<Guard> fighters = me.mates().stream().filter(mate -> mate.distanceTo(me) < Call.FLANK.reach() && mate.mind.mood() == Mind.Mood.FIGHTING && !mate.nerves.panics() && !mate.mind.control().duty()).toList();
        if (fighters.isEmpty()) return;
        Guard flanker = fighters.get(random.nextInt(fighters.size()));
        if (fighters.size() > 1 && random.nextInt(3) == 0 && me.say(Call.SUPPRESS)) fighters.forEach(mate -> mate.mind.order(false));
        else if (me.say(Call.FLANK, flanker.alias())) {
            flanker.reply(Call.COPY);
            for (Guard mate : fighters) mate.mind.order(mate == flanker);
        }
    }

    /** Does what the leader says: go around the enemy, or keep their head down. */
    void order(boolean flank) {
        if (flank) {
            flanks = true;
            search = 0;
            if (phase == Phase.HIDE) left = 0;
        } else spray = SPRAYS;
    }

    // The gun

    private float yaw(Vec3 at) { return (float) Math.toDegrees(Math.atan2(me.getX() - at.x, at.z - me.getZ())); }

    private void shoot(double worse) {
        ItemStack stack = me.getMainHandItem();
        Gun gun = Guns.gun(stack);
        if (gun == null || reload > 0) return;
        if (Guns.loaded(stack).rounds() <= 0) {
            begin();
            return;
        }
        if (pause > 0) {
            pause--;
            return;
        }
        boolean sees = mind.sees();
        // Whoever cannot see the enemy may still shoot at where they were, to keep them there.
        if (!sees && (spray == 0 || mind.unseen() > SPRAYS)) return;
        if (sees && mind.sight() < me.skill().reaction()) return;
        Vec3 from = me.getEyePosition(), at = target();
        if (Math.abs(Mth.wrapDegrees(yaw(at) - me.yHeadRot)) > FACING ) return;
        if (!hits(from, at, sees, gun, stack)) {
            if (sees && blocked++ > 25) {
                blocked = 0;
                search = 0;
                if (!move(Call.MOVING)) phase(Phase.OPEN, 0);
            }
            return;
        }
        if (me.mates().stream().anyMatch(mate -> mate.getBoundingBox().inflate(0.3).clip(from, at).isPresent())) {
            if (blocked++ > 25) {
                blocked = 0;
                search = 0;
                if (!move(Call.MOVING)) phase(Phase.OPEN, 0);
            }
            return;
        }
        blocked = 0;
        double now = me.level().getGameTime() * 50.0;
        if (now < ready) return;
        ready = Math.max(ready, now - 50) + (gun.automatic() ? gun.millisBetweenShots() : Math.max(gun.millisBetweenShots(), 350 + random.nextInt(300)));
        if (burst <= 0) burst = gun.automatic() ? 2 + random.nextInt(sees ? 4 : SHORT) : 1 + random.nextInt(3);
        fire(gun, from, at, worse);
        if (--burst == 0) pause = 9 + random.nextInt(14);
    }

    /** Whether a bullet gets to where they aim, or close to where the enemy went out of sight. Nobody shoots at a wall, or through one. */
    private boolean hits(Vec3 from, Vec3 at, boolean sees, Gun gun, ItemStack stack) {
        var ammo = Guns.ammo(Guns.loaded(stack).ammo());
        if (ammo == null) return false;
        Vec3 way = at.subtract(from);
        double far = way.length(), less = sees ? 0 : Math.min(NEAR_MISS, far / 3);
        Vec3 ahead = way.normalize(), end = from.add(ahead.scale(far - less)), side = new Vec3(-ahead.z, 0, ahead.x).normalize().scale(BESIDE);
        // A little to each side too, or half of a burst would end in the corner right before them.
        for (int i = -1; i <= 1; i += 2) {
            Vec3 start = from.add(side.scale(i));
            if (!Cover.clear(me.level(), start, start.add(ahead.scale(Math.min(CORNER, far))))) return false;
        }
        return Cover.sight(me.level(), from, end) && Bullets.reaches(me.level(), me, ammo.power(gun), from, end) >= far - less - 0.05;
    }

    private void fire(Gun gun, Vec3 from, Vec3 at, double worse) {
        LivingEntity enemy = Objects.requireNonNull(mind.enemy());
        Vec3 way = at.subtract(from);
        double distance = way.length(), speed = enemy.walkAnimation.speed() * 0.25, error = worse + me.skill().error(mind.sight(), distance, mind.sees() ? speed : 0.2, me.nerves.fear(), hurt > 0);
        float yaw = yaw(at) + (float) (random.nextGaussian() * error * 0.6), pitch = (float) (-Math.toDegrees(Math.atan2(way.y + gun.drop(distance), way.horizontalDistance())) + random.nextGaussian() * error * 0.4);
        Shooting.shoot(me, new GunInput.Aimed(from, yaw, pitch, (float) gun.aim().aimedSpread()), me::friend);
    }

    private void begin() {
        Gun gun = Guns.gun(me.getMainHandItem());
        if (gun == null || reload > 0) return;
        reload = gun.reloadTicks();
        Shooting.stance(me, new Shooting.Stance(false, true));
        sound("gun.reload_start");
        me.say(Call.RELOADING);
        // Nobody reloads in the open if they can help it.
        if (phase == Phase.OUT && spot != null) phase(Phase.HIDE, 10);
    }

    private void reload() {
        if (reload == 0 || --reload > 0) return;
        ItemStack stack = me.getMainHandItem();
        Gun gun = Guns.gun(stack);
        if (gun == null) return;
        if (gun.oneByOne()) {
            Loaded loaded = Guns.loaded(stack);
            Guns.load(stack, new Loaded(loaded.rounds() + 1, loaded.ammo(), loaded.shots()));
            sound("gun.shell");
            if (loaded.rounds() + 1 < gun.magazine() && !(mind.sees() && close())) {
                reload = gun.reloadTicks();
                return;
            }
        } else {
            Outfit.fill(stack);
            sound("gun.reload_end");
        }
        Shooting.stance(me, Shooting.Stance.EASY);
    }

    private void sound(String name) { me.level().playSound(null, me, Guns.sound(name), SoundSource.HOSTILE, 1, 1); }
}
