package subvoid.dev;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;

/** The land as the game makes it. Its shape is tested in {@code sim}, and {@link Landscape} takes pictures. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class TerrainTests {
    private static final int BOTTOM = -128, HEIGHT = 448, SAMPLES = 20;

    private TerrainTests() {}

    @GameTest(template = "empty")
    public static void aNormalWorldIsOurPlanet(GameTestHelper t) {
        var registries = t.getLevel().registryAccess();
        var stem = registries.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).createWorldDimensions().get(LevelStem.OVERWORLD).orElseThrow();
        t.assertValueEqual(stem.type().value().minY(), BOTTOM, "bottom");
        t.assertValueEqual(stem.type().value().height(), HEIGHT, "height");
        var generator = (NoiseBasedChunkGenerator) stem.generator();
        RandomState random = RandomState.create(generator.generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), 1);
        LevelHeightAccessor whole = LevelHeightAccessor.create(BOTTOM, HEIGHT);
        int lowest = 1000, highest = -1000;
        for (int x = -4000; x <= 4000; x += 400) for (int z = -4000; z <= 4000; z += 400) {
            int ground = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, whole, random);
            lowest = Math.min(lowest, ground);
            highest = Math.max(highest, ground);
        }
        t.assertTrue(lowest > -60 && lowest < 20, "The lowest ground is at " + lowest);
        t.assertTrue(highest > 120 && highest < 315, "The highest ground is at " + highest);
        t.assertTrue(generator.getBaseColumn(0, 0, whole, random).getBlock(BOTTOM + 1).is(Blocks.STONE), "Nothing fills the depth");
        t.succeed();
    }

    /** All biomes are found within a few kilometers, each on the land it belongs to. */
    @GameTest(template = "empty")
    public static void everyBiomeHasItsPlace(GameTestHelper t) {
        var registries = t.getLevel().registryAccess();
        var generator = (NoiseBasedChunkGenerator) registries.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).createWorldDimensions().get(LevelStem.OVERWORLD).orElseThrow().generator();
        RandomState random = RandomState.create(generator.generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), 1);
        LevelHeightAccessor whole = LevelHeightAccessor.create(BOTTOM, HEIGHT);
        Map<String, Integer> found = new HashMap<>();
        for (int x = -4000; x <= 4000; x += 100) for (int z = -4000; z <= 4000; z += 100) {
            String biome = generator.getBiomeSource().getNoiseBiome(x >> 2, 10, z >> 2, random.sampler()).unwrapKey().orElseThrow().location().toString();
            if (found.merge(biome, 1, Integer::sum) > SAMPLES) continue;
            int ground = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, whole, random);
            if (biome.equals("subvoid:high_peaks")) t.assertTrue(ground > 150, "A peak at " + ground);
            if (biome.equals("subvoid:lakeshore")) t.assertTrue(ground < 60, "A lakeshore at " + ground);
        }
        t.assertValueEqual(found.keySet(), Set.of("subvoid:blue_steppe", "subvoid:teal_scrub", "subvoid:blue_forest", "subvoid:dune_desert", "subvoid:rocky_desert", "subvoid:highlands", "subvoid:high_peaks", "subvoid:lakeshore"), "biomes");
        t.succeed();
    }

    /** Nothing of Minecraft's appears by itself, but an egg still works. */
    @GameTest(template = "empty")
    public static void mobsOnlyAppearWhenAskedFor(GameTestHelper t) {
        var level = t.getLevel();
        BlockPos at = t.absolutePos(new BlockPos(1, 2, 1));
        for (MobSpawnType type : new MobSpawnType[] {MobSpawnType.NATURAL, MobSpawnType.CHUNK_GENERATION, MobSpawnType.PATROL, MobSpawnType.EVENT, MobSpawnType.SPAWNER, MobSpawnType.STRUCTURE}) {
            EntityType.PIG.spawn(level, at, type);
            EntityType.ZOMBIE.spawn(level, at, type);
        }
        t.assertEntitiesPresent(EntityType.PIG, 0);
        t.assertEntitiesPresent(EntityType.ZOMBIE, 0);
        EntityType.PIG.spawn(level, at, MobSpawnType.SPAWN_EGG);
        t.assertEntityPresent(EntityType.PIG);
        t.succeed();
    }

    /** No biome of any dimension has ores left. */
    @GameTest(template = "empty")
    public static void thereAreNoOres(GameTestHelper t) {
        for (var biome : t.getLevel().registryAccess().registryOrThrow(Registries.BIOME).holders().toList())
            for (var step : biome.value().getGenerationSettings().features()) for (var feature : step)
                feature.value().getFeatures().filter(made -> made.config() instanceof OreConfiguration).forEach(made -> {
                    for (var target : ((OreConfiguration) made.config()).targetStates) t.assertFalse(target.state.is(Tags.Blocks.ORES), target.state + " in " + biome.key().location());
                });
        t.succeed();
    }
}
