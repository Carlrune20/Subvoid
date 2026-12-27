package subvoid.mod.guard;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import subvoid.mod.arms.Mods;

/** Puts down one guard, or a squad with a leader for those who sneak. */
public final class GuardEgg extends DeferredSpawnEggItem {
    private static final int SQUAD = 4;

    public GuardEgg(Properties properties) { super(Guards.GUARD, 0xFFFFFF, Mods.GREEN, properties); }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!context.isSecondaryUseActive()) return super.useOn(context);
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        squad(level, context.getClickedPos().relative(context.getClickedFace()), SQUAD);
        context.getItemInHand().consume(1, context.getPlayer());
        return InteractionResult.CONSUME;
    }

    /** A leader and those who follow, around a place. */
    public static void squad(ServerLevel level, BlockPos at, int size) {
        int left = size;
        for (int far = 0; far < 5 && left > 0; far++)
            for (BlockPos pos : BlockPos.betweenClosed(at.offset(-far, 0, -far), at.offset(far, 0, far))) {
                if (left == 0 || Math.max(Math.abs(pos.getX() - at.getX()), Math.abs(pos.getZ() - at.getZ())) != far || (pos.getX() + pos.getZ() - at.getX() - at.getZ()) % 2 != 0 || !Cover.free(level, pos)) continue;
                Guard guard = Guards.GUARD.get().spawn(level, pos.immutable(), MobSpawnType.SPAWN_EGG);
                if (guard == null) continue;
                guard.lead(left == size);
                guard.home(at);
                left--;
            }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) { lines.add(Component.translatable("subvoid.guard.egg").withStyle(ChatFormatting.GRAY)); }
}
