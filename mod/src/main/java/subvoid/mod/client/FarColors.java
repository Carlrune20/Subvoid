package subvoid.mod.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import subvoid.sim.far.FarMesh;

/** The color that a block has from far away: the average of its texture, with the color of its biome. Resource packs change it with the textures. */
final class FarColors {
    /** Water shows the ground below it, so it is darker than its texture. */
    private static final float DEEP = 0.62f;
    /** Leaves have holes with shade in them, and grass has more grass on it. */
    private static final float LEAVES = 0.78f, GRASS = 0.88f;
    private static final int WATER = 0x80000000;
    /** Where a corner of a side keeps its place, and that in the texture. */
    private static final int STEP = 8, U = 4, V = 5;

    /** @param top the color of the upper side, with the highest bit for water */
    private record Colors(int top, int side) {}

    /** A block in a certain biome, with nothing around it. */
    private record Alone(ClientLevel level, BlockState state, Biome biome) implements BlockAndTintGetter {
        @Override public float getShade(Direction side, boolean shade) { return 1; }
        @Override public LevelLightEngine getLightEngine() { return level.getLightEngine(); }
        @Override public int getBlockTint(BlockPos pos, ColorResolver resolver) { return resolver.getColor(biome, pos.getX(), pos.getZ()); }
        @Override public @Nullable BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public BlockState getBlockState(BlockPos pos) { return pos.equals(BlockPos.ZERO) ? state : Blocks.AIR.defaultBlockState(); }
        @Override public FluidState getFluidState(BlockPos pos) { return pos.equals(BlockPos.ZERO) ? state.getFluidState() : Fluids.EMPTY.defaultFluidState(); }
        @Override public int getHeight() { return level.getHeight(); }
        @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
    }

    private record Kind(int state, int biome) {}

    private static final Map<Kind, Colors> KNOWN = new HashMap<>();

    private FarColors() {}

    static void forget() { KNOWN.clear(); }

    /** The colors for a tile. They can be used on any thread. */
    static FarMesh.Colors of(ClientLevel level, List<Integer> states, List<Integer> biomes) {
        List<Colors> all = new ArrayList<>();
        for (int i = 0; i < states.size(); i++) all.add(KNOWN.computeIfAbsent(new Kind(states.get(i), biomes.get(i)), kind -> find(level, kind)));
        return new FarMesh.Colors() {
            @Override public int top(int kind) { return all.get(kind).top; }

            @Override public int side(int kind) { return all.get(kind).side; }
        };
    }

    private static Colors find(ClientLevel level, Kind kind) {
        BlockState state = Block.stateById(kind.state);
        Alone alone = new Alone(level, state, level.registryAccess().registryOrThrow(Registries.BIOME).byId(kind.biome));
        Minecraft minecraft = Minecraft.getInstance();
        if (!state.getFluidState().isEmpty()) {
            var fluid = IClientFluidTypeExtensions.of(state.getFluidState());
            float[] sum = new float[4];
            TextureAtlasSprite still = minecraft.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(fluid.getStillTexture(state.getFluidState(), alone, BlockPos.ZERO));
            add(sum, still, 0, 1, 0, 1, fluid.getTintColor(state.getFluidState(), alone, BlockPos.ZERO));
            boolean water = state.getFluidState().is(Fluids.WATER);
            int color = pack(sum, water ? DEEP : 1) | (water ? WATER : 0);
            return new Colors(color, color);
        }
        BakedModel model = minecraft.getBlockRenderer().getBlockModel(state);
        boolean leaves = state.is(BlockTags.LEAVES);
        return new Colors(side(minecraft, alone, model, Direction.UP, leaves ? LEAVES : state.is(Blocks.GRASS_BLOCK) ? GRASS : 1), side(minecraft, alone, model, Direction.NORTH, leaves ? LEAVES : 1));
    }

    private static int side(Minecraft minecraft, Alone alone, BakedModel model, Direction side, float bright) {
        RandomSource random = RandomSource.create(42);
        List<BakedQuad> quads = new ArrayList<>(model.getQuads(alone.state, side, random, ModelData.EMPTY, null));
        for (BakedQuad quad : model.getQuads(alone.state, null, random, ModelData.EMPTY, null)) if (quad.getDirection() == side) quads.add(quad);
        float[] sum = new float[4];
        for (BakedQuad quad : quads) {
            int tint = quad.isTinted() ? minecraft.getBlockColors().getColor(alone.state, alone, BlockPos.ZERO, quad.getTintIndex()) : -1;
            float left = 1, right = 0, top = 1, bottom = 0;
            for (int i = 0; i < 4; i++) {
                float u = quad.getSprite().getUOffset(Float.intBitsToFloat(quad.getVertices()[i * STEP + U])), v = quad.getSprite().getVOffset(Float.intBitsToFloat(quad.getVertices()[i * STEP + V]));
                left = Math.min(left, u);
                right = Math.max(right, u);
                top = Math.min(top, v);
                bottom = Math.max(bottom, v);
            }
            add(sum, quad.getSprite(), left, right, top, bottom, tint);
        }
        if (sum[3] == 0) add(sum, model.getParticleIcon(ModelData.EMPTY), 0, 1, 0, 1, -1);
        return pack(sum, bright);
    }

    /** Lays the average of a part of a picture over what is there already. The last number is how much of the side is covered. */
    private static void add(float[] sum, TextureAtlasSprite sprite, float left, float right, float top, float bottom, int tint) {
        int wide = sprite.contents().width(), high = sprite.contents().height();
        int x0 = Math.clamp((int) (left * wide + 0.5f), 0, wide - 1), x1 = Math.clamp((int) (right * wide + 0.5f), x0 + 1, wide), y0 = Math.clamp((int) (top * high + 0.5f), 0, high - 1), y1 = Math.clamp((int) (bottom * high + 0.5f), y0 + 1, high);
        float red = 0, green = 0, blue = 0, alpha = 0;
        for (int x = x0; x < x1; x++) for (int y = y0; y < y1; y++) {
            int pixel = sprite.getPixelRGBA(0, x, y);
            float a = (pixel >>> 24) / 255f;
            red += a * (pixel & 255);
            green += a * (pixel >> 8 & 255);
            blue += a * (pixel >> 16 & 255);
            alpha += a;
        }
        if (alpha == 0) return;
        float covers = alpha / ((x1 - x0) * (y1 - y0)), share = sum[3] == 0 ? 1 : covers;
        sum[0] += share * (red / alpha * (tint >> 16 & 255) / 255 - sum[0]);
        sum[1] += share * (green / alpha * (tint >> 8 & 255) / 255 - sum[1]);
        sum[2] += share * (blue / alpha * (tint & 255) / 255 - sum[2]);
        sum[3] = Math.max(sum[3], covers);
    }

    private static int pack(float[] sum, float bright) { return (int) (sum[0] * bright) << 16 | (int) (sum[1] * bright) << 8 | (int) (sum[2] * bright); }
}
