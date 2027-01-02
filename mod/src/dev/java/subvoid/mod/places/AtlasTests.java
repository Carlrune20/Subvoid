package subvoid.mod.places;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import subvoid.mod.Subvoid;

/** Which places the world has, and which of them belong together. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class AtlasTests {
    private static final Logger LOG = LoggerFactory.getLogger(AtlasTests.class);

    private AtlasTests() {}

    /** The plan of our planet with this seed, although the tests run in a flat world. */
    static Atlas atlas(GameTestHelper t, long seed) {
        var registries = t.getLevel().registryAccess();
        var stem = registries.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).createWorldDimensions().get(LevelStem.OVERWORLD).orElseThrow();
        var generator = (NoiseBasedChunkGenerator) stem.generator();
        RandomState state = RandomState.create(generator.generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), seed);
        return Atlas.of(registries, generator, generator.getBiomeSource(), state, t.getLevel().getStructureManager(), seed, LevelHeightAccessor.create(-128, 512));
    }

    /** Groups have places enough for a chain of command, nearly all have power, and the plan is the same whoever asks first. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void everyGroupHasItsPlaces(GameTestHelper t) {
        int groups = 0, powered = 0;
        for (long seed = 1; seed <= 2; seed++) {
            Atlas atlas = atlas(t, seed);
            long start = System.nanoTime();
            var near = List.copyOf(atlas.groupsNear(BlockPos.ZERO, 900));
            LOG.info("ATLAS seed {}: {} groups in {} ms", seed, near.size(), (System.nanoTime() - start) / 1_000_000);
            Atlas again = atlas(t, seed);
            for (Atlas.Group group : near) {
                Map<String, Long> kinds = group.sites().stream().collect(Collectors.groupingBy(Atlas.Site::kind, TreeMap::new, Collectors.counting()));
                LOG.info("ATLAS   {} sites, head {}, {}", group.sites().size(), group.head() == null ? "none" : group.head().kind(), kinds);
                groups++;
                if (!group.plants().isEmpty()) powered++;
                t.assertTrue(group.plants().size() <= 2, "Too many power plants: " + kinds);
                t.assertValueEqual(again.group(group.id()).sites().stream().map(Atlas.Site::found).toList(), group.sites().stream().map(Atlas.Site::found).toList(), "sites the second time");
                for (Atlas.Site site : group.sites()) {
                    t.assertTrue(site.equals(atlas.site(site.id())) && site.equals(atlas.siteAt(site.center())) && site.equals(atlas.starts(site.chunk())), "Nobody finds " + site);
                    t.assertTrue(atlas.decides(site.chunk()) && atlas.starts(new ChunkPos(site.chunk().x + 1, site.chunk().z)) == null, "It starts at the wrong place: " + site);
                }
            }
        }
        t.assertTrue(powered >= 0.85 * groups, "Only " + powered + " of " + groups + " groups have a power plant");
        t.succeed();
    }
}
