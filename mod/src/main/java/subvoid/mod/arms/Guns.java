package subvoid.mod.arms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.Subvoid;
import subvoid.mod.content.PowerCell;
import subvoid.mod.content.PowerCellItem;
import subvoid.sim.arms.Ammo;
import subvoid.sim.arms.Gun;
import subvoid.sim.arms.Mod;

/** The numbers of guns and ammo, loaded from {@code data/subvoid/data_maps/item} and sent to clients, and everything else that guns need. */
public final class Guns {
    private static final Codec<Gun.Aim> AIM = RecordCodecBuilder.create(i -> i.group(Codec.DOUBLE.fieldOf("spread").forGetter(Gun.Aim::spread), Codec.DOUBLE.fieldOf("aimed_spread").forGetter(Gun.Aim::aimedSpread), Codec.DOUBLE.fieldOf("kick").forGetter(Gun.Aim::kick),
            Codec.DOUBLE.fieldOf("sway").forGetter(Gun.Aim::sway), Codec.DOUBLE.fieldOf("zoom").forGetter(Gun.Aim::zoom), Codec.INT.fieldOf("ticks").forGetter(Gun.Aim::ticks)).apply(i, Gun.Aim::new));
    private static final Codec<Gun> GUN = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("caliber").forGetter(Gun::caliber),
            Codec.DOUBLE.fieldOf("damage").forGetter(Gun::damage),
            Codec.INT.fieldOf("power").forGetter(Gun::power),
            Codec.INT.fieldOf("shots_per_minute").forGetter(Gun::rate),
            Codec.INT.fieldOf("magazine").forGetter(Gun::magazine),
            Codec.BOOL.fieldOf("automatic").forGetter(Gun::automatic),
            Codec.DOUBLE.fieldOf("bullet_speed").forGetter(Gun::speed),
            Codec.DOUBLE.fieldOf("full_damage_range").forGetter(Gun::range),
            AIM.fieldOf("aim").forGetter(Gun::aim),
            Codec.INT.fieldOf("reload_ticks").forGetter(Gun::reloadTicks),
            Codec.BOOL.optionalFieldOf("one_by_one", false).forGetter(Gun::oneByOne),
            Codec.STRING.fieldOf("sound").forGetter(Gun::sound)).apply(i, Gun::new));
    private static final Codec<Ammo> AMMO = RecordCodecBuilder.create(i -> i.group(Codec.STRING.fieldOf("caliber").forGetter(Ammo::caliber), Codec.DOUBLE.fieldOf("damage").forGetter(Ammo::damage), Codec.INT.fieldOf("power").forGetter(Ammo::power),
            Codec.INT.optionalFieldOf("pellets", 1).forGetter(Ammo::pellets), Codec.DOUBLE.optionalFieldOf("scatter", 0.0).forGetter(Ammo::scatter)).apply(i, Ammo::new));

    private static final DataMapType<Item, Gun> GUNS = DataMapType.builder(Subvoid.id("gun"), Registries.ITEM, GUN).synced(GUN, true).build();
    private static final DataMapType<Item, Ammo> ROUNDS = DataMapType.builder(Subvoid.id("ammo"), Registries.ITEM, AMMO).synced(AMMO, true).build();

    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Subvoid.ID);
    private static final Supplier<DataComponentType<Loaded>> LOADED = COMPONENTS.registerComponentType("loaded", b -> b.persistent(Loaded.CODEC).networkSynchronized(Loaded.STREAM));
    private static final Supplier<DataComponentType<Mods>> MODS = COMPONENTS.registerComponentType("mods", b -> b.persistent(Mods.CODEC).networkSynchronized(Mods.STREAM));

    /** Which lights of a gun are switched on, one bit for each {@link Mod}. */
    private static final Supplier<DataComponentType<Integer>> LIT = COMPONENTS.registerComponentType("lit", b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    private static final int USUALLY_LIT = 1 << Mod.LASER.ordinal();
    private static final Map<Mod, TagKey<Item>> FITS = Arrays.stream(Mod.values()).collect(Collectors.toMap(mod -> mod, mod -> TagKey.create(Registries.ITEM, Subvoid.id("fits/" + Mods.name(mod)))));

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Subvoid.ID);
    public static final Supplier<EntityType<Target>> TARGET = ENTITIES.register("target", () -> EntityType.Builder.of(Target::new, MobCategory.MISC).sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(10).build("target"));

    private static final DeferredRegister<SoundEvent> SOUND_EVENTS = DeferredRegister.create(Registries.SOUND_EVENT, Subvoid.ID);
    private static final Map<String, Supplier<SoundEvent>> SOUNDS = new LinkedHashMap<>();

    static final ResourceKey<DamageType> BULLET = ResourceKey.create(Registries.DAMAGE_TYPE, Subvoid.id("bullet"));

    static {
        for (String gun : List.of("pistol", "revolver", "smg", "shotgun", "rifle", "marksman", "sniper", "machine_gun", "pulse", "coil")) for (String way : List.of("", ".quiet")) register("gun." + gun + way);
        for (String name : List.of("gun.empty", "gun.reload_start", "gun.reload_end", "gun.shell", "gun.part", "gun.switch", "echo.open", "echo.open_big", "echo.walls",
                "impact.concrete", "impact.metal", "impact.soft", "impact.flesh", "bullet.flyby", "glass.crack", "glass.break",
                "armor.hit", "armor.rattle", "melee.swing", "melee.cut", "melee.thud", "melee.wall", "melee.pry", "melee.wrench", "melee.forced")) register(name);
    }

    private static void register(String name) { SOUNDS.put(name, SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(Subvoid.id(name)))); }

    private Guns() {}

    public static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        ENTITIES.register(bus);
        SOUND_EVENTS.register(bus);
        Shooting.ATTACHMENTS.register(bus);
        Protection.register(bus);
        bus.addListener(Guns::registerMaps);
        bus.addListener(GunInput::register);
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(TARGET.get(), Target.attributes().build()));
    }

    private static void registerMaps(RegisterDataMapTypesEvent event) {
        event.register(GUNS);
        event.register(ROUNDS);
        event.register(MeleeItem.TYPE);
    }

    /** The numbers of a gun with everything that is fitted to it, or null for anything that does not shoot. */
    public static @Nullable Gun gun(ItemStack stack) {
        Gun gun = stack.getItemHolder().getData(GUNS);
        return gun == null ? null : mods(stack).on(gun);
    }

    public static Mods mods(ItemStack gun) { return gun.getOrDefault(MODS, Mods.NONE); }

    public static void fit(ItemStack gun, Mods mods) { gun.set(MODS, mods); }

    /** Whether a gun has a place for something. The tags {@code subvoid:fits/...} say so. */
    public static boolean fits(ItemStack gun, Mod mod) { return gun.is(FITS.get(mod)); }

    public static boolean canBeLit(Mod mod) { return mod == Mod.LASER || mod == Mod.FLASHLIGHT; }

    /** Whether the laser or the flashlight of a gun is switched on. */
    public static boolean lit(ItemStack gun, Mod mod) { return mods(gun).has(mod) && (gun.getOrDefault(LIT, USUALLY_LIT) >> mod.ordinal() & 1) == 1; }

    /** Switches the laser or the flashlight of a gun. */
    public static void light(ItemStack gun, Mod mod, boolean on) {
        int lit = gun.getOrDefault(LIT, USUALLY_LIT), bit = 1 << mod.ordinal();
        if ((lit & bit) != 0 != on) gun.set(LIT, lit ^ bit);
    }

    /** Whether others can see the laser or the flashlight of someone's gun now. Those who are no players only use lasers while they aim. */
    public static boolean lit(LivingEntity holder, Mod mod) {
        return lit(holder.getMainHandItem(), mod) && holder.isAlive() && !holder.isSpectator() && (mod != Mod.LASER || holder instanceof Player || Shooting.stance(holder).aiming());
    }

    public static @Nullable Ammo ammo(Item item) { return BuiltInRegistries.ITEM.wrapAsHolder(item).getData(ROUNDS); }

    public static Loaded loaded(ItemStack gun) { return gun.getOrDefault(LOADED, Loaded.NEW); }

    public static void load(ItemStack gun, Loaded loaded) { gun.set(LOADED, loaded); }

    public static SoundEvent sound(String name) { return SOUNDS.get(SOUNDS.containsKey(name) ? name : name.endsWith(".quiet") ? "gun.pistol.quiet" : "gun.pistol").get(); }

    /** How often something can be shot. A cell has as many rounds as its charge is enough for. */
    static int rounds(ItemStack stack) { return stack.getItem() instanceof PowerCellItem ? PowerCell.shots(stack) : stack.getCount(); }

    /** All ammo that fits a gun and that a player has, and how much of it. In creative mode they have everything. */
    public static Map<Item, Integer> supply(Player player, Gun gun) {
        Map<Item, Integer> supply = new LinkedHashMap<>();
        if (player.hasInfiniteMaterials()) {
            for (Item item : BuiltInRegistries.ITEM.getDataMap(ROUNDS).keySet().stream().map(BuiltInRegistries.ITEM::get).sorted((a, b) -> Integer.compare(Item.getId(a), Item.getId(b))).toList())
                if (ammo(item).caliber().equals(gun.caliber())) supply.put(item, Integer.MAX_VALUE);
            return supply;
        }
        for (ItemStack stack : player.getInventory().items) {
            Ammo ammo = stack.isEmpty() ? null : ammo(stack.getItem());
            if (ammo != null && ammo.caliber().equals(gun.caliber())) {
                int rounds = rounds(stack);
                if (rounds > 0) supply.merge(stack.getItem(), rounds, Integer::sum);
            }
        }
        return supply;
    }

    /**
     * What a player would load now, or null if there is nothing to load.
     *
     * @param other whether they want something else than what is in the gun
     */
    public static @Nullable Item next(Player player, Gun gun, Loaded loaded, boolean other) {
        List<Item> kinds = List.copyOf(supply(player, gun).keySet());
        int now = kinds.indexOf(loaded.ammo());
        if (other) {
            if (kinds.isEmpty() || kinds.size() == 1 && now == 0) return null;
            return kinds.get((now + 1) % kinds.size());
        }
        if (now >= 0) return loaded.rounds() < gun.magazine() ? loaded.ammo() : null;
        return kinds.isEmpty() || loaded.rounds() > 0 ? null : kinds.getFirst();
    }
}
