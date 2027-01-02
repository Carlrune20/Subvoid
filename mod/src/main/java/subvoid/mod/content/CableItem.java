package subvoid.mod.content;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;
import subvoid.mod.grid.Line;
import subvoid.mod.grid.Lines;

/** Hangs high-voltage cables. Click one clamp and then another. Sneak and click a clamp to take its cables down. */
public final class CableItem extends Item {
    /** Where players have begun. They are lost on restart, which is harmless. */
    private static final Map<UUID, GlobalPos> STARTS = new HashMap<>();

    public CableItem(Properties properties) { super(properties); }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Player player = context.getPlayer();
        BlockPos at = context.getClickedPos();
        if (player == null || !context.getLevel().getBlockState(at).is(HighVoltage.CLAMP.get())) return InteractionResult.PASS;
        if (context.getLevel() instanceof ServerLevel level) player.displayClientMessage(click(level, player, at), true);
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    private static Component click(ServerLevel level, Player player, BlockPos at) {
        if (player.isSecondaryUseActive()) return Component.translatable("subvoid.wire.cut", Lines.cutAt(level, at));
        GlobalPos start = STARTS.remove(player.getUUID());
        if (start == null || !start.dimension().equals(level.dimension()) || start.pos().equals(at) || !level.getBlockState(start.pos()).is(HighVoltage.CLAMP.get())) {
            STARTS.put(player.getUUID(), GlobalPos.of(level.dimension(), at));
            return Component.translatable("subvoid.cable.started");
        }
        String outcome = hang(level, start.pos(), at);
        if (!outcome.equals("connected")) STARTS.put(player.getUUID(), start);
        return Component.translatable("subvoid.cable." + outcome, Line.REACH);
    }

    /** Returns the ending of the message about it. */
    public static String hang(ServerLevel level, BlockPos a, BlockPos b) {
        Line line = Line.hang(a, b);
        if (line.length() > Line.REACH) return "far";
        if (Lines.at(level, a).contains(line)) return "duplicate";
        List<Vec3> points = line.points(0.5);
        for (Vec3 point : points) {
            BlockPos at = BlockPos.containing(point);
            if (!at.closerThan(a, 1.5) && !at.closerThan(b, 1.5) && !level.getBlockState(at).getCollisionShape(level, at).isEmpty()) return "blocked";
        }
        Lines.add(level, line);
        return "connected";
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) { lines.add(Component.translatable("subvoid.cable", Line.REACH).withStyle(ChatFormatting.GRAY)); }
}
