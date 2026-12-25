package subvoid.dev;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;

/** The land as the game makes it. Its shape is tested in {@code sim}, and {@link Landscape} takes pictures. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class TerrainTests {
    private static final int BOTTOM = -128, HEIGHT = 448;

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
}
