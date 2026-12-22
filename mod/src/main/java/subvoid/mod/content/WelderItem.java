package subvoid.mod.content;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import subvoid.api.BlockKey;
import subvoid.blueprint.Area;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Welds;

/** Welds a box of blocks together. Click two opposite corners. Sneak and click to remove the welds on a block, or to cancel. */
public final class WelderItem extends Item {
    /** First corners by player. They are lost on restart, which is harmless. */
    private static final Map<UUID, GlobalPos> CORNERS = new HashMap<>();

    public WelderItem(Properties properties) { super(properties); }

    /** Runs before the block reacts, so welding a switch does not flip it. */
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
            List<Area> welds = Welds.at(level, at);
            welds.forEach(area -> Welds.remove(level, area));
            return message("removed", welds.size());
        }
        if (corner == null || !corner.dimension().equals(level.dimension())) {
            CORNERS.put(player.getUUID(), GlobalPos.of(level.dimension(), context.getClickedPos().immutable()));
            return message("started");
        }
        Area area = Area.between(Convert.key(corner.pos()), at);
        try {
            Welded.check(area);
        } catch (IllegalArgumentException e) {
            return message("too_large", Welded.MAX_EDGE);
        }
        Welds.add(level, area);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, context.getClickLocation().x, context.getClickLocation().y, context.getClickLocation().z, 20, 0.1, 0.1, 0.1, 0.2);
        level.playSound(null, context.getClickedPos(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.3f, 1.8f);
        return message("welded", Welds.welded(level, context.getClickedPos()).blocks().size());
    }

    private static Component message(String key, Object... values) { return Component.translatable("subvoid.weld." + key, values); }
}
