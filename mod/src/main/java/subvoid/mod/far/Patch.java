package subvoid.mod.far;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import subvoid.mod.content.Bars;
import subvoid.mod.content.HighVoltage;
import subvoid.sim.far.FarKey;
import subvoid.sim.far.FarTile;

/** What one chunk looks like from far away, as cells of the finest level. It never changes after it is made. */
final class Patch {
    static final int CELL = FarKey.FINEST, SIDE = 16 / CELL, CELLS = SIDE * SIDE;
    /** Blocks of ground that hang free, such as a bridge, up to this thickness. What is thicker counts as solid down to the ground. */
    private static final int THIN = 6;
    /** A gap under something has to be this high to be seen. */
    private static final int GAP = 2;
    /** What this many blocks under the top is made of shows on cliffs. */
    private static final int DEEP = 4;

    /** As in {@link FarTile}, with numbers of {@link Kinds}. */
    final short[] top = new short[CELLS], kind = new short[CELLS], side = new short[CELLS], roof = new short[CELLS], under = new short[CELLS], roofKind = new short[CELLS];
    final byte[] light = new byte[CELLS];

    Patch() {
        Arrays.fill(top, FarTile.NONE);
        Arrays.fill(roof, FarTile.NONE);
    }

    static int at(int x, int z) { return Math.floorMod(x, 16) / CELL * SIDE + Math.floorMod(z, 16) / CELL; }

    /** Looks at a chunk from above. */
    static Patch of(ServerLevel level, LevelChunk chunk, Kinds kinds) {
        Patch patch = new Patch();
        Column column = new Column(level, chunk);
        for (int cell = 0; cell < CELLS; cell++) {
            int left = cell / SIDE * CELL, back = cell % SIDE * CELL, highest = Integer.MIN_VALUE;
            for (int i = 0; i < CELL * CELL; i++) {
                if (!column.look(left + i / CELL, back + i % CELL)) continue;
                int height = Math.max(column.top, column.roof);
                if (height <= highest) {
                    patch.light[cell] = (byte) Math.max(patch.light[cell], column.light);
                    continue;
                }
                highest = height;
                patch.top[cell] = (short) column.top;
                patch.kind[cell] = kinds.number(column.kind, column.biome);
                patch.side[cell] = kinds.number(column.side, column.biome);
                patch.roof[cell] = (short) column.roof;
                patch.light[cell] = (byte) Math.max(patch.light[cell], column.light);
                if (column.roof == FarTile.NONE) continue;
                patch.under[cell] = (short) column.under;
                patch.roofKind[cell] = kinds.number(column.roofKind, column.biome);
            }
        }
        return patch;
    }

    /** One column of blocks, from the top. */
    private static final class Column {
        private final ServerLevel level;
        private final LevelChunk chunk;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int top, roof, under, light;
        BlockState kind, side, roofKind;
        Biome biome;

        Column(ServerLevel level, LevelChunk chunk) {
            this.level = level;
            this.chunk = chunk;
        }

        /** Returns whether there is anything at all. */
        boolean look(int x, int z) {
            pos.set(chunk.getPos().getBlockX(x), 0, chunk.getPos().getBlockZ(z));
            int bottom = chunk.getMinBuildHeight(), y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            boolean snow = false;
            BlockState state = Blocks.AIR.defaultBlockState();
            for (; y >= bottom && !seen(state = at(y)); y--) snow |= state.is(Blocks.SNOW);
            if (y < bottom) return false;
            Holder<Biome> here = level.getBiome(pos);
            biome = here.value();
            roof = FarTile.NONE;
            light = level.getBrightness(LightLayer.BLOCK, pos.setY(y + 1));
            BlockState first = snow ? Blocks.SNOW.defaultBlockState() : state;
            int low = low(y, bottom), next = low - 1;
            if (low > bottom && y - low < (leaves(state) ? 24 : THIN)) {
                while (next >= bottom && (!seen(at(next)) || leaves(state) && at(next).is(BlockTags.LOGS))) next--;
                // In a closed room nobody can look from outside
                if (next >= bottom && low - 1 - next >= GAP && (leaves(state) || level.getBrightness(LightLayer.SKY, pos.setY(low - 1)) > 0)) {
                    roof = y + 1;
                    under = low;
                    roofKind = first;
                    y = next;
                    state = first = at(y);
                    light = Math.max(light, level.getBrightness(LightLayer.BLOCK, pos.setY(y + 1)));
                }
            }
            top = y + 1;
            kind = first;
            BlockState deep = at(Math.max(y - DEEP, bottom));
            side = !state.getFluidState().isEmpty() || !seen(deep) ? state : deep;
            return true;
        }

        /** The lowest block that is joined to the one at the top. */
        private int low(int y, int bottom) {
            boolean leaves = leaves(at(y));
            int low = y;
            if (!leaves) {
                while (low > bottom && y - low < THIN && seen(at(low - 1))) low--;
                return low;
            }
            // The trunk of a tree goes on under its crown
            for (int down = y - 1; down > bottom && y - down < 24; down--) {
                BlockState state = at(down);
                if (leaves(state)) low = down;
                else if (!state.is(BlockTags.LOGS)) break;
            }
            return low;
        }

        private BlockState at(int y) { return chunk.getBlockState(pos.setY(y)); }
    }

    private static boolean leaves(BlockState state) { return state.is(BlockTags.LEAVES); }

    /** Whether something shows from far away. Grass and flowers do not, and neither do bars and insulators: a cell of the far land is a whole block or more, so a pylon would be a wall. */
    @SuppressWarnings("deprecation") // It asks for nothing but the block itself
    static boolean seen(BlockState state) { return !state.isAir() && !(state.getBlock() instanceof Bars.Bar || state.getBlock() instanceof HighVoltage.Held || state.getBlock() instanceof HighVoltage.Fence) && (state.blocksMotion() || !state.getFluidState().isEmpty()) && !state.is(BlockTags.SAPLINGS); }

    boolean same(Patch other) {
        return other != null && Arrays.equals(top, other.top) && Arrays.equals(kind, other.kind) && Arrays.equals(side, other.side) && Arrays.equals(roof, other.roof) && Arrays.equals(under, other.under) && Arrays.equals(roofKind, other.roofKind)
                && Arrays.equals(light, other.light);
    }

    interface Rename {
        int apply(short kind);
    }

    /** Asks for the names of everything in it. */
    void names(Rename names) {
        for (int i = 0; i < CELLS; i++) {
            if (top[i] == FarTile.NONE) continue;
            names.apply(kind[i]);
            names.apply(side[i]);
            if (roof[i] != FarTile.NONE) names.apply(roofKind[i]);
        }
    }

    void write(DataOutput out, Rename names) throws IOException {
        for (int i = 0; i < CELLS; i++) {
            out.writeShort(top[i]);
            if (top[i] == FarTile.NONE) continue;
            out.writeShort(names.apply(kind[i]));
            out.writeShort(names.apply(side[i]));
            out.writeByte(light[i]);
            out.writeShort(roof[i]);
            if (roof[i] == FarTile.NONE) continue;
            out.writeShort(under[i]);
            out.writeShort(names.apply(roofKind[i]));
        }
    }

    static Patch read(DataInput in, short[] names) throws IOException {
        Patch patch = new Patch();
        for (int i = 0; i < CELLS; i++) {
            patch.top[i] = in.readShort();
            if (patch.top[i] == FarTile.NONE) continue;
            patch.kind[i] = names[in.readUnsignedShort()];
            patch.side[i] = names[in.readUnsignedShort()];
            patch.light[i] = in.readByte();
            patch.roof[i] = in.readShort();
            if (patch.roof[i] == FarTile.NONE) continue;
            patch.under[i] = in.readShort();
            patch.roofKind[i] = names[in.readUnsignedShort()];
        }
        return patch;
    }
}
