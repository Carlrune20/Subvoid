package subvoid.mod.far;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.land.Terrain;
import subvoid.sim.land.Land;

/** The land as the world will make it, without making it. It looks at one place after another, so each thread needs its own. */
final class Ground {
    /** Deep enough that no soil is left. */
    private static final int ROCK = 30;

    private final Land land;
    private final Kinds kinds;
    private final BiomeSource biomes;
    private final Climate.Sampler climate;
    private final int water, bottom, height;
    private final BlockState stone;
    private final Place place;
    private final SurfaceRules.SurfaceRule rule;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    /** What cliffs are made of at every height, for biomes where that changes. */
    private final Map<Biome, short[]> layers = new HashMap<>();

    /** What the last place that was looked at is like. */
    int top;
    BlockState kind, side;
    Holder<Biome> biome;

    /** Null in worlds that are not our planet. Their land cannot be known before it is made. */
    static @Nullable Ground of(LevelHeightAccessor size, RegistryAccess registries, ChunkGenerator generator, RandomState random, Kinds kinds) {
        Land land = Terrain.of(generator, random);
        return land == null ? null : new Ground(size, registries, land, (NoiseBasedChunkGenerator) generator, random, kinds);
    }

    private Ground(LevelHeightAccessor size, RegistryAccess registries, Land land, NoiseBasedChunkGenerator generator, RandomState random, Kinds kinds) {
        this.land = land;
        this.kinds = kinds;
        NoiseGeneratorSettings settings = generator.generatorSettings().value();
        biomes = generator.getBiomeSource();
        climate = random.sampler();
        water = settings.seaLevel();
        bottom = size.getMinBuildHeight();
        height = size.getHeight();
        stone = settings.defaultBlock();
        place = new Place(size, registries, generator, random);
        rule = settings.surfaceRule().apply(place);
    }

    /** The rules for what the ground is made of ask this about a place. */
    private final class Place extends SurfaceRules.Context implements Terrain.Sloped {
        private double slope;

        Place(LevelHeightAccessor size, RegistryAccess registries, NoiseBasedChunkGenerator generator, RandomState random) {
            // It has no chunk. The rules of our planet do not ask for one
            super(random.surfaceSystem(), random, null, null, at -> biome, registries.registryOrThrow(Registries.BIOME), new WorldGenerationContext(generator, size));
        }

        @Override public double slope() { return slope; }

        @Override protected int getMinSurfaceLevel() { return Integer.MIN_VALUE; }

        void go(int x, int z, double slope) {
            this.slope = slope;
            updateXZ(x, z);
        }

        BlockState made(int y, int deep) {
            updateY(deep, ROCK, Integer.MIN_VALUE, blockX, y, blockZ);
            BlockState made = rule.tryApply(blockX, y, blockZ);
            return made == null ? stone : made;
        }
    }

    int bottom() { return bottom; }

    /** Height of the ground, or of the bottom of a lake. */
    double height(int x, int z) { return land.at(x, z).height(); }

    /**
     * Looks at one place.
     *
     * @param ground its {@link #height}
     * @param slope blocks up for each block to the side
     */
    void look(int x, int z, double ground, double slope) {
        int y = Mth.floor(ground);
        biome = biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), climate);
        top = y + 1;
        if (top <= water) {
            top = water;
            kind = side = Blocks.WATER.defaultBlockState();
            return;
        }
        place.go(x, z, slope);
        kind = place.made(y, 1);
        side = place.made(y - 4, 5);
        if (biome.value().coldEnoughToSnow(pos.set(x, y + 1, z))) kind = Blocks.SNOW.defaultBlockState();
    }

    /** What cliffs around the last place are made of at every height from the bottom of the world on, or null if that is always the same. */
    short @Nullable [] layers() {
        if (!layers.containsKey(biome.value())) {
            short[] made = new short[height];
            boolean same = true;
            for (int i = 0; i < height; i++) {
                made[i] = kinds.number(place.made(bottom + i, ROCK), biome.value());
                // Deep down, stone turns into other stone everywhere
                same &= bottom + i <= water || made[i] == made[i - 1];
            }
            layers.put(biome.value(), same ? null : made);
        }
        return layers.get(biome.value());
    }
}
