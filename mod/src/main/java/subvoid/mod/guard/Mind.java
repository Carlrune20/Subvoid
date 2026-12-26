package subvoid.mod.guard;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.arms.Shooting;
import subvoid.mod.arms.ShotEvent;
import subvoid.sim.guard.Notice;

/** What a guard knows, and what they do about it while nobody is there to fight. The fighting is in {@link Fight}. */
final class Mind {
    /** What a guard is up to. */
    enum Mood { CALM, CURIOUS, FIGHTING, SEARCHING }

    private static final int LOOK = 2, REST = 60, REST_MORE = 140, STARES = 25, LOOKS_AROUND = 70, SEARCHES = 700, GIVES_UP = 240;
    private static final double WALK = 0.6, CAREFUL = 0.85, ROUND = 14, STEPS = 9, NEAR = 1.6, SHARED = 10, CLOSE_SHOT = 4;

    private final Guard me;
    private final RandomSource random;
    private final Chores chores;
    private Mood mood = Mood.CALM;
    private Fight fight;

    /** How aware they are of everyone, from 0 to 1. */
    private final Map<LivingEntity, Double> aware = new WeakHashMap<>();
    /** Those who shot at them or their mates, even if they are not enemies otherwise. */
    private final Map<LivingEntity, Boolean> grudges = new WeakHashMap<>();
    private @Nullable LivingEntity enemy;
    /** Whether they see their enemy now, for how long they have, and when and where they last did. */
    private boolean sees;
    private int sight;
    private long seenAt;
    private Vec3 lastSeen = Vec3.ZERO;

    /** Where they walk to find out something, or in the course of a search. */
    private @Nullable Vec3 goal;
    private int wait = REST, busy, stop;

    Mind(Guard me) {
        this.me = me;
        random = me.getRandom();
        chores = new Chores(me);
    }

    Mood mood() { return mood; }

    @Nullable LivingEntity enemy() { return enemy; }

    boolean sees() { return sees; }

    int sight() { return sight; }

    Vec3 lastSeen() { return lastSeen; }

    int unseen() { return (int) (me.level().getGameTime() - seenAt); }

    boolean grudge(LivingEntity other) { return grudges.containsKey(other); }

    /** The cover that they are at or on their way to, or null. */
    @Nullable BlockPos place() { return fight == null ? null : fight.place(); }

    void order(boolean flank) { if (fight != null) fight.order(flank); }

    boolean raiseAlarm() { return chores.report(true); }

    void tick() {
        if (me.tickCount % LOOK == me.getId() % LOOK) look();
        switch (mood) {
            case CALM -> calm();
            case CURIOUS -> curious();
            case FIGHTING -> fighting();
            case SEARCHING -> searching();
        }
    }

    // Eyes and ears

    private List<LivingEntity> others() {
        List<LivingEntity> others = new ArrayList<>(((ServerLevel) me.level()).players());
        others.addAll(grudges.keySet());
        others.addAll(me.level().getEntitiesOfClass(Guard.class, me.getBoundingBox().inflate(40), other -> !me.friend(other)));
        return others.stream().distinct().filter(other -> me.hostile(other) && other.distanceTo(me) < 64).toList();
    }

    /** How much of someone can be seen from the eyes: nothing, a part or all. */
    private double visible(LivingEntity other) {
        Vec3 eyes = me.getEyePosition();
        boolean head = Cover.clear(me.level(), eyes, other.getEyePosition()), body = Cover.clear(me.level(), eyes, other.position().add(0, other.getBbHeight() * 0.55, 0));
        return head && body ? 1 : head || body ? 0.6 : 0;
    }

    private void look() {
        boolean alert = mood != Mood.CALM;
        sees = false;
        for (LivingEntity other : others()) {
            double distance = other.distanceTo(me), part = visible(other), before = aware.getOrDefault(other, 0.0), now = before;
            Vec3 way = other.getEyePosition().subtract(me.getEyePosition());
            double angle = Math.toDegrees(Math.acos(Math.clamp(way.normalize().dot(me.getViewVector(1)), -1, 1)));
            boolean moves = other.getDeltaMovement().horizontalDistanceSqr() > 0.001 || other.walkAnimation.isMoving();
            double seen = part == 0 ? 0 : Notice.seen(distance, angle, me.level().getMaxLocalRawBrightness(other.blockPosition()), part * other.getVisibilityPercent(me), moves, alert);
            // Steps of people who run can be heard through walls.
            boolean steps = other.isSprinting() && other.onGround() && distance < STEPS;
            now = Math.clamp(now + LOOK * (seen > 0 ? seen : steps ? 0.02 : -Notice.FORGETS), 0, 1);
            if (steps && seen == 0) now = Math.min(now, 0.9);
            aware.put(other, now);
            if (now >= 1 && seen > 0) spot(other);
            else if (before < Notice.WONDERS && now >= Notice.WONDERS && mood == Mood.CALM) wonder(other.position(), Call.HUH);
        }
        sight = sees ? sight + LOOK : 0;
    }

    private void spot(LivingEntity other) {
        if (other == enemy || enemy == null || !me.hostile(enemy) || !sees && other.distanceTo(me) < enemy.distanceTo(me)) {
            boolean fresh = mood != Mood.FIGHTING || other != enemy;
            enemy = other;
            sees = true;
            seenAt = me.level().getGameTime();
            lastSeen = other.position();
            if (fresh) engage(true);
        }
    }

    /** Starts to fight. @param called whether to call out the enemy */
    private void engage(boolean called) {
        chores.drop();
        if (mood != Mood.FIGHTING) fight = new Fight(me, this);
        mood = Mood.FIGHTING;
        if (called) callOut(Call.CONTACT);
        if (me.outfit() == Outfit.COMMS && !sees) chores.report(true);
    }

    /** Tells everyone who can hear it where the enemy is. */
    boolean callOut(Call call) {
        if (enemy == null || !me.say(call, compass(lastSeen), (int) Math.round(lastSeen.distanceTo(me.position())))) return false;
        for (Guard mate : me.mates()) if (mate.distanceTo(me) < call.reach()) mate.mind.told(enemy, lastSeen);
        return true;
    }

    private Component compass(Vec3 at) {
        Vec3 way = at.subtract(me.position());
        return Component.translatable("subvoid.direction." + Direction.getNearest(way.x, 0, way.z).getName());
    }

    /** Someone says where the enemy is. */
    void told(LivingEntity other, Vec3 at) {
        if (!me.isAlive()) return;
        grudges.put(other, true);
        if (sees) return;
        enemy = other;
        lastSeen = at;
        seenAt = me.level().getGameTime();
        aware.merge(other, 0.6, Math::max);
        if (mood != Mood.FIGHTING) engage(false);
    }

    /** Mates who stand next to each other point at the enemy without a word. */
    void share() { for (Guard mate : me.mates()) if (mate.distanceTo(me) < SHARED && mate.mind.mood != Mood.CALM) mate.mind.told(enemy, lastSeen); }

    void shot(ShotEvent event, double reach) {
        LivingEntity shooter = event.shooter;
        double distance = shooter.distanceTo(me), clear = Notice.heard(distance, reach);
        Vec3 way = event.to.subtract(event.from), closest = event.from.add(way.scale(Math.clamp(me.getEyePosition().subtract(event.from).dot(way) / Math.max(1e-6, way.lengthSqr()), 0, 1)));
        boolean close = closest.distanceTo(me.getEyePosition()) < CLOSE_SHOT;
        if (clear <= 0 && !close || !me.isAlive()) return;
        if (me.friend(shooter)) {
            if (mood == Mood.CALM || mood == Mood.CURIOUS) wonder(event.to, Call.SHOTS);
            return;
        }
        if (!me.hostile(shooter)) return;
        // The farther away it was, the less they know from where.
        double off = 1 + distance * 0.15;
        Vec3 from = shooter.position().add((random.nextDouble() - 0.5) * off, 0, (random.nextDouble() - 0.5) * off);
        if (close) alarm(shooter, from);
        else if (mood == Mood.FIGHTING && !sees && shooter == enemy) lastSeen = from;
        else if (mood != Mood.FIGHTING) wonder(from, Call.SHOTS);
    }

    /** Knows that someone is after them, even if they do not see who. */
    private void alarm(LivingEntity attacker, Vec3 from) {
        grudges.put(attacker, true);
        aware.merge(attacker, 0.8, Math::max);
        if (sees && enemy != attacker) return;
        enemy = attacker;
        if (!sees) lastSeen = from;
        seenAt = me.level().getGameTime();
        if (mood != Mood.FIGHTING) {
            engage(false);
            callOut(Call.CONTACT);
        }
    }

    void hurt(DamageSource source) {
        me.nerves.hit();
        if (source.getEntity() instanceof LivingEntity attacker && !me.friend(attacker) && (!(attacker instanceof Player player) || !player.isCreative() && !player.isSpectator())) alarm(attacker, attacker.position());
        if (fight != null && mood == Mood.FIGHTING) fight.hurt();
        me.say(Call.HIT);
    }

    /** A mate has died near them. */
    void lost(Guard mate, DamageSource source) {
        boolean knows = Cover.clear(me.level(), me.getEyePosition(), mate.getEyePosition()) || mate.distanceTo(me) < 24;
        if (!knows) return;
        if (mate.leader()) me.nerves.leaderDied();
        else me.nerves.mateDied();
        if (source.getEntity() instanceof LivingEntity killer && me.hostile(killer)) alarm(killer, killer.position().add(random.nextGaussian() * 3, 0, random.nextGaussian() * 3));
        me.say(mate.leader() ? Call.LEADER_DOWN : Call.MAN_DOWN, mate.alias());
        if (me.nerves.panics() && fight != null) fight.panic();
    }

    // Moods

    /** Stops, and looks at where something was. */
    private void wonder(Vec3 at, Call call) {
        if (mood == Mood.FIGHTING) return;
        boolean calm = mood == Mood.CALM;
        if (mood != Mood.SEARCHING) mood = Mood.CURIOUS;
        chores.drop();
        goal = at;
        me.getNavigation().stop();
        stop = calm ? STARES : 5;
        wait = LOOKS_AROUND;
        busy = 0;
        if (calm) me.say(call);
    }

    private void calm() {
        ready(false);
        me.duck(false);
        enemy = null;
        if (chores.tick() || !me.getNavigation().isDone()) return;
        if (wait-- > 0) {
            if (wait % 45 == 0) glance();
            return;
        }
        wait = REST + random.nextInt(REST_MORE);
        if (chores.look()) return;
        if (random.nextInt(8) == 0) me.say(Call.QUIET);
        BlockPos next = next();
        if (next != null) go(next.getBottomCenter(), WALK);
    }

    private int stage;

    /** The next place of the patrol: along the route, or anywhere around home. Some stay near their leader. */
    private @Nullable BlockPos next() {
        if (!me.route().isEmpty()) return me.route().get(stage++ % me.route().size());
        BlockPos around = me.home();
        if (random.nextBoolean()) for (Guard mate : me.mates()) if (mate.leader() && mate.blockPosition().closerThan(around, 2 * ROUND)) around = mate.blockPosition();
        for (int i = 0; i < 10; i++) {
            BlockPos at = around.offset(random.nextInt((int) ROUND * 2 + 1) - (int) ROUND, 0, random.nextInt((int) ROUND * 2 + 1) - (int) ROUND);
            for (int up : new int[] {0, 1, -1, 2, -2}) if (Cover.free(me.level(), at.above(up))) return at.above(up);
        }
        return null;
    }

    private Vec3 watched = Vec3.ZERO;

    /** Turns the head somewhere else. */
    private void glance() {
        float yaw = me.yBodyRot + random.nextInt(-75, 76);
        watched = me.getEyePosition().add(Vec3.directionFromRotation(random.nextInt(12), yaw).scale(8));
        me.getLookControl().setLookAt(watched.x, watched.y, watched.z, 8, 8);
    }

    private void curious() {
        ready(false);
        if (goal == null || busy++ > GIVES_UP * 2) {
            relax(Call.NOTHING);
            return;
        }
        if (stop > 0) {
            stare(goal.add(0, 1.2, 0));
            if (--stop == 0 && !me.say(Call.CHECKING)) stop = 0;
            return;
        }
        if (inspect(goal)) relax(Call.NOTHING);
    }

    /** Walks to a place and looks around there. Returns whether that is done. */
    private boolean inspect(Vec3 at) {
        if (chores.tick()) return false;
        if (me.position().distanceTo(at) > NEAR && wait == LOOKS_AROUND) {
            if (me.getNavigation().isDone() && !go(at, CAREFUL)) wait--;
            return false;
        }
        if (wait % 20 == 0) glance();
        me.getLookControl().setLookAt(watched.x, watched.y, watched.z, 12, 12);
        return --wait <= 0;
    }

    private void relax(Call call) {
        mood = Mood.CALM;
        goal = null;
        fight = null;
        me.say(call);
        me.nerves.led();
        wait = REST;
        go(me.home().getBottomCenter(), WALK);
    }

    private void fighting() {
        if (enemy == null || !me.hostile(enemy)) {
            if (enemy != null && !enemy.isAlive()) me.say(Call.KILLED);
            enemy = null;
            search();
            return;
        }
        if (chores.urgent() && !sees) {
            chores.tick();
            return;
        }
        if (unseen() > GIVES_UP) {
            callOut(Call.LOST);
            search();
            return;
        }
        fight.tick();
    }

    // Searching

    private void search() {
        mood = Mood.SEARCHING;
        me.duck(false);
        busy = 0;
        stop = random.nextInt(40);
        wait = LOOKS_AROUND;
        goal = enemy == null ? null : lastSeen;
        // Not all of them walk to the same block.
        if (goal != null && !me.mates().isEmpty()) goal = around(goal, 4);
    }

    private Vec3 around(Vec3 at, int far) {
        Vec3 found = DefaultRandomPos.getPosTowards(me, 16, 4, at.add(random.nextInt(-far, far + 1), 0, random.nextInt(-far, far + 1)), Math.PI / 2);
        return found == null || found.distanceTo(at) > 2 * far && at.distanceTo(me.position()) < 14 ? at : found;
    }

    private void searching() {
        ready(true);
        if (busy++ > SEARCHES) {
            relax(Call.CLEAR);
            return;
        }
        if (stop > 0) {
            stop--;
            stare(lastSeen.add(0, 1.4, 0));
            if (stop == 0) me.say(Call.SEARCH);
            return;
        }
        if (busy == 100 && me.outfit() == Outfit.COMMS) chores.report(false);
        if (goal == null || inspect(goal)) {
            goal = around(enemy == null ? me.position() : lastSeen, 10);
            wait = LOOKS_AROUND;
            if (enemy == null && busy > SEARCHES / 3) relax(Call.CLEAR);
        }
    }

    // Helpers

    /** Walks somewhere. If something is in the way that a switch may open, they work that first. Returns whether they are on their way. */
    boolean go(Vec3 at, double speed) {
        Path path = me.getNavigation().createPath(BlockPos.containing(at), 1);
        if (path == null) return false;
        if (!path.canReach() && path.getDistToTarget() > 2 && chores.open(path)) return true;
        return me.getNavigation().moveTo(path, speed);
    }

    void stare(Vec3 at) {
        me.getLookControl().setLookAt(at.x, at.y, at.z, 30, 30);
        if (me.getNavigation().isDone()) face(at);
    }

    /** Turns the body too, so that the gun points the same way. */
    void face(Vec3 at) {
        float yaw = (float) Math.toDegrees(Math.atan2(me.getX() - at.x, at.z - me.getZ())), now = Mth.approachDegrees(me.yBodyRot, yaw, 20);
        me.setYBodyRot(now);
        me.setYRot(now);
    }

    void ready(boolean up) { Shooting.stance(me, new Shooting.Stance(up, Shooting.stance(me).reloading())); }
}
