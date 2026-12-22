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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Side;
import subvoid.blueprint.Area;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Welds;

/**
 * Welds blocks together. In the main hand, two clicks weld a box, and hitting a weld removes it. The client handles that, and sends
 * {@link WeldInput}. In the off hand, it welds each block that the player places to the block it was placed against.
 */
public final class WelderItem extends Item {
    public WelderItem(Properties properties) { super(properties); }

    /** Keeps the block from reacting, so that welding a switch does not flip it. */
    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) { return InteractionResult.FAIL; }

    @Override public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) { return false; }

    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Player player)) return;
        BlockPos pos = event.getPos();
        if (player.getOffhandItem().is(Content.WELDER)) weldPlaced(level, player, pos);
        // Shows that the new block is part of a weld.
        BlockKey at = Convert.key(pos);
        List<Area> welds = Welds.at(level, at);
        Welded.Blocks blocks = Welds.blocks(level);
        for (Direction side : Direction.values()) {
            BlockKey next = Convert.key(pos.relative(side));
            if (blocks.movable(next) && welds.stream().anyMatch(weld -> weld.contains(next))) spark(level, pos.getCenter().relative(side, 0.5), 5);
        }
    }

    private static void weldPlaced(ServerLevel level, Player player, BlockPos pos) {
        Vec3 eye = player.getEyePosition();
        BlockHitResult hit = without(level, pos).clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(player.blockInteractionRange())), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        BlockPos against = hit.getBlockPos();
        if (hit.getType() == HitResult.Type.MISS || !against.relative(hit.getDirection()).equals(pos)) return;
        BlockKey at = Convert.key(against), placed = Convert.key(pos);
        Side side = Convert.side(hit.getDirection());
        if (!Welds.blocks(level).holds(at, side) || Welds.at(level, at).stream().anyMatch(weld -> weld.contains(placed))) return;
        Welds.add(level, Area.between(at, placed));
        player.getOffhandItem().hurtAndBreak(1, player, EquipmentSlot.OFFHAND);
        level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.2f, 1.8f);
    }

    /** The level as it was before a block was placed. */
    private static BlockGetter without(Level level, BlockPos gone) {
        return new BlockGetter() {
            @Override public @Nullable BlockEntity getBlockEntity(BlockPos pos) { return level.getBlockEntity(pos); }
            @Override public BlockState getBlockState(BlockPos pos) { return pos.equals(gone) ? Blocks.AIR.defaultBlockState() : level.getBlockState(pos); }
            @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
            @Override public int getHeight() { return level.getHeight(); }
            @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
        };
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
