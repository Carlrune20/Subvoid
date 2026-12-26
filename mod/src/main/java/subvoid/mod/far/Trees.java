package subvoid.mod.far;

import it.unimi.dsi.fastutil.HashCommon;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.mod.Subvoid;

/** Trees and bushes where nobody was yet. There are as many as in the real forest, but each stands somewhere else. */
final class Trees {
    /** How many there are in a chunk. The files in {@code worldgen/placed_feature} say the same. */
    private record Growth(double conifers, double oaks, double bushes) {}

    private static final Growth NOTHING = new Growth(0, 0, 0);
    private static final Map<ResourceLocation, Growth> GROWTH = Map.of(Subvoid.id("blue_forest"), new Growth(9.7, 0, 1.3), Subvoid.id("highlands"), new Growth(0.33, 0, 0), Subvoid.id("blue_steppe"), new Growth(0, 0.07, 1),
            Subvoid.id("teal_scrub"), new Growth(0, 0, 12.5), Subvoid.id("lakeshore"), new Growth(0, 0, 1.5));
    private static final int CHUNK = 16, WIDEST = 5;

    /** The crown over the last place that was looked at. Heights count from the ground. */
    int top, under;
    BlockState kind;

    /** Returns whether there is a crown over a place. */
    boolean look(int x, int z, Holder<Biome> biome, BlockState ground) {
        Growth growth = biome.unwrapKey().map(key -> GROWTH.getOrDefault(key.location(), NOTHING)).orElse(NOTHING);
        if (growth == NOTHING || !ground.is(BlockTags.DIRT)) return false;
        top = 0;
        for (int cx = x - WIDEST >> 4; cx <= x + WIDEST >> 4; cx++) for (int cz = z - WIDEST >> 4; cz <= z + WIDEST >> 4; cz++) {
            long chunk = HashCommon.mix(cx * 0x9E3779B97F4A7C15L ^ cz * 0xC2B2AE3D27D4EB4FL);
            grow(chunk, 1, growth.conifers, x - CHUNK * cx, z - CHUNK * cz);
            grow(chunk, 2, growth.oaks, x - CHUNK * cx, z - CHUNK * cz);
            grow(chunk, 3, growth.bushes, x - CHUNK * cx, z - CHUNK * cz);
        }
        return top > 0;
    }

    private void grow(long chunk, int form, double count, int x, int z) {
        for (int i = 0; i < count; i++) {
            long luck = HashCommon.mix(chunk + 64 * form + i);
            if (count - i < 1 && (luck >>> 48) / 65536.0 >= count - i) return;
            double away = Math.hypot(x - (luck & 15) - 0.5, z - (luck >> 4 & 15) - 0.5);
            int more = (int) (luck >> 8 & 3), high, low;
            if (form == 1) {
                double wide = 2.6 + 0.3 * more;
                if (away >= wide) continue;
                high = (int) Math.round((10 + (luck >> 10 & 7) * 0.8) * (1 - 0.75 * away / wide));
                low = 3;
            } else if (form == 2) {
                if (away >= WIDEST) continue;
                high = 11 + more - (int) (away * away / 6);
                low = 5;
            } else {
                boolean big = more == 0;
                if (away >= (big ? 2.4 : 1.5)) continue;
                high = big && away < 1.5 ? 3 : 2;
                low = 0;
            }
            if (high <= top) continue;
            top = high;
            under = low;
            kind = (form == 1 ? Blocks.SPRUCE_LEAVES : Blocks.OAK_LEAVES).defaultBlockState();
        }
    }
}
