package subvoid.mod.far;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import subvoid.mod.places.Groups;
import subvoid.mod.places.Outline;
import subvoid.sim.far.FarTile;

/** Buildings that the world will have where nobody was yet, so that people see them from far away. Safe to use from any thread. */
final class Buildings {
    private static final Logger LOG = LogUtils.getLogger();
    /** Chunks that a building can reach away from the one it belongs to. */
    private static final int REACH = 9;
    /** Blocks above the floor that count, and below it. */
    private static final int HIGH = 60, LOW = 3;
    /** A gap in a building has to be this high to be seen. */
    private static final int GAP = 3;
    /** Something that has walls within this many cells on every side is a room, and closed. */
    private static final int ROOM = 14;

    /** One building.
     * @param name what the place is called, such as "Base Palisade-23"
     * @param box all of it, with the ground that is changed around it
     */
    record Building(String name, BoundingBox box, BoundingBox walls, int floor, int slope, double steepness, Map<Long, Cell> cells) {}

    /** What stands on one cell of the finest level. Heights are as in {@link FarTile}. */
    record Cell(int top, BlockState kind, BlockState side, int roof, int under, @Nullable BlockState roofKind) {}

    private final ServerLevel level;
    private final Map<Long, List<Building>> known = new ConcurrentHashMap<>();

    Buildings(ServerLevel level) { this.level = level; }

    /** All buildings that reach into a square. */
    List<Building> in(int blockX, int blockZ, int wide) { return in(blockX, blockZ, wide, set -> true); }

    /** The same for some kinds of buildings. */
    List<Building> in(int blockX, int blockZ, int wide, Predicate<Holder<StructureSet>> kinds) {
        List<Building> found = new ArrayList<>();
        var state = level.getChunkSource().getGeneratorState();
        BoundingBox square = new BoundingBox(blockX, Integer.MIN_VALUE / 2, blockZ, blockX + wide - 1, Integer.MAX_VALUE / 2, blockZ + wide - 1);
        int left = (blockX >> 4) - REACH, back = (blockZ >> 4) - REACH, right = (blockX + wide - 1 >> 4) + REACH, front = (blockZ + wide - 1 >> 4) + REACH;
        for (Holder<StructureSet> set : state.possibleStructureSets()) {
            if (!kinds.test(set) || !(set.value().placement() instanceof RandomSpreadStructurePlacement placement)) continue;
            int step = placement.spacing();
            for (int x = Math.floorDiv(left, step); x <= Math.floorDiv(right, step); x++) for (int z = Math.floorDiv(back, step); z <= Math.floorDiv(front, step); z++) {
                ChunkPos chunk = placement.getPotentialStructureChunk(state.getLevelSeed(), x * step, z * step);
                if (chunk.x < left || chunk.x > right || chunk.z < back || chunk.z > front || !placement.isStructureChunk(state, chunk.x, chunk.z)) continue;
                for (Building building : known.computeIfAbsent(chunk.toLong(), key -> look(chunk))) if (building.box.intersects(square)) found.add(building);
            }
        }
        return found;
    }

    /** Lets the game decide what will be there, in a chunk that is thrown away. */
    private List<Building> look(ChunkPos pos) {
        try {
            var source = level.getChunkSource();
            var chunk = new ProtoChunk(pos, UpgradeData.EMPTY, level, level.registryAccess().registryOrThrow(Registries.BIOME), null);
            Outline.plan(() -> source.getGenerator().createStructures(level.registryAccess(), source.getGeneratorState(), level.structureManager(), chunk, level.getStructureManager()));
            List<Building> found = new ArrayList<>();
            for (StructureStart start : chunk.getAllStarts().values()) {
                Drawing drawing = new Drawing();
                if (start.isValid()) Outline.draw(start.getPieces(), drawing);
                if (drawing.walls != null) found.add(drawing.finish(title(level, start)));
            }
            return found;
        } catch (RuntimeException e) {
            LOG.warn("Could not look up the building at chunk {}", pos, e);
            return List.of();
        }
    }

    /** The name of the place, or what kind it is if it has none. */
    private static String title(ServerLevel level, StructureStart start) {
        Groups.Label label = Groups.label(level, start.getChunkPos());
        if (label != null) return label.name();
        ResourceLocation id = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
        return id == null ? "Site" : id.getPath().substring(0, 1).toUpperCase(Locale.ROOT) + id.getPath().substring(1).replace('_', ' ');
    }

    static long key(int x, int z) { return ChunkPos.asLong(Math.floorDiv(x, Patch.CELL), Math.floorDiv(z, Patch.CELL)); }

    /** Collects the blocks of one building. */
    private static final class Drawing implements Outline.Drawer {
        private final Map<Long, BlockState[]> columns = new HashMap<>();
        BoundingBox walls;
        private int floor, slope;
        private double steepness;

        @Override
        public void ground(BoundingBox building, int floor, boolean gravel, int slope, double steepness) {
            walls = building;
            this.floor = floor;
            this.slope = slope;
            this.steepness = steepness;
        }

        @Override
        public void block(BlockPos pos, BlockState state) {
            int y = pos.getY() - floor + LOW;
            if (walls == null || y < 0 || y >= LOW + HIGH || !Patch.seen(state)) return;
            columns.computeIfAbsent(key(pos.getX(), pos.getZ()), k -> new BlockState[LOW + HIGH])[y] = state;
        }

        Building finish(String name) {
            Map<Long, Cell> cells = new HashMap<>();
            columns.forEach((key, column) -> cells.put(key, cell(ChunkPos.getX(key), ChunkPos.getZ(key), column)));
            return new Building(name, new BoundingBox(walls.minX() - slope, floor - LOW, walls.minZ() - slope, walls.maxX() + slope, floor + HIGH, walls.maxZ() + slope), walls, floor, slope, steepness, cells);
        }

        private Cell cell(int x, int z, BlockState[] column) {
            int y = column.length - 1;
            while (column[y] == null) y--;
            int low = y;
            while (low > 0 && column[low - 1] != null) low--;
            int next = low - 1;
            while (next >= 0 && column[next] == null) next--;
            // Below everything is the ground that was made level
            next = Math.max(next, LOW);
            BlockState side = column[(y + low) / 2];
            if (low - 1 - next < GAP || closed(x, z, (low + next) / 2)) return new Cell(height(y), column[y], side, FarTile.NONE, 0, null);
            return new Cell(height(next), column[next], column[next], height(y), height(low) - 1, column[y]);
        }

        /** Height of the upper side of a block. */
        private int height(int y) { return floor - LOW + y + 1; }

        private boolean closed(int x, int z, int y) { return wall(x, z, y, 1, 0) && wall(x, z, y, -1, 0) && wall(x, z, y, 0, 1) && wall(x, z, y, 0, -1); }

        private boolean wall(int x, int z, int y, int dx, int dz) {
            for (int i = 1; i <= ROOM; i++) {
                BlockState[] column = columns.get(ChunkPos.asLong(x + i * dx, z + i * dz));
                if (column != null && column[y] != null) return true;
            }
            return false;
        }
    }
}
