package subvoid.mod.far;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.apache.commons.io.FileUtils;
import subvoid.mod.Subvoid;
import subvoid.sim.far.FarKey;
import subvoid.sim.far.FarTile;

/** What people see beyond the chunks that they have. How it becomes a shape is tested in {@code sim}. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class FarTests {
    private FarTests() {}

    private static Kinds kinds(GameTestHelper t) { return new Kinds(t.getLevel().registryAccess().registryOrThrow(Registries.BIOME)); }

    /** The ground that is worked out without chunks is where the game makes it later. */
    @GameTest(template = "empty")
    public static void farGroundIsWhereItWillBe(GameTestHelper t) {
        var registries = t.getLevel().registryAccess();
        var generator = (NoiseBasedChunkGenerator) registries.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).createWorldDimensions().get(LevelStem.OVERWORLD).orElseThrow().generator();
        RandomState random = RandomState.create(generator.generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), 1);
        LevelHeightAccessor whole = LevelHeightAccessor.create(-128, 448);
        Ground ground = Ground.of(whole, registries, generator, random, kinds(t));
        t.assertTrue(ground != null, "This is not the planet");
        int all = 0, off = 0, grass = 0, water = 0;
        for (int x = -3000; x <= 3000; x += 370) for (int z = -3000; z <= 3000; z += 370) {
            ground.look(x, z, ground.height(x, z), 0);
            int real = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, whole, random);
            all++;
            // Broken ground in the mountains and mouths of caves are left out from far away
            if (Math.abs(real - ground.top) > 4) off++;
            if (ground.kind.is(Blocks.GRASS_BLOCK)) grass++;
            if (ground.kind.is(Blocks.WATER)) water++;
        }
        t.assertTrue(off < all / 10, off + " of " + all + " places are at another height");
        t.assertTrue(grass > all / 5 && water < all / 5, grass + " places with grass and " + water + " with water of " + all);
        t.succeed();
    }

    /** A tower and a roof on it that hangs over, seen from far away, before and after a save. */
    @GameTest(template = "empty")
    public static void buildingsAreSeenFromFarAway(GameTestHelper t) throws IOException {
        var level = t.getLevel();
        // The middle of a chunk of its own
        BlockPos at = new BlockPos((t.absolutePos(BlockPos.ZERO).getX() >> 4 << 4) + 4004, 100, 4004);
        level.getChunk(at);
        for (int y = 0; y < 12; y++) for (int i = 0; i < 4; i++) level.setBlock(at.offset(i & 1, y, i >> 1), Blocks.BRICKS.defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int i = 0; i < 4; i++) level.setBlock(at.offset(2 + (i & 1), 11, i >> 1), Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int i = 0; i < 4; i++) level.setBlock(at.offset(2 + (i & 1), 3, i >> 1), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        Kinds kinds = kinds(t);
        Path folder = Files.createTempDirectory("far");
        try {
            Known known = new Known(folder, kinds);
            int chunkX = at.getX() >> 4, chunkZ = at.getZ() >> 4;
            Patch patch = Patch.of(level, level.getChunkAt(at), kinds);
            t.assertTrue(known.put(chunkX, chunkZ, patch), "Nothing new");
            t.assertFalse(known.put(chunkX, chunkZ, Patch.of(level, level.getChunkAt(at), kinds)), "The same chunk looks different");
            known.save();
            // Another world has other numbers for the same blocks
            Kinds others = kinds(t);
            others.number(Blocks.DIRT.defaultBlockState(), level.getBiome(at).value());
            check(t, new Maker(level, new Known(folder, others), new Buildings(level), others), at);
            check(t, new Maker(level, known, new Buildings(level), kinds), at);
        } finally {
            FileUtils.deleteDirectory(folder.toFile());
        }
        t.succeed();
    }

    private static void check(GameTestHelper t, Maker maker, BlockPos at) throws IOException {
        FarKey key = FarKey.of(0, at.getX(), at.getZ());
        FarNet.Tile made = maker.make(key);
        FarTile tile = FarTile.read(new DataInputStream(new ByteArrayInputStream(made.cells())));
        int tower = FarTile.at((at.getX() - key.blockX()) / 2, (at.getZ() - key.blockZ()) / 2), roof = FarTile.at((at.getX() + 2 - key.blockX()) / 2, (at.getZ() - key.blockZ()) / 2);
        t.assertValueEqual((int) tile.top[tower], 112, "top of the tower");
        t.assertValueEqual(state(made, tile.kind[tower]), Blocks.BRICKS.defaultBlockState(), "tower");
        t.assertValueEqual((int) tile.top[roof], 104, "ground under the roof");
        t.assertValueEqual((int) tile.roof[roof], 112, "top of the roof");
        t.assertValueEqual((int) tile.under[roof], 111, "bottom of the roof");
        t.assertValueEqual(state(made, tile.roofKind[roof]), Blocks.GOLD_BLOCK.defaultBlockState(), "roof");
        t.assertValueEqual(state(made, tile.kind[roof]), Blocks.STONE.defaultBlockState(), "ground");
    }

    private static BlockState state(FarNet.Tile tile, short number) { return Block.stateById(tile.states().get(number)); }
}
