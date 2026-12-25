package subvoid.mod.content;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Chain;

/** Ties two cogwheels or gears together, so that they turn each other. Click one and then the other. Sneak and click to cancel. */
public final class ChainItem extends Item {
    /** A wheel that someone clicked. */
    public record Start(GlobalPos at, int wheel) {
        /** The machine that it belongs to, or null if it is gone. */
        public @Nullable Chained machine(Level level) { return at.dimension().equals(level.dimension()) && level.getBlockEntity(at.pos()) instanceof Chained machine && machine.wheel(wheel) != null ? machine : null; }
    }

    /** The first wheel by player. They are lost on restart, which is harmless. */
    private static final Map<UUID, Start> STARTS = new HashMap<>();
    /** The first wheel of the player at this computer, for what it shows. */
    public static @Nullable Start mine;

    ChainItem(Properties properties) { super(properties); }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("subvoid.chain.where", Chain.REACH).withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        Level level = context.getLevel();
        Chained there = level.getBlockEntity(context.getClickedPos()) instanceof Chained found ? found : null;
        int wheel = there == null ? -1 : there.pointed(player, context.getClickLocation());
        Start start = level.isClientSide ? mine : STARTS.get(player.getUUID()), at = new Start(GlobalPos.of(level.dimension(), context.getClickedPos()), wheel);
        Chained first = start == null ? null : start.machine(level);
        String said;
        if (player.isSecondaryUseActive() || at.equals(start)) {
            said = "cancelled";
            start = null;
        } else if (first == null) {
            said = Chains.fault(there, wheel);
            start = said.isEmpty() ? at : null;
            if (said.isEmpty()) said = "started";
        } else {
            said = Chains.fault(level, first, start.wheel, there, wheel);
            if (said.isEmpty()) {
                said = "connected";
                if (!level.isClientSide) {
                    Chains.tie(first, start.wheel, there, wheel);
                    GearedShaft.CLINK.play((MachineBlockEntity) there);
                    context.getItemInHand().consume(1, player);
                }
                start = null;
            }
        }
        if (level.isClientSide) mine = start;
        else {
            if (start == null) STARTS.remove(player.getUUID());
            else STARTS.put(player.getUUID(), start);
            player.displayClientMessage(Component.translatable("subvoid.chain." + said, Chain.REACH), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Which wheel at this place the chain in this player's hand would begin at, or -1. */
    public static int start(@Nullable Player player, BlockPos at) {
        return mine != null && player != null && player.getMainHandItem().getItem() instanceof ChainItem && mine.at.dimension().equals(player.level().dimension()) && mine.at.pos().equals(at) ? mine.wheel : -1;
    }
}
