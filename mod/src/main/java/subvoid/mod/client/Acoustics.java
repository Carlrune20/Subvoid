package subvoid.mod.client;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import subvoid.api.MaterialProfile;
import subvoid.mod.content.Materials;
import subvoid.sim.sound.Surface;

/** What sound meets in the world. Blocks of the mod say so in {@code material.json}, and those of Minecraft are judged by how they sound when someone walks on them. */
final class Acoustics {
    private static final Surface WOOD = new Surface(0.12, 0.1, 0.09, 0.6, 22), METAL = new Surface(0.05, 0.05, 0.04, 0.3, 32), GLASS = new Surface(0.1, 0.05, 0.03, 0.1, 26), SOIL = new Surface(0.1, 0.25, 0.4, 0.9, 32),
            SAND = new Surface(0.15, 0.35, 0.5, 0.9, 32), SNOW = new Surface(0.3, 0.6, 0.8, 1, 16), CLOTH = new Surface(0.15, 0.45, 0.65, 1, 12), LEAVES = new Surface(0.05, 0.15, 0.3, 1, 1.5);
    private static final Map<SoundType, Surface> KINDS = new HashMap<>();
    private static final Map<Block, Surface> KNOWN = new HashMap<>();

    static {
        kind(WOOD, SoundType.WOOD, SoundType.NETHER_WOOD, SoundType.CHERRY_WOOD, SoundType.BAMBOO_WOOD, SoundType.STEM, SoundType.BAMBOO, SoundType.LADDER, SoundType.SCAFFOLDING, SoundType.HANGING_SIGN);
        kind(METAL, SoundType.METAL, SoundType.COPPER, SoundType.COPPER_BULB, SoundType.COPPER_GRATE, SoundType.ANVIL, SoundType.CHAIN, SoundType.LANTERN, SoundType.NETHERITE_BLOCK, SoundType.HEAVY_CORE);
        kind(GLASS, SoundType.GLASS, SoundType.AMETHYST, SoundType.AMETHYST_CLUSTER);
        kind(SOIL, SoundType.GRASS, SoundType.GRAVEL, SoundType.ROOTED_DIRT, SoundType.MUD, SoundType.NYLIUM, SoundType.WET_GRASS, SoundType.SOUL_SOIL, SoundType.NETHER_WART);
        kind(SAND, SoundType.SAND, SoundType.SOUL_SAND, SoundType.SUSPICIOUS_SAND, SoundType.SUSPICIOUS_GRAVEL);
        kind(SNOW, SoundType.SNOW, SoundType.POWDER_SNOW);
        kind(CLOTH, SoundType.WOOL, SoundType.MOSS, SoundType.MOSS_CARPET, SoundType.SPONGE, SoundType.WET_SPONGE, SoundType.SCULK, SoundType.SLIME_BLOCK, SoundType.HONEY_BLOCK);
    }

    private Acoustics() {}

    private static void kind(Surface surface, SoundType... types) { for (SoundType type : types) KINDS.put(type, surface); }

    /** Another server can have other materials. */
    static void forget() { KNOWN.clear(); }

    private static Surface surface(ClientLevel level, BlockPos pos, BlockState state) {
        return KNOWN.computeIfAbsent(state.getBlock(), block -> {
            MaterialProfile material = Materials.of(block);
            if (material != null) return new Surface(material.absorbLow(), material.absorbMid(), material.absorbHigh(), material.roughness(), material.soundLoss());
            return state.is(BlockTags.LEAVES) ? LEAVES : KINDS.getOrDefault(state.getSoundType(level, pos, null), Surface.STONE);
        });
    }

    /** @param face of the surface, pointing at where the sound came from */
    record Hit(Vec3 at, Direction face, Surface surface) {}

    /** The first thing that throws sound back on the way, or null. */
    static @Nullable Hit hit(ClientLevel level, Vec3 from, Vec3 to) {
        return walk(from, to, pos -> {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) return null;
            BlockHitResult hit = meet(level, pos, state, from, to);
            if (hit != null) return surface(level, pos, state).thin() ? null : new Hit(hit.getLocation(), hit.getDirection(), surface(level, pos, state));
            if (state.getFluidState().isEmpty()) return null;
            hit = state.getFluidState().getShape(level, pos).clip(from, to, pos);
            return hit == null || hit.isInside() ? null : new Hit(hit.getLocation(), hit.getDirection(), Surface.WATER);
        });
    }

    /** Decibels lost in the blocks between an ear and a sound. The block that the sound itself is in does not count, because machines hum from their middle. */
    static double loss(ClientLevel level, Vec3 ear, Vec3 sound) {
        BlockPos own = BlockPos.containing(sound), listener = BlockPos.containing(ear);
        double[] loss = {0};
        walk(ear, sound, pos -> {
            if (pos.equals(own) || pos.equals(listener)) return null;
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && meet(level, pos, state, ear, sound) != null) loss[0] += surface(level, pos, state).loss();
            return loss[0] > 200 ? loss : null;
        });
        return loss[0];
    }

    private static @Nullable BlockHitResult meet(ClientLevel level, BlockPos pos, BlockState state, Vec3 from, Vec3 to) {
        VoxelShape shape = state.getCollisionShape(level, pos);
        return shape.isEmpty() ? null : shape.clip(from, to, pos);
    }

    /** Whether the sky is above a place, or nothing is known about it because it is too far away. */
    static boolean sky(ClientLevel level, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        return !level.hasChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ())) ? level.dimensionType().hasSkyLight() : pos.getY() >= level.getMaxBuildHeight() || level.getBrightness(LightLayer.SKY, pos) > 7;
    }

    /** Goes through all blocks on a line until one has an answer. */
    private static <T> @Nullable T walk(Vec3 from, Vec3 to, Function<BlockPos, T> visit) { return BlockGetter.traverseBlocks(from, to, visit, Function::apply, none -> null); }
}
