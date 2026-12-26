/*
 * Adapted from SuperGlueItem, SuperGlueHandler and SuperGlueEntity in Create, https://github.com/Creators-of-Create/Create
 * at commit c09e7a396d1a979ccd8637fd85551fa54132c33a, src/main/java/com/simibubi/create/content/contraptions/glue
 * Copyright (c) The Create Team / The Creators of Create. MIT licence, see licenses/Create.md.
 */
package subvoid.mod.content;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.BlockEvent;
import subvoid.api.BlockKey;
import subvoid.blueprint.Area;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Welds;

/**
 * Welds blocks together. Two clicks weld a box, and hitting a weld removes it. The client handles that, and sends
 * {@link WeldInput}.
 */
public final class WelderItem extends Item {
    public WelderItem(Properties properties) { super(properties); }

    /** Durability that it takes to cut a container open. */
    private static final int WEAR = 5;
    /** Longer than any cut takes. */
    private static final int LONG = 72_000;
    private static final int SPARK_TICKS = 3, SOUND_TICKS = 8;

    /** Keeps the block from reacting, so that welding a switch does not flip it. Only a locked container can be cut open. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.mayBuild() || !cuts(context.getLevel(), context.getClickedPos())) return InteractionResult.FAIL;
        player.startUsingItem(context.getHand());
        return InteractionResult.CONSUME;
    }

    /** Whether there is a locked container here. */
    public static boolean cuts(Level level, BlockPos pos) { return level.getBlockEntity(pos) instanceof Locker locker && locker.shut(); }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int left) {
        if (!(user instanceof Player player)) return;
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE);
        if (!(level.getBlockEntity(hit.getBlockPos()) instanceof Locker locker) || !locker.shut() || !level.mayInteract(player, hit.getBlockPos())) {
            player.stopUsingItem();
            return;
        }
        int done = LONG - left;
        if (level.isClientSide) player.displayClientMessage(Component.translatable("subvoid.lock.cutting", done * 100 / locker.kind.cut()), true);
        if (!(level instanceof ServerLevel server)) return;
        if (done % SPARK_TICKS == 0) Locker.sparks(server, hit.getLocation());
        if (done % SOUND_TICKS == 0) level.playSound(null, hit.getBlockPos(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 1.8f);
        if (done < locker.kind.cut()) return;
        locker.cut();
        stack.hurtAndBreak(WEAR, player, LivingEntity.getSlotForHand(player.getUsedItemHand()));
        player.stopUsingItem();
    }

    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return LONG; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BRUSH; }

    @Override public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) { return false; }

    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Player)) return;
        BlockPos pos = event.getPos();
        // Shows that the new block is part of a weld.
        BlockKey at = Convert.key(pos);
        List<Area> welds = Welds.at(level, at);
        Welded.Blocks blocks = Welds.blocks(level);
        for (Direction side : Direction.values()) {
            BlockKey next = Convert.key(pos.relative(side));
            if (blocks.movable(next) && welds.stream().anyMatch(weld -> weld.contains(next))) spark(level, pos.getCenter().relative(side, 0.5), 5);
        }
    }

    private static void spark(ServerLevel level, Vec3 at, int count) { level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, count, 0.1, 0.1, 0.1, 0.1); }

    /** Sparks along the edges of a weld. */
    static void sparks(ServerLevel level, Area area, float pitch) {
        BlockKey min = area.min(), size = area.size();
        for (int x = 0; x <= size.x() * 2; x++)
            for (int y = 0; y <= size.y() * 2; y++)
                for (int z = 0; z <= size.z() * 2; z++) {
                    int ends = (x == 0 || x == size.x() * 2 ? 1 : 0) + (y == 0 || y == size.y() * 2 ? 1 : 0) + (z == 0 || z == size.z() * 2 ? 1 : 0);
                    if (ends >= 2) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, min.x() + x / 2.0, min.y() + y / 2.0, min.z() + z / 2.0, 1, 0, 0, 0, 0);
                }
        level.playSound(null, min.x() + size.x() / 2.0, min.y() + size.y() / 2.0, min.z() + size.z() / 2.0, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.3f, 1 + pitch);
    }
}
