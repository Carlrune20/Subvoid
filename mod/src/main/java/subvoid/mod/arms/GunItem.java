package subvoid.mod.arms;

import java.util.Arrays;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.sim.arms.Ammo;
import subvoid.sim.arms.Gun;
import subvoid.sim.arms.Mod;

/** A gun. Those without numbers in the data files cannot shoot yet. */
public final class GunItem extends Item {
    public GunItem(Properties properties) { super(properties.stacksTo(1)); }

    @Override public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) { return false; }

    /** Otherwise the gun would dip with every shot. */
    @Override public boolean shouldCauseReequipAnimation(ItemStack before, ItemStack after, boolean slotChanged) { return slotChanged || !ItemStack.isSameItem(before, after); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        Gun gun = Guns.gun(stack);
        if (gun == null) {
            lines.add(Component.translatable("subvoid.gun.later").withStyle(ChatFormatting.GRAY));
            return;
        }
        Loaded loaded = Guns.loaded(stack);
        Ammo ammo = loaded.rounds() > 0 ? Guns.ammo(loaded.ammo()) : null;
        lines.add(Component.translatable("subvoid.gun.ammo", caliber(gun.caliber()), loaded.rounds() + "/" + gun.magazine()).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.gun.damage", Math.round(ammo == null ? gun.damage() : ammo.damage(gun)), ammo == null ? gun.power() : ammo.power(gun)).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.gun.rate", gun.rate()).withStyle(ChatFormatting.GRAY));
        Mods mods = Guns.mods(stack);
        for (Mod mod : Mod.values()) if (mods.has(mod)) lines.add(Component.translatable("subvoid.gun.mod." + Mods.name(mod)).withStyle(ChatFormatting.DARK_GREEN));
        if (Arrays.stream(Mod.values()).anyMatch(mod -> Guns.fits(stack, mod))) lines.add(Component.translatable("subvoid.gun.parts", Component.keybind("key.subvoid.parts")).withStyle(ChatFormatting.DARK_GRAY));
    }

    static Component caliber(String caliber) { return Component.translatable("subvoid.caliber." + caliber); }
}
