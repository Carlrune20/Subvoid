package subvoid.mod.content;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import subvoid.mod.arms.Guns;

/** Windows. Bullets crack and break them, and then there is a hole. Glass in lights and screens is {@link Glass}. */
public final class Panes {
    /** The damage that breaks glass with something in it, on the scale of people's health. Other glass breaks at once. */
    private static final double TOUGH = 60;
    private static final int STAGES = 10, SHARDS = 30;
    /** The damage so far. Cracks are gone when the world is opened again. */
    private static final Map<ServerLevel, Map<BlockPos, Double>> TAKEN = new WeakHashMap<>();

    private Panes() {}

    /** What breaks it, or 0 if it is no glass or bullets do nothing to it. */
    static double strength(BlockState state) {
        if (state.is(Building.REINFORCED_GLASS) || state.is(Building.WIRE_GLASS) || state.is(Building.CONTAINMENT_GLASS)) return TOUGH;
        return state.is(Building.TINTED_GLASS) || state.is(Building.FRAMED_WINDOW) || state.is(Building.OFFICE_WINDOW) || state.is(Tags.Blocks.GLASS_BLOCKS) || state.is(Tags.Blocks.GLASS_PANES) ? Glass.THIN : 0;
    }

    /** A bullet hits it from this side. */
    public static void shot(ServerLevel level, BlockPos pos, Direction face, double damage) {
        BlockState state = level.getBlockState(pos);
        double strength = strength(state);
        if (strength == 0 || damage <= 0) return;
        Map<BlockPos, Double> here = TAKEN.computeIfAbsent(level, key -> new HashMap<>());
        double taken = here.getOrDefault(pos, 0.0) + damage;
        boolean broken = taken >= strength;
        if (broken) here.remove(pos);
        else here.put(pos.immutable(), taken);
        level.destroyBlockProgress(pos.hashCode(), pos, broken ? -1 : (int) (STAGES * taken / strength));
        Vec3 at = broken ? pos.getCenter() : pos.getCenter().relative(face, 0.55);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.x, at.y, at.z, broken ? SHARDS : SHARDS / 5, 0.3, 0.3, 0.3, 0.1);
        level.playSound(null, pos, Guns.sound(broken ? "glass.break" : "glass.crack"), SoundSource.BLOCKS, 1, 0.9f + level.random.nextFloat() * 0.15f);
        if (broken) level.setBlock(pos, state.getFluidState().createLegacyBlock(), Block.UPDATE_ALL);
    }
}
