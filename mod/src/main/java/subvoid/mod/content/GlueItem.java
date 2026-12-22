package subvoid.mod.content;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import subvoid.api.BlockKey;
import subvoid.blueprint.Area;
import subvoid.blueprint.Glued;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Glue;

/** Glues a box of blocks together. Click two opposite corners. Sneak and click to remove the glue on a block, or to cancel. */
public final class GlueItem extends Item {
    /** First corners by player. They are lost on restart, which is harmless. */
    private static final Map<UUID, GlobalPos> CORNERS = new HashMap<>();

    public GlueItem(Properties properties) { super(properties); }

    /** Runs before the block reacts, so gluing a switch does not flip it. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        if (context.getLevel() instanceof ServerLevel level) player.displayClientMessage(click(level, player, context), true);
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    private static Component click(ServerLevel level, Player player, UseOnContext context) {
        BlockKey at = Convert.key(context.getClickedPos());
        GlobalPos corner = CORNERS.remove(player.getUUID());
        if (player.isSecondaryUseActive()) {
            if (corner != null) return message("cancelled");
            List<Area> glue = Glue.at(level, at);
            glue.forEach(area -> Glue.remove(level, area));
            return message("removed", glue.size());
        }
        if (corner == null || !corner.dimension().equals(level.dimension())) {
            CORNERS.put(player.getUUID(), GlobalPos.of(level.dimension(), context.getClickedPos().immutable()));
            return message("started");
        }
        Area area = Area.between(Convert.key(corner.pos()), at);
        try {
            Glued.check(area);
        } catch (IllegalArgumentException e) {
            return message("too_large", Glued.MAX_EDGE);
        }
        Glue.add(level, area);
        return message("glued", Glue.glued(level, context.getClickedPos()).blocks().size());
    }

    private static Component message(String key, Object... values) { return Component.translatable("subvoid.glue." + key, values); }
}
