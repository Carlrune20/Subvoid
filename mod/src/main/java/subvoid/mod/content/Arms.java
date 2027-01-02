package subvoid.mod.content;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.AmmoItem;
import subvoid.mod.arms.GunItem;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.MeleeItem;
import subvoid.mod.arms.Mods;
import subvoid.mod.arms.PartItem;
import subvoid.mod.arms.Protection;
import subvoid.mod.guard.GuardEgg;
import subvoid.sim.arms.Mod;

/** Weapons and armor. Their numbers are in the data files. Guns without any cannot shoot yet. */
public final class Arms {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Subvoid.ID);
    private static final DeferredRegister<ArmorMaterial> MATERIALS = DeferredRegister.create(Registries.ARMOR_MATERIAL, Subvoid.ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Subvoid.ID);

    public static final List<DeferredItem<GunItem>> GUNS = guns("cs_p04", "br_r50", "vx_k19", "vx_sm2", "cs_pd9", "br_sg12", "cs_sg8", "cs_cr3", "kd_ar14", "cs_ar20",
            "kd_br7", "kd_dm11", "kd_sr40", "cs_hs50", "br_mg6", "br_rl2", "ux_lp1", "ux_pr3", "ux_rg9");
    public static final List<DeferredItem<AmmoItem>> AMMO = Stream.of("ammo_9mm", "ammo_9mm_ap", "ammo_9mm_hp", "ammo_buckshot", "ammo_slug", "ammo_5_56mm", "ammo_5_56mm_ap", "ammo_5_56mm_hp", "ammo_7_62mm", "ammo_7_62mm_ap", "ammo_7_62mm_hp")
            .map(name -> ITEMS.registerItem(name, AmmoItem::new)).toList();
    /** What can be fitted to guns. Grips come later, when recoil does more. */
    public static final Map<Mod, DeferredItem<PartItem>> PARTS = new EnumMap<>(Mod.class);

    static { for (Mod mod : Mod.values()) if (mod != Mod.GRIP) PARTS.put(mod, ITEMS.registerItem("mod_" + Mods.name(mod), p -> new PartItem(p, mod))); }

    public static final DeferredItem<DeferredSpawnEggItem> TARGET = ITEMS.registerItem("target_spawner", p -> new DeferredSpawnEggItem(Guns.TARGET, 0xFFFFFF, 0xFFFFFF, p) {
        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) { lines.add(Component.translatable("subvoid.target").withStyle(ChatFormatting.GRAY)); }
    });
    public static final DeferredItem<GuardEgg> GUARD = ITEMS.registerItem("guard_spawner", GuardEgg::new);
    public static final List<DeferredItem<MeleeItem>> MELEE = List.of(melee("steel_pipe", MeleeItem.Tool.NONE), melee("wrench", MeleeItem.Tool.WRENCH), melee("crowbar", MeleeItem.Tool.CROWBAR), melee("combat_knife", MeleeItem.Tool.NONE), melee("scrap_machete", MeleeItem.Tool.NONE));

    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Subvoid.ID);
    private static final Supplier<DataComponentType<Integer>> VISOR = COMPONENTS.registerComponentType("visor", b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.INT));

    private static final Holder<ArmorMaterial> MATERIAL = MATERIALS.register("armor", () -> new ArmorMaterial(Map.of(), 0, SoundEvents.ARMOR_EQUIP_LEATHER,
            () -> Ingredient.EMPTY, List.of(new ArmorMaterial.Layer(Subvoid.id("armor"))), 0, 0));
    /** Every piece, set by set, from head to feet. */
    public static final List<DeferredItem<Armor>> ARMOR = armor("scavenger", "scrap", "kevlar", "composite", "rifleman", "breach", "comms", "vanguard");

    static {
        TABS.register("arms", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.subvoid.arms")).withTabsBefore(Subvoid.id("main"))
                .icon(() -> GUNS.getFirst().toStack())
                .displayItems((parameters, output) -> ITEMS.getEntries().forEach(item -> output.accept(item.get()))).build());
    }

    private Arms() {}

    /** The color of what glows on a piece of armor, such as a visor. */
    public static int visor(ItemStack armor) { return armor.getOrDefault(VISOR, Mods.GREEN) & 0xFFFFFF; }

    public static void visor(ItemStack armor, int color) { armor.set(VISOR, color); }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        COMPONENTS.register(bus);
        MATERIALS.register(bus);
        TABS.register(bus);
    }

    private static List<DeferredItem<GunItem>> guns(String... names) { return Stream.of(names).map(name -> ITEMS.registerItem(name, GunItem::new)).toList(); }

    private static DeferredItem<MeleeItem> melee(String name, MeleeItem.Tool tool) { return ITEMS.registerItem(name, p -> new MeleeItem(p, tool)); }

    private static List<DeferredItem<Armor>> armor(String... sets) {
        List<DeferredItem<Armor>> pieces = new ArrayList<>();
        for (String set : sets) for (Piece piece : Piece.values()) pieces.add(ITEMS.registerItem(set + "_" + piece.id, p -> new Armor(p.stacksTo(1), set, piece)));
        return List.copyOf(pieces);
    }

    /** The parts of a set, by their names in files. */
    public enum Piece {
        HELMET("helmet", ArmorItem.Type.HELMET), CHEST("chest", ArmorItem.Type.CHESTPLATE), LEGS("legs", ArmorItem.Type.LEGGINGS), BOOTS("boots", ArmorItem.Type.BOOTS);

        public final String id;
        private final ArmorItem.Type type;

        Piece(String id, ArmorItem.Type type) {
            this.id = id;
            this.type = type;
        }
    }

    /** A piece of armor. Its shape when worn is in {@code assets/subvoid/armor}, on the same texture as the item. */
    public static final class Armor extends ArmorItem {
        public final String set;
        public final Piece piece;

        private Armor(Properties properties, String set, Piece piece) {
            super(MATERIAL, piece.type, properties);
            this.set = set;
            this.piece = piece;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            subvoid.sim.arms.Armor armor = Protection.armor(stack);
            if (armor == null) return;
            lines.add(Component.translatable("subvoid.armor.class", armor.tier(), Math.round(100 * armor.bullets())).withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("subvoid.armor.blows", Math.round(100 * armor.blades()), Math.round(100 * armor.blunt())).withStyle(ChatFormatting.GRAY));
            if (armor.weight() > 0) lines.add(Component.translatable("subvoid.armor.weight", Math.round(10 * armor.weight()) / 10.0).withStyle(ChatFormatting.GRAY));
        }

        @Override
        public ItemAttributeModifiers getDefaultAttributeModifiers(ItemStack stack) { return ItemAttributeModifiers.EMPTY; }

        @Override
        public ResourceLocation getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, ArmorMaterial.Layer layer, boolean inner) {
            return Subvoid.id("textures/item/" + set + "_armor.png");
        }
    }
}
