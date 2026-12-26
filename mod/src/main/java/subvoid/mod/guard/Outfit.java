package subvoid.mod.guard;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Loaded;
import subvoid.mod.arms.Mods;
import subvoid.mod.content.Arms;
import subvoid.sim.arms.Gun;
import subvoid.sim.arms.Mod;

/** What a guard wears and carries. Nearly all of them have rifles. */
enum Outfit {
    RIFLEMAN(50, List.of("cs_cr3", "cs_cr3", "cs_cr3", "kd_ar14", "kd_ar14", "cs_ar20")),
    BREACH(15, List.of("cs_ar20", "cs_ar20", "kd_ar14", "br_sg12", "br_sg12")),
    COMMS(17, List.of("cs_cr3", "cs_cr3", "cs_cr3", "kd_ar14")),
    VANGUARD(18, List.of("kd_br7", "kd_br7", "kd_dm11", "kd_ar14"));

    private static final Set<String> HAS_SIGHT = Set.of("kd_ar14", "kd_dm11"), SHOTGUNS = Set.of("br_sg12");
    private static final float OTHER_HELMET = 0.12f, GUN_DROPS = 0.5f, ARMOR_DROPS = 0.1f;

    private final int share;
    private final List<String> guns;

    Outfit(int share, List<String> guns) {
        this.share = share;
        this.guns = guns;
    }

    String id() { return name().toLowerCase(Locale.ROOT); }

    static Outfit of(String id) {
        for (Outfit outfit : values()) if (outfit.id().equals(id)) return outfit;
        return RIFLEMAN;
    }

    static Outfit any(RandomSource random) {
        int left = random.nextInt(100);
        for (Outfit outfit : values()) if ((left -= outfit.share) < 0) return outfit;
        return RIFLEMAN;
    }

    /** Dresses a guard from head to feet, all in one color, and gives them a gun. */
    void wear(Guard guard, int visor) {
        RandomSource random = guard.getRandom();
        String helmet = random.nextFloat() < OTHER_HELMET ? values()[random.nextInt(values().length)].id() : id();
        for (var piece : Arms.ARMOR) {
            Arms.Armor armor = piece.get();
            if (!armor.set.equals(armor.piece == Arms.Piece.HELMET ? helmet : id())) continue;
            ItemStack stack = piece.toStack();
            Arms.visor(stack, visor);
            guard.setItemSlot(armor.getEquipmentSlot(), stack);
            guard.setDropChance(armor.getEquipmentSlot(), ARMOR_DROPS);
        }
        String name = guns.get(random.nextInt(guns.size()));
        ItemStack gun = new ItemStack(BuiltInRegistries.ITEM.get(Subvoid.id(name)));
        Guns.fit(gun, new Mods(mods(name, random), visor));
        // Chance depends on the number of the shot, and should not be the same for everyone.
        Guns.load(gun, new Loaded(0, Items.AIR, random.nextInt(100_000)));
        guard.setItemSlot(EquipmentSlot.MAINHAND, gun);
        guard.setDropChance(EquipmentSlot.MAINHAND, GUN_DROPS);
        fill(gun);
    }

    private Set<Mod> mods(String gun, RandomSource random) {
        boolean shotgun = SHOTGUNS.contains(gun);
        Set<Mod> mods = EnumSet.noneOf(Mod.class);
        if (random.nextFloat() < 0.45f) mods.add(Mod.LASER);
        if (this == VANGUARD && random.nextFloat() < 0.6f && !HAS_SIGHT.contains(gun)) mods.add(Mod.SCOPE);
        else if (random.nextFloat() < 0.5f && !HAS_SIGHT.contains(gun)) mods.add(Mod.SIGHT);
        if (random.nextFloat() < 0.15f && !shotgun) mods.add(Mod.SUPPRESSOR);
        if (random.nextFloat() < 0.35f && !shotgun) mods.add(Mod.GRIP);
        return mods;
    }

    /** Fills a gun with the plainest ammo that fits. Guards never run out of it. */
    static void fill(ItemStack stack) {
        Gun gun = Guns.gun(stack);
        if (gun == null) return;
        for (var ammo : Arms.AMMO) {
            if (Guns.ammo(ammo.get()) == null || !Guns.ammo(ammo.get()).caliber().equals(gun.caliber())) continue;
            Guns.load(stack, new Loaded(gun.magazine(), ammo.get(), Guns.loaded(stack).shots()));
            return;
        }
    }
}
