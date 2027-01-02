package subvoid.mod.guard;

import java.util.ArrayList;
import java.util.Comparator;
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
import subvoid.mod.places.Comms;
import subvoid.sim.guard.Danger;
import subvoid.sim.guard.Notice;

/** What a guard knows, and what they do about it while nobody is there to fight. The fighting is in {@link Fight}. */
final class Mind {
    /** What a guard is up to. */
    enum Mood { CALM, CURIOUS, FIGHTING, SEARCHING }

    private static final int LOOK = 2, REST = 60, REST_MORE = 140, STARES = 25, LOOKS_AROUND = 70, SEARCHES = 700, GIVES_UP = 240;
    static final double WALK = 0.6, CAREFUL = 0.85, RUN = 1.25;
    private static final double ROUND = 14, STEPS = 9, NEAR = 1.6, SHARED = 10, CLOSE_SHOT = 4, TEAM = 24, FLOOR = 4, EXPOSED = 1.5, DANGEROUS = 8, FORBIDDEN = 24, HELPS = 64, WOUND = 0.5;
    private static final int FRESH = 20, ORDERS = 90, RADIO = 30, STANDS_TO = 2400, HELPERS = 4, VISITS = 3, VISIT = 10, TRIP = 1200, SEEN_LATELY = 100;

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
    /** Where they know that people were shot. */
    final Danger danger = new Danger();
    private final Control control;
    /** What they do together with others, or null. */
    private @Nullable Push push;
    private @Nullable Ride ride;
    /** A place on another floor that they visit on their patrol, for how many more walks, and until when. */
    private @Nullable BlockPos visit;
    private int walks;
    private long visits;
    /** Until when they expect trouble, when they tell the others over the radio, and whether they look after shots. */
    private long alert, radio = Long.MAX_VALUE;
    private boolean shots;
    /** The one they come to help, or null. */
    private @Nullable Guard helps;
    private int wait = REST, busy, stop;

    Mind(Guard me) {
        this.me = me;
        random = me.getRandom();
        chores = new Chores(me);
        control = new Control(me);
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

    Control control() { return control; }

    @Nullable Push push() { return push; }

    boolean shoots() { return mood == Mood.FIGHTING && fight != null && fight.shoots(); }

    /** Whether they think about how safe a way is. */
    boolean wary() { return mood != Mood.CALM && (goal != null || enemy != null) || !danger.none(me.level().getGameTime()); }

    /** How much longer a way may be to avoid this place, in steps. */
    double cost(int x, int y, int z) {
        double risk = danger.at(x + 0.5, y, z + 0.5, me.level().getGameTime()), cost = DANGEROUS * risk + (risk >= Danger.DEADLY ? FORBIDDEN : 0);
        if (enemy == null || mood == Mood.CALM) return cost;
        Vec3 eyes = sees ? enemy.getEyePosition() : lastSeen.add(0, 1.62, 0);
        return Cover.clear(me.level(), eyes, new Vec3(x + 0.5, y + 1.2, z + 0.5)) ? cost + EXPOSED : cost;
    }

    /** How dangerous the worst place on a way is. */
    double risk(Path path) {
        double worst = 0, here = danger.at(me.getX(), me.getY(), me.getZ(), me.level().getGameTime());
        long now = me.level().getGameTime();
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            BlockPos at = path.getNodePos(i);
            double there = danger.at(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, now);
            // Whoever is in the middle of it already gets away from it. With others they decide that before.
            if (push != null || there > here || at.distToCenterSqr(me.position()) > NEAR * NEAR) worst = Math.max(worst, there);
        }
        return worst;
    }

    /** How many steps of a way the enemy could see. */
    int exposed(Path path) {
        if (enemy == null) return 0;
        Vec3 eyes = sees ? enemy.getEyePosition() : lastSeen.add(0, 1.62, 0);
        int count = 0;
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) if (Cover.clear(me.level(), eyes, path.getNodePos(i).getBottomCenter().add(0, 1.2, 0))) count++;
        return count;
    }

    void order(boolean flank) { if (fight != null) fight.order(flank); }

    boolean raiseAlarm() { return chores.report(true); }

    void tick() {
        if (me.tickCount % LOOK == me.getId() % LOOK) look();
        if (me.level().getGameTime() >= radio) report();
        control.look();
        if (control.duty()) {
            if (mood == Mood.CALM || !sees && control.stays(enemy == null ? goal == null ? me.position() : goal : lastSeen)) {
                if (mood == Mood.CALM) ready(false);
                if (control.tick()) return;
            } else control.leave();
        }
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
        boolean head = Cover.sight(me.level(), eyes, other.getEyePosition()), body = Cover.sight(me.level(), eyes, other.position().add(0, other.getBbHeight() * 0.55, 0));
        return head && body ? 1 : head || body ? 0.6 : 0;
    }

    private void look() {
        boolean alert = mood != Mood.CALM || me.level().getGameTime() < this.alert;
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
        ride = null;
        helps = null;
        if (mood != Mood.FIGHTING) fight = new Fight(me, this);
        mood = Mood.FIGHTING;
        // Whoever is on the way in with the others stays with them.
        if (push != null && push.step() == Push.Step.GO) fight.push(push.place(me));
        push = null;
        long now = me.level().getGameTime();
        if (now >= alert - STANDS_TO / 2) radio = Math.min(radio, now + RADIO + random.nextInt(RADIO));
        if (called) callOut(others().stream().filter(other -> aware.getOrDefault(other, 0.0) >= 1).count() > 1 ? Call.CONTACT_MANY : Call.CONTACT);
    }

    /** Tells everyone who can hear it where the enemy is. */
    boolean callOut(Call call) {
        if (enemy == null || !me.say(call, compass(lastSeen), (int) Math.round(lastSeen.distanceTo(me.position())))) return false;
        for (Guard mate : me.mates()) if (mate.distanceTo(me) < call.reach()) mate.mind.told(enemy, lastSeen);
        return true;
    }

    /** Tells the whole site, if anyone here has a radio. */
    private void report() {
        radio = Long.MAX_VALUE;
        if (mood != Mood.FIGHTING || enemy == null || me.level().getGameTime() < alert - STANDS_TO / 2) return;
        if (!me.radio()) {
            // Whoever has one and heard the shouting reports it. Without any, someone has to run to a computer.
            if (me.mates().stream().noneMatch(mate -> mate.radio() && mate.distanceTo(me) < Call.CONTACT.reach()) && !sees) chores.report(true);
            return;
        }
        if (!me.radio(Call.RADIO_CONTACT, compass(lastSeen), (int) Math.round(lastSeen.distanceTo(me.position())))) return;
        alarm();
        alert = me.level().getGameTime() + STANDS_TO;
        List<Guard> all = me.comrades();
        for (Guard other : all) other.mind.warned(me, lastSeen);
        // The one at the desk has the program for the alarm. Without them, the signals guard runs to a computer.
        if (all.stream().noneMatch(other -> other.mind.control.duty()) && me.outfit() == Outfit.COMMS && !sees) chores.report(true);
        // A few who are close come to help. The others stay, or the whole site would walk into the same fire.
        List<Guard> help = all.stream().filter(other -> other.mind.free() && other.distanceTo(me) < HELPS && !other.leader()).sorted(Comparator.comparingDouble(other -> other.distanceToSqr(me))).limit(HELPERS).toList();
        for (Guard other : help) other.mind.help(me);
        if (!help.isEmpty()) help.getFirst().reply(Call.ON_WAY);
    }

    /** The other sites of the group hear of it too. They only get mail about it, and nobody comes from there. */
    void alarm() { Comms.report((ServerLevel) me.level(), me.site(), me.member(), BlockPos.containing(lastSeen)); }

    private boolean free() { return (mood == Mood.CALM || mood == Mood.CURIOUS) && !control.duty() && helps == null; }

    /** The radio says that someone is here. */
    private void warned(Guard from, Vec3 at) {
        boolean first = me.level().getGameTime() >= alert;
        alert = me.level().getGameTime() + STANDS_TO;
        visit = null;
        danger.learn(from.mind.danger);
        control.intruder(from, at);
        if (first && mood == Mood.CALM && me.leader()) me.reply(Call.STAND_TO);
    }

    /** Goes to someone who called for help, not to the enemy. */
    private void help(Guard mate) {
        chores.drop();
        helps = mate;
        mood = Mood.CURIOUS;
        goal = mate.position();
        stop = busy = 0;
        shots = false;
        wait = LOOKS_AROUND;
        me.getNavigation().stop();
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
        // Those who get ready together do not run off one by one.
        if (push != null && push.step() != Push.Step.GO) {
            enemy = other;
            lastSeen = at;
            return;
        }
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
        else if (mood != Mood.FIGHTING) {
            wonder(from, Call.SHOTS);
            shots = true;
        }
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
        danger.add(me.getX(), me.getY(), me.getZ(), Danger.HIT, me.level().getGameTime());
        if (source.getEntity() instanceof LivingEntity attacker && !me.friend(attacker) && (!(attacker instanceof Player player) || !player.isCreative() && !player.isSpectator())) alarm(attacker, attacker.position());
        if (fight != null && mood == Mood.FIGHTING) fight.hurt();
        me.say(me.getHealth() < me.getMaxHealth() * WOUND ? Call.WOUNDED : Call.HIT);
    }

    /** They are dead, and nobody waits for them. */
    void died() { push = null; }

    /** A mate has died near them. */
    void lost(Guard mate, DamageSource source) {
        boolean knows = Cover.clear(me.level(), me.getEyePosition(), mate.getEyePosition()) || mate.distanceTo(me) < 24;
        if (!knows) return;
        danger.learn(mate.mind.danger);
        danger.add(mate.getX(), mate.getY(), mate.getZ(), Danger.DEATH, me.level().getGameTime());
        if (mate.leader()) me.nerves.leaderDied();
        else me.nerves.mateDied();
        if (source.getEntity() instanceof LivingEntity killer && me.hostile(killer)) {
            // They only hear about where the shot came from, but not in the wrong room
            Vec3 guess = killer.position().add(random.nextGaussian() * 3, 0, random.nextGaussian() * 3);
            alarm(killer, Cover.clear(me.level(), killer.getEyePosition(), guess.add(0, 1.2, 0)) ? guess : killer.position());
        }
        me.say(mate.leader() ? Call.LEADER_DOWN : Call.MAN_DOWN, mate.alias());
        if (me.nerves.panics() && fight != null) fight.panic();
    }

    // Moods

    /** Stops, and looks at where something was. */
    private void wonder(Vec3 at, Call call) {
        if (mood == Mood.FIGHTING || push != null || helps != null) return;
        boolean calm = mood == Mood.CALM;
        if (mood != Mood.SEARCHING) mood = Mood.CURIOUS;
        chores.drop();
        ride = null;
        shots = false;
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
        if (rides() || chores.tick()) return;
        if (onward != null) {
            // A door with a button is only open for a moment.
            Vec3 to = onward;
            onward = null;
            go(to, RUN);
            return;
        }
        if (!me.getNavigation().isDone()) return;
        if (wait-- > 0) {
            if (wait % 45 == 0) glance();
            return;
        }
        wait = REST + random.nextInt(REST_MORE);
        if (chores.look()) return;
        boolean trouble = me.level().getGameTime() < alert;
        if (!trouble && travels()) return;
        if (!trouble && random.nextInt(8) == 0) me.say(Call.QUIET);
        BlockPos next = next();
        if (next != null) go(next.getBottomCenter(), WALK);
    }

    private int stage;

    /** The next place of the patrol: along the route, or anywhere around home. Some stay near their leader. */
    private @Nullable BlockPos next() {
        if (!me.route().isEmpty()) return me.route().get(stage++ % me.route().size());
        BlockPos around = visit == null ? me.home() : visit;
        if (visit == null && random.nextBoolean()) for (Guard mate : me.mates()) if (mate.leader() && mate.blockPosition().closerThan(around, 2 * ROUND)) around = mate.blockPosition();
        for (int i = 0; i < 10; i++) {
            BlockPos at = around.offset(random.nextInt((int) ROUND * 2 + 1) - (int) ROUND, 0, random.nextInt((int) ROUND * 2 + 1) - (int) ROUND);
            for (int up : new int[] {0, 1, -1, 2, -2}) if (Cover.free(me.level(), at.above(up))) return at.above(up);
        }
        return null;
    }

    private boolean rides() {
        if (ride == null) return false;
        if (ride.tick()) return true;
        ride = null;
        return false;
    }

    /** Now and then a patrol takes the elevator to another floor, and comes back later. Returns whether they are on their way. */
    private boolean travels() {
        long now = me.level().getGameTime();
        if (visit != null) {
            if (walks-- > 0 && now < visits) return false;
            visit = null;
            ride = Ride.find(me, me.home().getY());
            return ride != null;
        }
        if (Math.abs(me.getY() - me.home().getY()) > FLOOR) {
            ride = Ride.find(me, me.home().getY());
            return ride != null;
        }
        if (me.leader() || !me.route().isEmpty() || random.nextInt(VISIT) != 0) return false;
        for (int way : random.nextBoolean() ? new int[] {1, -1} : new int[] {-1, 1}) {
            ride = Ride.find(me, me.getY() + way * LEVEL);
            if (ride == null) continue;
            visit = BlockPos.containing(ride.exit());
            walks = VISITS;
            visits = now + TRIP;
            return true;
        }
        return false;
    }

    /** About how high one level is. */
    private static final int LEVEL = 10;

    /** Where they were going before they stopped to open a door. */
    private @Nullable Vec3 onward;
    private Vec3 watched = Vec3.ZERO;

    /** Turns the head somewhere else. */
    private void glance() {
        float yaw = me.yBodyRot + random.nextInt(-75, 76);
        watched = me.getEyePosition().add(Vec3.directionFromRotation(random.nextInt(12), yaw).scale(8));
        me.getLookControl().setLookAt(watched.x, watched.y, watched.z, 8, 8);
    }

    private void curious() {
        ready(shots || helps != null);
        if (helps != null) {
            come();
            return;
        }
        if (goal == null || busy++ > GIVES_UP * 2) {
            relax(Call.NOTHING);
            return;
        }
        if (stop > 0) {
            stare(goal.add(0, 1.2, 0));
            if (--stop > 0) return;
            // Nobody goes after shots alone if there is someone to go with.
            if (shots && !team().isEmpty()) {
                lastSeen = goal;
                regroup();
            } else me.say(Call.CHECKING);
            return;
        }
        if (inspect(goal)) relax(Call.NOTHING);
    }

    /** Goes to the one who called for help, and joins what they do. */
    private void come() {
        Guard mate = helps;
        if (rides()) return;
        if (!mate.isAlive() || mate.mind.mood == Mood.CALM || busy++ > 4 * GIVES_UP) {
            helps = null;
            goal = mate.position();
            return;
        }
        if (mate.distanceTo(me) < SHARED && Math.abs(mate.getY() - me.getY()) < FLOOR) {
            helps = null;
            if (mate.mind.enemy != null) told(mate.mind.enemy, mate.mind.lastSeen);
            else goal = mate.position();
            return;
        }
        if (!me.getNavigation().isDone() && busy % SEEN_LATELY != 0) return;
        if (Math.abs(mate.getY() - me.getY()) > FLOOR && (ride = Ride.find(me, mate.getY())) != null) return;
        go(mate.position(), RUN);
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
        push = null;
        helps = null;
        shots = false;
        if (call == Call.CLEAR && me.leader() && me.comrades().stream().noneMatch(other -> other.mind.mood == Mood.FIGHTING) && me.radio(Call.ALL_CLEAR)) for (Guard other : me.comrades()) other.mind.control.over();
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
            regroup();
            return;
        }
        fight.tick();
    }

    // Searching

    /** Those around them who are after the same enemy and do not see them now. */
    private List<Guard> team() {
        return me.mates().stream().filter(mate -> mate.distanceTo(me) < TEAM && Math.abs(mate.getY() - me.getY()) < FLOOR && mate.mind.ready()).toList();
    }

    /** Whether someone else may take them along. */
    private boolean ready() { return mood != Mood.CALM && !sees && push == null && helps == null && !me.nerves.panics() && !control.duty() && (mood != Mood.FIGHTING || unseen() > FRESH); }

    /**
     * Goes after an enemy out of sight together with everyone near. The leader plans it, or whoever is first if there is none. Those who are not told to come
     * stay where they are for a moment, and then do it themselves.
     */
    void regroup() {
        if (push != null) return;
        Vec3 at = lastSeen;
        List<Guard> team = team();
        Guard leader = me.leader() ? me : me.mates().stream().filter(mate -> mate.leader() && mate.distanceTo(me) < TEAM && mate.mind.mood != Mood.CALM && !mate.nerves.panics()).findFirst().orElse(null);
        boolean waits = leader != null && leader != me && waited < ORDERS;
        search();
        if (waits) {
            stop = ORDERS - waited;
            waited = ORDERS;
            asks = true;
            return;
        }
        waited = 0;
        Push plan = Push.plan(me, at, team);
        if (plan == null) return;
        for (Guard member : plan.members()) member.mind.join(plan, enemy, at);
    }

    /** How long they have waited for an order, and whether they still do. */
    private int waited;
    private boolean asks;

    private void join(Push plan, @Nullable LivingEntity other, Vec3 at) {
        if (enemy == null) enemy = other;
        lastSeen = at;
        search();
        asks = false;
        waited = stop = 0;
        push = plan;
        me.getNavigation().stop();
    }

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
        if (push != null) {
            if (push.tick(me)) return;
            push = null;
            goal = lastSeen;
            busy = 0;
            wait = LOOKS_AROUND;
        }
        if (busy++ > SEARCHES) {
            relax(Call.CLEAR);
            return;
        }
        if (stop > 0) {
            stop--;
            stare(lastSeen.add(0, 1.4, 0));
            if (stop > 0) return;
            if (asks) {
                asks = false;
                regroup();
            } else me.say(Call.SEARCH);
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
        if (mood != Mood.CALM && risk(path) >= Danger.DEADLY) return false;
        if (!path.canReach() && path.getDistToTarget() > 2 && chores.open(path)) {
            onward = at;
            return true;
        }
        onward = null;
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
