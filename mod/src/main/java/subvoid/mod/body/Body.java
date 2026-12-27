package subvoid.mod.body;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.function.Supplier;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Protection;
import subvoid.sim.arms.Armor;
import subvoid.sim.body.Vitals;

/** Health and hunger of players, both from 0 to 100, in place of Minecraft's own. */
public final class Body {
    private static final int MAX_HEALTH = 100;
    /** Minecraft's damage, healing and food are made for 20 points. */
    private static final int SCALE = MAX_HEALTH / Player.MAX_HEALTH;
    private static final int SYNC_EVERY = 4, GAME_MASTER = 2;

    /** Minecraft's own hunger only tells the client whether it may sprint. It is too low to heal, and too high to starve. */
    private static final int CAN_SPRINT = 17, WINDED = 6;

    public static final ResourceKey<DamageType> BLED_TO_DEATH = ResourceKey.create(Registries.DAMAGE_TYPE, Subvoid.id("bleeding"));
    private static final TagKey<DamageType> CAUSES_BLEEDING = TagKey.create(Registries.DAMAGE_TYPE, Subvoid.id("causes_bleeding"));
    /** Damage that counts out of 100, and those who have that much health. */
    private static final TagKey<DamageType> FULL_SCALE = TagKey.create(Registries.DAMAGE_TYPE, Subvoid.id("full_scale"));
    private static final TagKey<EntityType<?>> FULL_SCALE_HEALTH = TagKey.create(Registries.ENTITY_TYPE, Subvoid.id("full_scale_health"));
    private static final ResourceLocation TIRED = Subvoid.id("tired"), LADEN = Subvoid.id("laden");
    private static final AttributeModifier SLOWER = new AttributeModifier(TIRED, -0.15, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    private static final Codec<Vitals> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.DOUBLE.fieldOf("hunger").forGetter(Vitals::hunger), Codec.DOUBLE.fieldOf("stamina").forGetter(Vitals::stamina),
            Codec.INT.optionalFieldOf("bleeding", 0).forGetter(Vitals::bleeding), Codec.INT.optionalFieldOf("painkillers", 0).forGetter(Vitals::painkillers), Codec.BOOL.optionalFieldOf("can_sprint", true).forGetter(Vitals::canSprint)).apply(i, Vitals::new));
    private static final StreamCodec<ByteBuf, Vitals> STREAM = StreamCodec.composite(ByteBufCodecs.DOUBLE, Vitals::hunger, ByteBufCodecs.DOUBLE, Vitals::stamina,
            ByteBufCodecs.VAR_INT, Vitals::bleeding, ByteBufCodecs.VAR_INT, Vitals::painkillers, ByteBufCodecs.BOOL, Vitals::canSprint, Vitals::new);

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Subvoid.ID);
    /** Clients only know their own. */
    private static final Supplier<AttachmentType<Vitals>> VITALS = ATTACHMENTS.register("vitals", () -> AttachmentType.builder(() -> new Vitals()).serialize(CODEC).sync((holder, to) -> holder == to, STREAM).build());
    /** Where someone last stood, for those who fall out of the world. */
    private static final Supplier<AttachmentType<Vec3>> LAST_GROUND = ATTACHMENTS.register("last_ground", () -> AttachmentType.builder(() -> Vec3.ZERO).build());

    private Body() {}

    public static void register(IEventBus bus) {
        ATTACHMENTS.register(bus);
        Backpacks.register(bus);
        bus.addListener((EntityAttributeModificationEvent event) -> event.add(EntityType.PLAYER, Attributes.MAX_HEALTH, MAX_HEALTH));
    }

    public static Vitals vitals(Player player) { return player.getData(VITALS); }

    /** Whether hunger and wounds matter to them. */
    public static boolean mortal(Player player) { return player.isAlive() && !player.getAbilities().invulnerable; }

    /** What damage has to be multiplied by to count out of 100, for someone with this kind of health. */
    public static double scale(LivingEntity entity) { return entity.getType().is(FULL_SCALE_HEALTH) ? 1 : SCALE; }

    /** How many times as much breath everything takes someone, because of what they wear. */
    public static double effort(Player player) { return Armor.breath(Protection.weight(player)); }

    static Vec3 lastGround(Player player) { return player.getData(LAST_GROUND); }

    public static void set(ServerPlayer player, Vitals vitals) {
        player.setData(VITALS, vitals);
        player.syncData(VITALS);
    }

    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) tick(player);
        // In peaceful worlds the client feeds its player by itself.
        else if (event.getEntity().isLocalPlayer()) feed(event.getEntity(), vitals(event.getEntity()));
    }

    /** Keeps Minecraft's own hunger where it does nothing but allow or forbid sprinting. */
    private static void feed(Player player, Vitals vitals) {
        player.getFoodData().setFoodLevel(!mortal(player) || vitals.canSprint() ? CAN_SPRINT : WINDED);
        player.getFoodData().setSaturation(0);
        player.getFoodData().setExhaustion(0);
    }

    /** One tick in the life of a player. */
    public static void tick(ServerPlayer player) {
        Vitals vitals = vitals(player);
        if (player.onGround()) player.setData(LAST_GROUND, player.position());
        boolean mortal = mortal(player);
        if (mortal) {
            health(player, vitals, vitals.tick(player.getHealth() < player.getMaxHealth(), player.isSprinting(), effort(player)));
            if (!vitals.canSprint() && player.isSprinting()) player.setSprinting(false);
        }
        feed(player, vitals);
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.hasModifier(TIRED) != (mortal && vitals.fatigue() == Vitals.Fatigue.HEAVY)) {
            if (speed.hasModifier(TIRED)) speed.removeModifier(TIRED);
            else speed.addTransientModifier(SLOWER);
        }
        double slower = mortal ? Armor.slower(Protection.weight(player)) : 0;
        if (speed != null && slower != (speed.getModifier(LADEN) == null ? 0 : -speed.getModifier(LADEN).amount())) {
            speed.removeModifier(LADEN);
            if (slower > 0) speed.addTransientModifier(new AttributeModifier(LADEN, -slower, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        if (player.tickCount % SYNC_EVERY == 0 && mortal) player.syncData(VITALS);
    }

    /** Changes health without the red flash and the pause of a hit, unless it kills. */
    private static void health(ServerPlayer player, Vitals vitals, int change) {
        if (change == 0) return;
        if (player.getHealth() + change > 0) player.setHealth(player.getHealth() + change);
        else player.hurt(vitals.bleeding() > 0 ? new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(BLED_TO_DEATH)) : player.damageSources().starve(), MAX_HEALTH);
    }

    /** Runs after armor, which is made for Minecraft's numbers. Our own damage counts out of 100, and has to be less for Minecraft's creatures. */
    @SubscribeEvent
    static void onDamage(LivingDamageEvent.Pre event) {
        boolean ours = event.getSource().is(FULL_SCALE), full = event.getEntity().getType().is(FULL_SCALE_HEALTH);
        if (full && !ours) event.setNewDamage(event.getNewDamage() * SCALE);
        else if (ours && !full) event.setNewDamage(event.getNewDamage() / SCALE);
    }

    @SubscribeEvent
    static void onHit(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getNewDamage() <= 0) return;
        vitals(player).hit(event.getNewDamage(), event.getSource().is(CAUSES_BLEEDING));
        if (player.isUsingItem() && player.getUseItem().getItem() instanceof SupplyItem item && item.supply.medicine) player.stopUsingItem();
    }

    /** Potions and the like heal as much of a player as before. Minecraft's healing in peaceful worlds is left out. */
    @SubscribeEvent
    static void onHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (event.getAmount() == 1 && player.level().getDifficulty() == Difficulty.PEACEFUL && player.tickCount % 20 == 0) event.setCanceled(true);
        else event.setAmount(event.getAmount() * SCALE);
    }

    @SubscribeEvent
    static void onJump(LivingEvent.LivingJumpEvent event) { if (event.getEntity() instanceof ServerPlayer player && mortal(player)) vitals(player).jump(); }

    // Minecraft's food still feeds people

    @SubscribeEvent
    static void onEat(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof Player player) || !mortal(player)) return;
        FoodProperties food = food(event.getItem(), player);
        if (food != null && !food.canAlwaysEat() && full(player)) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onEaten(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        FoodProperties food = food(event.getItem(), player);
        if (food != null) vitals(player).eat(food.nutrition() * SCALE);
    }

    private static FoodProperties food(ItemStack stack, Player player) { return stack.getFoodProperties(player); }

    static boolean full(Player player) { return vitals(player).hunger() > Vitals.MAX - 1; }

    /** Players from older worlds still have 20 points of health. */
    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        AttributeInstance health = event.getEntity().getAttribute(Attributes.MAX_HEALTH);
        if (health == null || health.getBaseValue() != Player.MAX_HEALTH) return;
        health.setBaseValue(MAX_HEALTH);
        event.getEntity().setHealth(event.getEntity().getHealth() * SCALE);
    }

    @SubscribeEvent
    static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!event.isEndConquered() && event.getEntity() instanceof ServerPlayer player) set(player, new Vitals(Vitals.RESPAWN_HUNGER, Vitals.MAX, 0, 0));
    }

    /** {@code /subvoid body <health|hunger|bleeding> <value>}, for trying things out. */
    @SubscribeEvent
    static void onCommands(RegisterCommandsEvent event) {
        var body = Commands.literal("body");
        for (String what : new String[] {"health", "hunger", "bleeding"})
            body.then(Commands.literal(what).then(Commands.argument("value", DoubleArgumentType.doubleArg(0, Vitals.MAX)).executes(context -> {
                ServerPlayer player = context.getSource().getPlayerOrException();
                double value = DoubleArgumentType.getDouble(context, "value");
                Vitals now = vitals(player);
                switch (what) {
                    case "health" -> player.setHealth(Math.max(1, (float) value));
                    case "hunger" -> set(player, new Vitals(value, now.stamina(), now.bleeding(), now.painkillers()));
                    default -> set(player, new Vitals(now.hunger(), now.stamina(), (int) value, now.painkillers()));
                }
                return 1;
            })));
        event.getDispatcher().register(Commands.literal(Subvoid.ID).requires(source -> source.hasPermission(GAME_MASTER)).then(body));
    }
}
