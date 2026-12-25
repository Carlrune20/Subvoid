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

/** Ties two parallel shafts together, so that they turn as one. Click one and then the other. Sneak and click to cancel. */
public final class ChainItem extends Item {
    /** The first shaft by player. They are lost on restart, which is harmless. */
    private static final Map<UUID, GlobalPos> STARTS = new HashMap<>();
    /** The first shaft of the player at this computer, for what it shows. */
    public static @Nullable GlobalPos mine;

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
        GlobalPos start = level.isClientSide ? mine : STARTS.get(player.getUUID()), at = GlobalPos.of(level.dimension(), context.getClickedPos());
        if (start != null && (!start.dimension().equals(at.dimension()) || !(level.getBlockEntity(start.pos()) instanceof GearedShaft))) start = null;
        String said;
        if (player.isSecondaryUseActive() || at.equals(start)) {
            said = "cancelled";
            start = null;
        } else if (start == null) {
            said = GearedShaft.fault(level, at.pos());
            if (said.isEmpty()) {
                said = "started";
                start = at;
            }
        } else {
            said = GearedShaft.fault(level, start.pos(), at.pos());
            if (said.isEmpty()) {
                said = "connected";
                if (!level.isClientSide) {
                    GearedShaft.tie(level, start.pos(), at.pos());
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

    /** Where the chain in this player's hand would begin, or null. */
    public static @Nullable BlockPos start(Player player) {
        return mine != null && player.getMainHandItem().getItem() instanceof ChainItem && mine.dimension().equals(player.level().dimension()) ? mine.pos() : null;
    }
}
