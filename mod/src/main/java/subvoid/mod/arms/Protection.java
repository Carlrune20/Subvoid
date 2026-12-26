package subvoid.mod.arms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.Subvoid;
import subvoid.mod.body.Backpacks;
import subvoid.mod.body.Body;
import subvoid.sim.arms.Armor;
import subvoid.sim.arms.Figure;

/** What worn armor does. Its numbers are in {@code data/subvoid/data_maps/item/armor.json}. */
public final class Protection {
    private static final Codec<Armor> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.INT.fieldOf("class").forGetter(Armor::tier), Codec.DOUBLE.fieldOf("bullets").forGetter(Armor::bullets), Codec.DOUBLE.fieldOf("blades").forGetter(Armor::blades),
            Codec.DOUBLE.fieldOf("blunt").forGetter(Armor::blunt), Codec.DOUBLE.optionalFieldOf("weight", 0.0).forGetter(Armor::weight), Codec.DOUBLE.optionalFieldOf("noise", 0.0).forGetter(Armor::noise)).apply(i, Armor::new));
    private static final DataMapType<Item, Armor> TYPE = DataMapType.builder(Subvoid.id("armor"), Registries.ITEM, CODEC).synced(CODEC, true).build();

    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Subvoid.ID);
    /** Armor used to wear out. Worlds from then would lose worn pieces if the game did not know this. */
    private static final Supplier<DataComponentType<Float>> WORN = COMPONENTS.registerComponentType("worn", b -> b.persistent(Codec.FLOAT).networkSynchronized(ByteBufCodecs.FLOAT));

    /** Damage of the game itself that armor stops the way it stops blades, or pipes. */
    private static final TagKey<DamageType> AS_BLADE = TagKey.create(Registries.DAMAGE_TYPE, Subvoid.id("stopped_as_blade")), AS_BLUNT = TagKey.create(Registries.DAMAGE_TYPE, Subvoid.id("stopped_as_blunt"));

    /** The pieces, and the share of the body that each covers. */
    private enum Cover {
        HEAD(EquipmentSlot.HEAD, 0.2), CHEST(EquipmentSlot.CHEST, 0.45), LEGS(EquipmentSlot.LEGS, 0.25), FEET(EquipmentSlot.FEET, 0.1);

        private final EquipmentSlot slot;
        private final double share;

        Cover(EquipmentSlot slot, double share) {
            this.slot = slot;
            this.share = share;
        }

        static Cover of(Figure.Zone zone) {
            return switch (zone) {
                case HEAD -> HEAD;
                case BODY, ARM -> CHEST;
                case LEG -> LEGS;
                case FOOT -> FEET;
            };
        }
    }

    private Protection() {}

    static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        bus.addListener((RegisterDataMapTypesEvent event) -> event.register(TYPE));
    }

    public static @Nullable Armor armor(ItemStack stack) { return stack.getItemHolder().getData(TYPE); }

    /** All pieces that someone wears. */
    public static List<ItemStack> pieces(LivingEntity wearer) {
        List<ItemStack> pieces = new ArrayList<>();
        for (Cover cover : Cover.values()) if (armor(wearer.getItemBySlot(cover.slot)) != null) pieces.add(wearer.getItemBySlot(cover.slot));
        return pieces;
    }

    /** What everything that someone wears does together. The shares count for as much of the body as each piece covers. */
    public record Overall(double bullets, double blades, double blunt) {}

    public static Overall overall(LivingEntity wearer) {
        double bullets = 0, blades = 0, blunt = 0;
        for (Cover cover : Cover.values()) {
            Armor armor = over(wearer, cover);
            if (armor == null) continue;
            bullets += cover.share * armor.bullets();
            blades += cover.share * armor.blades();
            blunt += cover.share * armor.blunt();
        }
        return new Overall(bullets, blades, blunt);
    }

    /** The weight of armor and backpacks. */
    public static double weight(LivingEntity wearer) { return pieces(wearer).stream().mapToDouble(piece -> armor(piece).weight()).sum() + (wearer instanceof Player player ? Backpacks.weight(player) : 0); }

    public static double noise(LivingEntity wearer) { return pieces(wearer).stream().mapToDouble(piece -> armor(piece).noise()).sum(); }

    private static @Nullable Armor over(LivingEntity wearer, Cover cover) { return armor(wearer.getItemBySlot(cover.slot)); }

    /** Whether the piece over a part of the body stops bullets of this power, so that they do not come out behind it. */
    static boolean stops(LivingEntity wearer, Figure.Zone zone, int power) {
        Armor armor = over(wearer, Cover.of(zone));
        return armor != null && armor.stops(power);
    }

    /** The damage of a bullet that armor leaves. */
    static double bullet(LivingEntity wearer, Figure.Zone zone, int power, double damage) {
        Armor armor = over(wearer, Cover.of(zone));
        return armor == null ? damage : armor.bullet(power, damage);
    }

    /** The same for a blow with a weapon. */
    static double blow(LivingEntity wearer, Figure.Zone zone, Armor.Threat threat, double damage) { return blow(over(wearer, Cover.of(zone)), threat, damage); }

    private static double blow(@Nullable Armor armor, Armor.Threat threat, double damage) { return armor == null ? damage : armor.blow(threat, damage); }

    /** Teeth, arrows and explosions hit all over. Runs after the damage has been brought to the scale of whoever takes it. */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onDamage(LivingDamageEvent.Pre event) {
        boolean blade = event.getSource().is(AS_BLADE);
        if (!blade && !event.getSource().is(AS_BLUNT)) return;
        LivingEntity wearer = event.getEntity();
        double scale = Body.scale(wearer), damage = event.getNewDamage() * scale, left = 0;
        for (Cover cover : Cover.values()) left += blow(over(wearer, cover), blade ? Armor.Threat.BLADE : Armor.Threat.BLUNT, damage * cover.share);
        event.setNewDamage((float) (left / scale));
    }
}
