package subvoid.mod.far;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.far.Buildings.Building;
import subvoid.sim.far.FarKey;
import subvoid.sim.far.FarTile;

/** Puts one square of the far land together. It takes chunks as they were last seen, then buildings that will be there, and the land as it will be made for the rest. */
final class Maker {
    /** Places along the side of a rough cell that are looked at. */
    private static final int PLACES = 4;
    /** Rougher squares than this have cells wider than a building. */
    private static final int ROUGHEST_WITH_BUILDINGS = 3;
    /** Ground that falls faster than this shows its rock, if it falls further than a small step. */
    private static final double CLIFF = 0.9;
    private static final int STEP = 2;
    private static final int WIDE = FarTile.WIDE + 2;

    /** What one place looks like, in the numbers of {@link Kinds}. */
    private record Look(int top, short kind, short side, int roof, int under, short roofKind, byte light) {
        int highest() { return Math.max(top, roof); }
    }

    private final Known known;
    private final Buildings buildings;
    private final Kinds kinds;
    private final @Nullable Ground ground;
    private final Trees trees = new Trees();

    private FarKey key;
    private List<Building> near = List.of();
    private final Map<Long, Patch> patches = new HashMap<>();
    /** Heights of the natural ground, with two more rows on every side for how steep it is. */
    private final double[] heights = new double[WIDE * WIDE];
    private final Set<Short> layered = new HashSet<>();

    Maker(ServerLevel level, Known known, Buildings buildings, Kinds kinds) {
        this.known = known;
        this.buildings = buildings;
        this.kinds = kinds;
        var source = level.getChunkSource();
        ground = Ground.of(level, level.registryAccess(), source.getGenerator(), source.randomState(), kinds);
    }

    FarNet.Tile make(FarKey key) {
        this.key = key;
        patches.clear();
        layered.clear();
        Arrays.fill(heights, Double.NaN);
        int cell = key.cell();
        near = ground != null && key.level() <= ROUGHEST_WITH_BUILDINGS ? buildings.in(key.blockX() - cell, key.blockZ() - cell, key.wide() + 2 * cell) : List.of();
        FarTile tile = new FarTile();
        for (int x = -1; x <= FarTile.SIDE; x++) for (int z = -1; z <= FarTile.SIDE; z++) {
            Look look = look(tile, x, z);
            if (look == null) continue;
            int i = FarTile.at(x, z);
            tile.top[i] = (short) look.top;
            tile.kind[i] = look.kind;
            tile.side[i] = look.side;
            tile.light[i] = look.light;
            tile.roof[i] = (short) look.roof;
            if (look.roof == FarTile.NONE) continue;
            tile.under[i] = (short) look.under;
            tile.roofKind[i] = look.roofKind;
        }
        cliffs(tile, cell);
        return pack(tile);
    }

    private @Nullable Look look(FarTile tile, int x, int z) {
        int cell = key.cell(), left = key.blockX() + x * cell, back = key.blockZ() + z * cell, places = Math.min(cell / Patch.CELL, PLACES), step = cell / places;
        List<Look> found = new ArrayList<>(places * places);
        for (int i = 0; i < places; i++) for (int j = 0; j < places; j++) {
            // The middle of the part that this place stands for
            Look look = seen(left + i * step + step / 2, back + j * step + step / 2);
            if (look != null) found.add(look);
        }
        if (2 * found.size() < places * places) return ground == null ? null : natural(tile, x, z, left + cell / 2, back + cell / 2);
        // Woods and walls are higher than what is between them, and matter more
        if (found.size() > 1) found.sort(Comparator.comparingInt(Look::highest));
        return found.get(found.size() * 3 / 4);
    }

    /** What someone saw at a place, or what will be built there. */
    private @Nullable Look seen(int x, int z) {
        Patch patch = patches.computeIfAbsent(ChunkPos.asLong(x >> 4, z >> 4), chunk -> known.get(x >> 4, z >> 4));
        if (patch != null) {
            int i = Patch.at(x, z);
            return patch.top[i] == FarTile.NONE ? null : new Look(patch.top[i], patch.kind[i], patch.side[i], patch.roof[i], patch.under[i], patch.roofKind[i], patch.light[i]);
        }
        for (Building building : near) {
            Buildings.Cell cell = building.cells().get(Buildings.key(x, z));
            if (cell == null) continue;
            var biome = biome(x, z);
            // Under something that hangs in the air is the ground, which has gravel or grass on it
            BlockState kind = cell.kind() != null ? cell.kind() : Blocks.GRAVEL.defaultBlockState(), side = cell.side() != null ? cell.side() : kind;
            return new Look(cell.top(), kinds.number(kind, biome), kinds.number(side, biome), cell.roof(), cell.under(), cell.roofKind() == null ? 0 : kinds.number(cell.roofKind(), biome), (byte) 0);
        }
        return null;
    }

    private Biome biome(int x, int z) {
        ground.look(x, z, ground.height(x, z), 0);
        return ground.biome.value();
    }

    private Look natural(FarTile tile, int x, int z, int blockX, int blockZ) {
        double slope = Math.hypot(height(x + 1, z) - height(x - 1, z), height(x, z + 1) - height(x, z - 1)) / (2 * key.cell());
        ground.look(blockX, blockZ, height(x, z), slope);
        var biome = ground.biome.value();
        int top = ground.top;
        boolean built = false;
        for (Building building : near) {
            var walls = building.walls();
            double away = Math.hypot(Math.max(0, Math.max(walls.minX() - blockX, blockX - walls.maxX())), Math.max(0, Math.max(walls.minZ() - blockZ, blockZ - walls.maxZ())));
            if (away > building.slope()) continue;
            int most = away == 0 ? 0 : (int) (away * building.steepness() + 0.5);
            top = Mth.clamp(top - 1, building.floor() - most, building.floor() + most) + 1;
            built = true;
        }
        short[] layers = ground.layers();
        short kind = kinds.number(ground.kind, biome), side = kinds.number(ground.side, biome);
        if (layers != null) {
            if (tile.layers.length == 0) {
                tile.layers = layers.clone();
                for (short layer : layers) layered.add(layer);
                tile.lowest = ground.bottom();
            }
            side = FarTile.LAYERED;
        }
        if (built || !trees.look(blockX, blockZ, ground.biome, ground.kind)) return new Look(top, kind, side, FarTile.NONE, 0, (short) 0, (byte) 0);
        short crown = kinds.number(trees.kind, biome);
        // Bushes stand on the ground
        return trees.under == 0 ? new Look(top + trees.top, crown, crown, FarTile.NONE, 0, (short) 0, (byte) 0) : new Look(top, kind, side, top + trees.top, top + trees.under, crown, (byte) 0);
    }

    private double height(int x, int z) {
        int i = (x + 2) * WIDE + z + 2, cell = key.cell();
        if (Double.isNaN(heights[i])) heights[i] = ground.height(key.blockX() + x * cell + cell / 2, key.blockZ() + z * cell + cell / 2);
        return heights[i];
    }

    /** Only steep ground shows what is under the grass. */
    private void cliffs(FarTile tile, int cell) {
        for (int x = 0; x < FarTile.SIDE; x++) for (int z = 0; z < FarTile.SIDE; z++) {
            int i = FarTile.at(x, z), lowest = tile.top[i];
            if (!tile.known(i)) continue;
            for (int next : new int[] {FarTile.at(x - 1, z), FarTile.at(x + 1, z), FarTile.at(x, z - 1), FarTile.at(x, z + 1)}) if (tile.known(next)) lowest = Math.min(lowest, tile.top[next]);
            int falls = tile.top[i] - lowest;
            if (falls <= STEP || falls <= CLIFF * cell) tile.side[i] = tile.kind[i];
            else if (layered.contains(tile.side[i])) tile.side[i] = FarTile.LAYERED;
        }
    }

    /** Gives everything in a tile a number of its own, because the players do not know those of the server. */
    private FarNet.Tile pack(FarTile tile) {
        Map<Short, Short> numbers = new HashMap<>();
        List<Integer> states = new ArrayList<>(), biomes = new ArrayList<>();
        for (short[] list : new short[][] {tile.kind, tile.side, tile.roofKind, tile.layers}) for (int i = 0; i < list.length; i++) {
            if (list[i] == FarTile.LAYERED) continue;
            if (list != tile.layers && (!tile.known(i) || list == tile.roofKind && !tile.roofed(i))) continue;
            list[i] = numbers.computeIfAbsent(list[i], number -> {
                Kinds.Kind kind = kinds.kind(number);
                states.add(Block.getId(kind.state()));
                biomes.add(kinds.biome(kind));
                return (short) (states.size() - 1);
            });
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(FarTile.CELLS * 8);
        try {
            tile.write(new DataOutputStream(bytes));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new FarNet.Tile(key, states, biomes, bytes.toByteArray());
    }
}
