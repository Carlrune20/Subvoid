package subvoid.mod.land;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Locale;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryFixedCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.Subvoid;
import subvoid.sim.land.Land;

/**
 * Gives the shape of {@link Land} to the game. {@code worldgen/noise_settings/planet.json} makes the world from it, with Minecraft's caves and ores.
 */
public final class Terrain {
    /** The game keeps the seed of a world to itself, but noise made from it is there for everyone. This one is only used to get a number of our own. */
    private static final ResourceKey<NormalNoise.NoiseParameters> SEED = ResourceKey.create(Registries.NOISE, Subvoid.id("land"));
    private static final ResourceKey<NoiseGeneratorSettings> PLANET = ResourceKey.create(Registries.NOISE_SETTINGS, Subvoid.id("planet"));
    private static final int LAVA_ABOVE_BOTTOM = 10;
    private static final DeferredRegister<MapCodec<? extends DensityFunction>> FUNCTIONS = DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, Subvoid.ID);
    private static final DeferredRegister<MapCodec<? extends SurfaceRules.ConditionSource>> CONDITIONS = DeferredRegister.create(Registries.MATERIAL_CONDITION, Subvoid.ID);

    static {
        FUNCTIONS.register("land", LandFunction.CODEC::codec);
        CONDITIONS.register("slope", Slope.CODEC::codec);
    }

    private Terrain() {}

    public static void register(IEventBus bus) {
        FUNCTIONS.register(bus);
        CONDITIONS.register(bus);
        NeoForge.EVENT_BUS.addListener(Terrain::onServerStart);
    }

    /** Lava fills the caves just above the bottom of our world, as it does in Minecraft's. The game has a fixed height for it, far above that. */
    private static void onServerStart(ServerAboutToStartEvent event) {
        for (LevelStem stem : event.getServer().registryAccess().registryOrThrow(Registries.LEVEL_STEM))
            if (stem.generator() instanceof NoiseBasedChunkGenerator generator && generator.stable(PLANET)) {
                NoiseGeneratorSettings settings = generator.generatorSettings().value();
                int lavaHeight = settings.noiseSettings().minY() + LAVA_ABOVE_BOTTOM;
                var lava = new Aquifer.FluidStatus(lavaHeight, Blocks.LAVA.defaultBlockState());
                var water = new Aquifer.FluidStatus(settings.seaLevel(), settings.defaultFluid());
                Aquifer.FluidPicker fluids = (x, y, z) -> y < lavaHeight ? lava : water;
                generator.globalFluidPicker = () -> fluids;
            }
    }

    /** The land of a world. */
    public static Land of(ServerLevel level) { return landOf(level.getChunkSource().randomState().getOrCreateNoise(SEED)); }

    /** The land that this generator makes, or null if it is not that of our planet. */
    public static @Nullable Land of(ChunkGenerator generator, RandomState random) { return generator instanceof NoiseBasedChunkGenerator noise && noise.stable(PLANET) ? landOf(random.getOrCreateNoise(SEED)) : null; }

    /** The land of the world that this noise belongs to. */
    static Land landOf(NormalNoise noise) {
        long seed = 0;
        for (int i = 0; i < 4; i++) seed = seed * 31 + Double.doubleToLongBits(noise.getValue(3.3 + 17.7 * i, 5.1, 91.9 * i));
        return new Land(seed);
    }

    enum Part implements StringRepresentable {
        HEIGHT, ROUGH, DAMP, TERRACED, SHORE;

        static final Codec<Part> CODEC = StringRepresentable.fromEnum(Part::values);

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    /** One of the numbers of {@link Land.Ground}, the same at every height. */
    record LandFunction(Part part, DensityFunction.NoiseHolder noise, Land land) implements DensityFunction.SimpleFunction {
        private static final double HIGHEST = 320;
        static final KeyDispatchDataCodec<LandFunction> CODEC = KeyDispatchDataCodec.of(RecordCodecBuilder.mapCodec(fields -> fields.group(
                Part.CODEC.fieldOf("part").forGetter(LandFunction::part),
                RegistryFixedCodec.create(Registries.NOISE).fieldOf("noise").forGetter(function -> function.noise.noiseData())
        ).apply(fields, LandFunction::new)));

        private LandFunction(Part part, Holder<NormalNoise.NoiseParameters> noise) { this(part, new DensityFunction.NoiseHolder(noise), null); }

        @Override
        public double compute(DensityFunction.FunctionContext place) {
            if (land == null) return 0;
            Land.Ground ground = Seen.at(land, place.blockX(), place.blockZ());
            return switch (part) {
                case HEIGHT -> ground.height();
                case ROUGH -> ground.rough();
                case DAMP -> ground.damp();
                case TERRACED -> ground.terraced();
                case SHORE -> ground.shore();
            };
        }

        @Override
        public DensityFunction mapAll(DensityFunction.Visitor visitor) {
            DensityFunction.NoiseHolder visited = visitor.visitNoise(noise);
            boolean same = visited.noise() == noise.noise();
            return visitor.apply(same ? this : new LandFunction(part, visited, landOf(visited.noise())));
        }

        @Override
        public double minValue() { return part == Part.HEIGHT ? -HIGHEST : part == Part.DAMP ? -2 : 0; }

        @Override
        public double maxValue() { return part == Part.HEIGHT ? HIGHEST : part == Part.DAMP ? 2 : 1; }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() { return CODEC; }
    }

    /** A place that knows itself how steep it is. */
    public interface Sloped {
        /** Blocks up for each block to the side. */
        double slope();
    }

    /** Whether the ground rises at least this many blocks for each block to the side. */
    record Slope(double atLeast) implements SurfaceRules.ConditionSource {
        static final KeyDispatchDataCodec<Slope> CODEC = KeyDispatchDataCodec.of(Codec.DOUBLE.fieldOf("at_least").xmap(Slope::new, Slope::atLeast));

        @Override
        public KeyDispatchDataCodec<? extends SurfaceRules.ConditionSource> codec() { return CODEC; }

        @Override
        public SurfaceRules.Condition apply(SurfaceRules.Context place) {
            if (place instanceof Sloped sloped) return () -> sloped.slope() >= atLeast;
            Slopes slopes = new Slopes(landOf(place.randomState.getOrCreateNoise(SEED)), place.blockX & -Slopes.CHUNK, place.blockZ & -Slopes.CHUNK);
            return () -> slopes.at(place.blockX, place.blockZ) >= atLeast;
        }
    }
}
