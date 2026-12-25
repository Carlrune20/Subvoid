package subvoid.dev;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.mod.content.Content;

/** Hills with an outpost on them, to look at skies and light. */
final class Scenery {
    static final int GROUND = -60, SIZE = 104, ARRIVES = 1500, NEXT = 80;
    private static final BlockPos MIDDLE = new BlockPos(408, GROUND, 8);
    private static final int PLATFORM = 27;
    /** Where the eyes are, on the platform. */
    static final BlockPos LOOKOUT = MIDDLE.offset(0, PLATFORM + 1, 0);
    private static boolean built;

    private Scenery() {}

    private static int height(int x, int z) {
        double hills = 11 + 7 * Math.sin(x * 0.045 + 1) * Math.cos(z * 0.052) + 5 * Math.sin(x * 0.021 - z * 0.034) + 2 * Math.sin(x * 0.13 + z * 0.09);
        double near = Math.sqrt(x * x + z * z), far = Mth.clamp((near - 70) / 30, 0, 1);
        return (int) (hills * Mth.clamp(near / 40, 0.45, 1) + 10 * far);
    }

    static void build(ServerLevel level) {
        if (built) return;
        built = true;
        BlockState concrete = Content.CONCRETE.get().defaultBlockState(), steel = Content.STEEL_PLATE.get().defaultBlockState(), rail = Blocks.IRON_BARS.defaultBlockState();
        for (int x = -SIZE; x <= SIZE; x++)
            for (int z = -SIZE; z <= SIZE; z++) {
                int top = height(x, z), kind = Math.floorMod((x * 7349L ^ z * 9151L) * 48271L >> 7, 100);
                for (int y = Math.max(top - 4, 0); y <= top; y++) put(level, x, y, z, (y < top ? Blocks.STONE : kind < 12 ? Blocks.COARSE_DIRT : kind < 20 ? Blocks.STONE : Blocks.GRASS_BLOCK).defaultBlockState());
                if (kind == 50 && Math.floorMod(x, 3) == 0 && x * x + z * z > 400) tree(level, x, top + 1, z);
                else if (kind > 85 && Math.abs(x) > 8) put(level, x, top + 1, z, Blocks.SHORT_GRASS.defaultBlockState());
            }
        for (int x = -6; x <= 6; x++)
            for (int z = -6; z <= 6; z++) {
                boolean edge = Math.abs(x) == 6 || Math.abs(z) == 6, post = Math.floorMod(x, 4) == 2 && Math.floorMod(z, 4) == 2;
                put(level, x, PLATFORM - 2, z, concrete);
                if (edge && post) for (int y = 0; y < PLATFORM; y++) put(level, x, y, z, concrete);
                if (edge) put(level, x, PLATFORM - 1, z, post ? concrete : rail);
            }
        for (int side = 0; side < 4; side++) {
            int x = side < 2 ? 34 : -38, z = side % 2 == 0 ? 20 : -24, base = height(x, z);
            for (int y = base; y < base + 22; y++)
                for (int c = 0; c < 4; c++) put(level, x + c % 2 * 4, y, z + c / 2 * 4, y % 5 == 0 ? steel : rail);
            for (int i = 0; i < 25; i++) for (int y = base + 11; y <= base + 22; y += 11) put(level, x + i % 5, y, z + i / 5, steel);
            put(level, x + 2, base + 21, z + 2, Blocks.SEA_LANTERN.defaultBlockState());
        }
        // A building with a window towards every side, for light that falls in
        int floor = 14;
        for (int x = 12; x <= 26; x++)
            for (int z = -6; z <= 8; z++)
                for (int y = 0; y <= floor + 7; y++) {
                    boolean wall = x == 12 || x == 26 || z == -6 || z == 8, window = y > floor + 1 && y < floor + 5 && Math.floorMod(x + z, 4) > 1;
                    if (y == floor + 7 || y <= floor || wall && !window) put(level, x, y, z, y == floor + 7 ? steel : concrete);
                    else put(level, x, y, z, Blocks.AIR.defaultBlockState());
                }
    }

    private static void tree(ServerLevel level, int x, int y, int z) {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 3; dy < 6; dy++) if (Math.abs(dx) + Math.abs(dz) + dy < 7) put(level, x + dx, y + dy, z + dz, Blocks.OAK_LEAVES.defaultBlockState());
        for (int dy = 0; dy < 4; dy++) put(level, x, y + dy, z, Blocks.OAK_LOG.defaultBlockState());
    }

    private static void put(ServerLevel level, int x, int y, int z, BlockState state) { level.setBlock(MIDDLE.offset(x, y, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); }
}
