package subvoid.mod.arms;

import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import subvoid.mod.content.Arms;
import subvoid.sim.arms.Mod;

/** Puts parts on guns and takes them off. */
public final class Fitting {
    private static final float CLICK = 0.3f, HIGH = 1.8f;

    private Fitting() {}

    /** What someone carries that would fit, or nothing. */
    public static ItemStack carried(Player player, Mod mod) {
        for (ItemStack stack : player.getInventory().items) if (stack.getItem() instanceof PartItem part && part.mod == mod) return stack;
        return ItemStack.EMPTY;
    }

    /** What is on a gun after a click on a part. */
    public static Mods changed(Mods mods, Mod mod) { return mods.has(mod) ? mods.without(mod) : mods.with(mod, mods.laser()); }

    /** Changes the gun in someone's hand, if they have what it takes. In creative mode they have everything. */
    public static boolean change(ServerPlayer player, Mod mod, boolean on) {
        ItemStack gun = player.getMainHandItem();
        Mods mods = Guns.mods(gun);
        if (Guns.gun(gun) == null || !Shooting.free(player) || Shooting.stance(player).reloading() || mods.has(mod) == on) return false;
        if (!on) {
            Guns.fit(gun, mods.without(mod));
            keep(player, mod, mods);
        } else {
            ItemStack part = carried(player, mod);
            if (!Guns.fits(gun, mod) || part.isEmpty() && !player.hasInfiniteMaterials()) return false;
            Guns.fit(gun, mods.with(mod, part.isEmpty() ? Mods.GREEN : Guns.mods(part).laser()));
            if (!player.hasInfiniteMaterials()) part.shrink(1);
            for (Mod other : mods.fitted()) if (other.place == mod.place) keep(player, other, mods);
        }
        player.level().playSound(null, player.blockPosition(), Guns.sound("gun.shell"), SoundSource.PLAYERS, 1, 1);
        return true;
    }

    private static void keep(ServerPlayer player, Mod mod, Mods from) {
        if (player.hasInfiniteMaterials() || !Arms.PARTS.containsKey(mod)) return;
        ItemStack part = Arms.PARTS.get(mod).toStack();
        if (mod == Mod.LASER && from.laser() != Mods.GREEN) Guns.fit(part, new Mods(Set.of(), from.laser()));
        player.getInventory().placeItemBackInInventory(part);
    }

    /** Switches a light of the gun in someone's hand. Others nearby hear the click. */
    public static void light(ServerPlayer player, Mod mod, boolean on) {
        ItemStack gun = player.getMainHandItem();
        if (!Guns.canBeLit(mod) || !Guns.mods(gun).has(mod) || Guns.lit(gun, mod) == on) return;
        Guns.light(gun, mod, on);
        player.level().playSound(player, player.blockPosition(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, CLICK, HIGH);
    }
}
