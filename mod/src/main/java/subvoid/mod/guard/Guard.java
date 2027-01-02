package subvoid.mod.guard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Mods;
import subvoid.mod.arms.Shooting;
import subvoid.mod.content.Ways;
import subvoid.mod.places.Comms;
import subvoid.mod.places.Groups;
import subvoid.sim.faction.Duty;
import subvoid.sim.faction.Handles;
import subvoid.sim.faction.Member;
import subvoid.sim.faction.Rank;
import subvoid.sim.guard.Nerves;
import subvoid.sim.guard.Skill;

/**
 * An armed guard. Guards of one faction who are close to each other are a squad: they only know what they saw themselves and what someone
 * near them called out. What they decide is in {@link Mind}.
 */
public final class Guard extends PathfinderMob {
    private static final EntityDataAccessor<Optional<Component>> SPEECH = SynchedEntityData.defineId(Guard.class, EntityDataSerializers.OPTIONAL_COMPONENT);
    private static final EntityDataAccessor<Boolean> LEADER = SynchedEntityData.defineId(Guard.class, EntityDataSerializers.BOOLEAN);

    /** Visors are green like a uniform. Leaders have red ones, and very few guards one of the others. */
    public static final int RED = 0xFF2A1C;
    private static final int[] OUTLIERS = {0xFFA51F, 0x37C8FF, 0xB06BFF, 0xE8F0FF};
    /** One in this many. */
    private static final int ODD = 20;
    static final String USUAL = "guards";
    /** Instead of a site, and instead of a number in one. */
    public static final long NOWHERE = Long.MIN_VALUE;
    private static final int UNKNOWN = -1;
    private static final int HEALTH = 100;
    private static final double PACE = 0.28, SQUAD = 48, SITE = 128, LEVELS = 64, DOORS = 28;
    private static final float DUCKED = 1.15f, DUCKED_EYES = 0.8f, SEATED = 1.25f, SEATED_EYES = 1.05f;
    /** How far ahead of their eyes a gun reaches, how fast they turn it up, how close to a wall they stand still, and how fast they step away. */
    private static final double GUN = 1.35, APART = 0.15, AWAY = 0.03;
    private static final float TURN = 0.2f;
    private static final int SHOWN = 70, COUNTS = 60, BREATH = 30, POLITE = 18, OVERLAP = 6, ANSWERS = 14;
    /** How far away the voice from someone else's radio is heard. */
    private static final double SPEAKER = 10;
    /** One in this many guards without a leader near them is one. The fourth always is. */
    private static final int LEADERS = 4;

    final Mind mind = new Mind(this);
    final Nerves nerves = new Nerves();
    private Outfit outfit = Outfit.RIFLEMAN;
    private String faction = USUAL, alias = "";
    private Rank rank = Rank.UNIT;
    private long site = NOWHERE;
    private int member = UNKNOWN;
    private boolean dressed;
    /** Only where they are drawn: how far the gun is turned up, from 0 to 1, now and a tick ago. */
    private float raised, raisedBefore;
    private @Nullable BlockPos home;
    private final List<BlockPos> route = new ArrayList<>();
    /** When each thing was last said by them or someone they heard. */
    private final Map<Call, Long> heard = new EnumMap<>(Call.class);
    private long mayTalk;
    private int shown;
    private List<Guard> mates = List.of(), comrades = List.of();
    private long counted = -COUNTS - 1;
    /** What they answer, and when. */
    private @Nullable Call answer;
    private int answers;
    /** Doors that did not open, and until when they keep away from them. */
    private final Map<BlockPos, Long> broken = new HashMap<>();

    public Guard(EntityType<? extends Guard> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    @Override protected PathNavigation createNavigation(Level level) { return new Paths(this, level); }

    static AttributeSupplier.Builder attributes() { return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, PACE).add(Attributes.FOLLOW_RANGE, 48); }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(1, new HeavyDoorGoal(this));
        goalSelector.addGoal(1, new SlidingDoorGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SPEECH, Optional.empty());
        builder.define(LEADER, false);
    }

    // Who they are

    public boolean leader() { return entityData.get(LEADER); }

    Skill skill() { return leader() ? Skill.LEADER : Skill.GUARD; }

    Outfit outfit() { return outfit; }

    String alias() { return alias; }

    public Rank rank() { return rank; }

    /** The id of the site they belong to, or {@link #NOWHERE}. */
    public long site() { return site; }

    /** Their number in the list of that site, or below 0. */
    public int member() { return member; }

    /** Becomes someone from the list of their site, as soon as the world around them runs. */
    private void enlist() {
        if (site == NOWHERE || member != UNKNOWN || !(level() instanceof ServerLevel server)) return;
        Groups.Place place = Groups.of(server).place(site);
        if (place == null) {
            site = NOWHERE;
            return;
        }
        member = Comms.of(server).enlist(place.site(), leader());
        Member who = place.site().member(member);
        alias = who.handle();
        rank = who.rank();
        if (who.duty() == Duty.SIGNALS && outfit != Outfit.COMMS) outfit(Outfit.COMMS.id());
        name();
    }

    /** What they are saying, or null. */
    public @Nullable Component speech() { return entityData.get(SPEECH).orElse(null); }

    /** Those who fight together. Guards of different factions shoot at each other. */
    public void faction(String faction) { this.faction = faction; }

    BlockPos home() { return home == null ? blockPosition() : home; }

    /** Where they walk around, instead of where they were put. */
    public void home(BlockPos home) { this.home = home.immutable(); }

    /** Places that they walk to one after the other, instead of around their home. */
    public void route(List<BlockPos> places) {
        route.clear();
        places.forEach(place -> route.add(place.immutable()));
    }

    List<BlockPos> route() { return route; }

    /** Makes a leader of someone, with a red visor and better aim, or a plain guard. */
    public void lead(boolean leads) {
        if (!dressed) dress();
        if (leads != leader()) visor(leads ? RED : Mods.GREEN);
        entityData.set(LEADER, leads);
        if (rank.leads() != leads) rank = leads ? Rank.VECTOR : Rank.UNIT;
        name();
    }

    /** Dresses them as rifleman, breach, comms or vanguard, with another gun. */
    public void outfit(String name) {
        dress();
        outfit = Outfit.of(name);
        outfit.wear(this, leader() ? RED : Mods.GREEN);
        name();
    }

    /** Changes the color of everything on them that glows, and of their laser. */
    public void visor(int color) {
        for (ItemStack piece : getArmorSlots()) if (!piece.isEmpty()) subvoid.mod.content.Arms.visor(piece, color);
        ItemStack gun = getMainHandItem();
        if (Guns.gun(gun) != null) Guns.fit(gun, new Mods(Guns.mods(gun).fitted(), color));
    }

    @Override
    @SuppressWarnings("deprecation")
    public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType type, @Nullable SpawnGroupData group) {
        dress();
        return super.finalizeSpawn(level, difficulty, type, group);
    }

    /**
     * Puts one down while the world is being made, where nobody may look at other entities. It walks around there, together with all others
     * of its faction who are near.
     *
     * @param site the id of the site they belong to, or {@link #NOWHERE}
     */
    public static void post(ServerLevelAccessor level, BlockPos at, boolean leader, long site) {
        Guard guard = Guards.GUARD.get().create(level.getLevel());
        if (guard == null) return;
        guard.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, guard.random.nextInt(360), 0);
        guard.home(at);
        guard.site = site;
        guard.dress(leader);
        level.addFreshEntityWithPassengers(guard);
    }

    /** Chooses everything about them that nobody has chosen. */
    private void dress() {
        if (dressed) return;
        List<Guard> near = near();
        dress(leader() || near.stream().noneMatch(Guard::leader) && (near.size() >= LEADERS - 1 || random.nextInt(LEADERS) == 0));
    }

    private void dress(boolean leads) {
        dressed = true;
        if (alias.isEmpty()) alias = Handles.any(random.nextLong());
        entityData.set(LEADER, leads);
        if (rank.leads() != leads) rank = leads ? Rank.VECTOR : Rank.UNIT;
        if (getMainHandItem().isEmpty()) {
            outfit = Outfit.any(random);
            outfit.wear(this, leads ? RED : random.nextInt(ODD) == 0 ? OUTLIERS[random.nextInt(OUTLIERS.length)] : Mods.GREEN);
        }
        name();
    }

    private void name() { setCustomName(Component.translatable("subvoid.guard.name", rank.title, alias)); }

    /** What they are up to: calm, curious, fighting or searching. */
    public String mood() { return mind.mood().name().toLowerCase(Locale.ROOT); }

    /** Sends them to the next computer to raise the alarm. Returns whether there is one. */
    public boolean raiseAlarm() { return mind.raiseAlarm(); }

    /** Asks the one at the desk over the radio to open or shut the nearest door. Returns whether someone answers. */
    public boolean askControl(boolean open) {
        return level() instanceof ServerLevel server && Ways.gates(server, position(), DOORS).stream().findFirst().map(gate -> mind.control().ask(gate, open)).orElse(false);
    }

    /** Whether they have the desk from which doors are worked. */
    public boolean operator() { return mind.control().duty(); }

    /** Whether they have lost their nerve, which happens when their leader dies. */
    public boolean panics() { return nerves.panics(); }

    // The squad

    private List<Guard> near() { return level().getEntitiesOfClass(Guard.class, new AABB(blockPosition()).inflate(SQUAD), other -> other != this && other.isAlive() && other.faction.equals(faction)); }

    List<Guard> mates() {
        mates = mates.stream().filter(LivingEntity::isAlive).toList();
        return mates;
    }

    /** Everyone of their faction at the same site. The radio reaches them, wherever they are. */
    List<Guard> comrades() {
        long now = level().getGameTime();
        if (now - counted > COUNTS || now < counted) {
            counted = now;
            comrades = level().getEntitiesOfClass(Guard.class, new AABB(blockPosition()).inflate(SITE, LEVELS, SITE), other -> other != this && other.isAlive() && other.faction.equals(faction) && (site == NOWHERE || other.site == NOWHERE || other.site == site));
        }
        return comrades.stream().filter(LivingEntity::isAlive).toList();
    }

    /** Whether they carry a radio. Leaders and signals guards do, and whoever sits at the desk. */
    boolean radio() { return leader() || outfit == Outfit.COMMS || mind.control().duty(); }

    /** Says something into the radio. Everyone close to someone with a radio hears it too. */
    boolean radio(Call call, Object... words) {
        Component said = put(call, words);
        if (said == null) return false;
        Component line = Component.translatable("subvoid.guard.radio", alias, said).withStyle(ChatFormatting.DARK_GREEN);
        List<Guard> sets = comrades().stream().filter(Guard::radio).toList();
        for (Guard other : sets) other.heard.put(call, level().getGameTime());
        for (ServerPlayer player : ((ServerLevel) level()).players()) if (player.distanceTo(this) < call.reach() || sets.stream().anyMatch(other -> other.distanceTo(player) < SPEAKER)) player.sendSystemMessage(line);
        return true;
    }

    /** Answers someone in a moment. */
    void reply(Call call) {
        answer = call;
        answers = ANSWERS + random.nextInt(ANSWERS);
    }

    /** All blocks of closed doors around them that they know how to open. */
    Set<BlockPos> doors() {
        if (!(level() instanceof ServerLevel server)) return Set.of();
        Set<BlockPos> blocks = new HashSet<>();
        for (Ways.Gate gate : Ways.gates(server, position(), DOORS)) if (gate.shut() && broken.getOrDefault(gate.mover(), 0L) <= server.getGameTime()) blocks.addAll(gate.blocks());
        return blocks;
    }

    void broken(BlockPos door, long until) { broken.put(door, until); }

    /** Whether they sit at a desk. */
    public boolean seated() { return hasPose(Pose.SITTING); }

    void sit(boolean down) { if (down != seated()) setPose(down ? Pose.SITTING : Pose.STANDING); }

    boolean friend(LivingEntity other) { return other instanceof Guard guard && guard.faction.equals(faction); }

    /** Whether they shoot at someone on sight. */
    boolean hostile(LivingEntity other) {
        if (other == this || !other.isAlive() || friend(other)) return false;
        if (other instanceof Player player) return !player.isCreative() && !player.isSpectator();
        return other instanceof Guard || mind.grudge(other);
    }

    /**
     * Says something. It stands over their head, everyone close enough to hear it reads it in the chat, and so do their mates learn it.
     *
     * @return whether they said it. Nobody repeats what was just said, or talks over others
     */
    boolean say(Call call, Object... words) {
        Component said = put(call, words);
        if (said == null) return false;
        for (ServerPlayer player : ((ServerLevel) level()).players()) if (player.distanceTo(this) < call.reach()) player.sendSystemMessage(Component.translatable("subvoid.guard.says", alias, said).withStyle(ChatFormatting.GREEN));
        return true;
    }

    /** Shows their words over their head, and returns them, or null if they keep quiet. */
    private @Nullable Component put(Call call, Object... words) {
        long now = level().getGameTime();
        if (now < mayTalk && !call.urgent() || now - heard.getOrDefault(call, Long.MIN_VALUE / 2) < call.pause()) return null;
        Component said = Component.translatable(call.key() + random.nextInt(call.ways), words);
        entityData.set(SPEECH, Optional.of(said));
        shown = SHOWN;
        heard.put(call, now);
        mayTalk = now + BREATH;
        for (Guard mate : mates()) if (mate.distanceTo(this) < call.reach()) {
            mate.heard.put(call, now);
            mate.mayTalk = Math.max(mate.mayTalk, now + POLITE + random.nextInt(OVERLAP));
        }
        return said;
    }

    // Living

    @Override
    protected void customServerAiStep() {
        dress();
        enlist();
        if (home == null) home = blockPosition();
        if (tickCount % 20 == getId() % 20 || mates.isEmpty() && tickCount < 5) {
            mates = near();
            if (nerves.leaderless() && mates.stream().anyMatch(Guard::leader)) nerves.led();
        }
        if (shown > 0 && --shown == 0) entityData.set(SPEECH, Optional.empty());
        if (answer != null && --answers <= 0) {
            if (mind.control().duty()) radio(answer);
            else say(answer);
            answer = null;
        }
        if (nerves.tick()) say(Call.STEADY);
        mind.tick();
        if (getNavigation().isDone() && onGround() && !seated()) stepAway();
    }

    /** Shoulders and arms are wider than what cannot go through walls. Whoever stands still keeps a little distance, or they would stick out on the other side. */
    private void stepAway() {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Vec3 way = Vec3.atLowerCornerOf(side.getNormal());
            if (!free(way.scale(APART)) && free(way.scale(-APART))) setDeltaMovement(getDeltaMovement().subtract(way.scale(AWAY)));
        }
    }

    private boolean free(Vec3 step) { return level().noCollision(this, getBoundingBox().move(step).deflate(0, 0.01, 0)); }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) return;
        raisedBefore = raised;
        raised = Mth.clamp(raised + (ducked() || blocked() ? TURN : -TURN), 0, 1);
    }

    /** Whether something is so close ahead that the gun would stick through it. */
    private boolean blocked() {
        Vec3 ahead = Shooting.stance(this).aiming() ? getViewVector(1) : Vec3.directionFromRotation(0, yBodyRot);
        return level().clip(new ClipContext(getEyePosition(), getEyePosition().add(ahead.scale(GUN)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS;
    }

    /** How far they turned the gun up before a wall or behind cover, from 0 to 1. */
    public float raised(float partialTick) { return Mth.lerp(partialTick, raisedBefore, raised); }

    /** Hides behind something low, or stands up again. */
    void duck(boolean down) { setPose(down ? Pose.CROUCHING : Pose.STANDING); }

    boolean ducked() { return hasPose(Pose.CROUCHING); }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) { return pose == Pose.CROUCHING ? EntityDimensions.scalable(0.6f, DUCKED).withEyeHeight(DUCKED_EYES) : pose == Pose.SITTING ? EntityDimensions.scalable(0.6f, SEATED).withEyeHeight(SEATED_EYES) : super.getDefaultDimensions(pose); }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() instanceof LivingEntity attacker && friend(attacker)) return false;
        boolean hurt = super.hurt(source, amount);
        if (hurt && isAlive() && !level().isClientSide) mind.hurt(source);
        return hurt;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level().isClientSide || !dead) return;
        entityData.set(SPEECH, Optional.empty());
        for (Guard mate : near()) mate.mind.lost(this, source);
        mind.died();
        if (site != NOWHERE && member != UNKNOWN) Comms.of((ServerLevel) level()).lost((ServerLevel) level(), site, member);
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean byPlayer) {
        ItemStack gun = getMainHandItem();
        if (byPlayer && Guns.gun(gun) != null && Guns.ammo(Guns.loaded(gun).ammo()) != null) spawnAtLocation(new ItemStack(Guns.loaded(gun).ammo(), 4 + random.nextInt(Math.max(1, Guns.gun(gun).magazine()))));
        super.dropCustomDeathLoot(level, source, byPlayer);
    }

    // There are no voices yet. They sound like players when they are hurt, and are silent otherwise.
    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.PLAYER_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.PLAYER_DEATH; }

    @Override protected boolean shouldDespawnInPeaceful() { return false; }
    @Override public boolean canBeLeashed() { return false; }
    @Override public int getMaxFallDistance() { return 3; }

    // Saving

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Dressed", dressed);
        tag.putBoolean("Leader", leader());
        tag.putString("Outfit", outfit.id());
        tag.putString("Faction", faction);
        tag.putString("Alias", alias);
        tag.putString("Rank", rank.name());
        if (site != NOWHERE) tag.putLong("Site", site);
        if (member != UNKNOWN) tag.putInt("Member", member);
        if (home != null) tag.put("Home", NbtUtils.writeBlockPos(home));
        ListTag places = new ListTag();
        for (BlockPos place : route) places.add(NbtUtils.writeBlockPos(place));
        if (!places.isEmpty()) tag.put("Route", places);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        dressed = tag.getBoolean("Dressed");
        entityData.set(LEADER, tag.getBoolean("Leader"));
        outfit = Outfit.of(tag.getString("Outfit"));
        faction = tag.contains("Faction") ? tag.getString("Faction") : USUAL;
        alias = tag.getString("Alias");
        rank = Arrays.stream(Rank.values()).filter(each -> each.name().equals(tag.getString("Rank"))).findFirst().orElse(leader() ? Rank.VECTOR : Rank.UNIT);
        site = tag.contains("Site") ? tag.getLong("Site") : NOWHERE;
        member = tag.contains("Member") ? tag.getInt("Member") : UNKNOWN;
        home = NbtUtils.readBlockPos(tag, "Home").orElse(null);
        route.clear();
        for (Tag place : tag.getList("Route", Tag.TAG_INT_ARRAY)) if (place instanceof net.minecraft.nbt.IntArrayTag at && at.size() == 3) route.add(new BlockPos(at.get(0).getAsInt(), at.get(1).getAsInt(), at.get(2).getAsInt()));
    }
}
