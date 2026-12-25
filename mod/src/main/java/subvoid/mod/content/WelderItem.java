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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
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

    /** Keeps the block from reacting, so that welding a switch does not flip it. */
    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) { return InteractionResult.FAIL; }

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
