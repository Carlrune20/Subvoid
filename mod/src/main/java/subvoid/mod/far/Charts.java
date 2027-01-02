package subvoid.mod.far;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import subvoid.mod.Subvoid;
import subvoid.sim.chart.Chart;
import subvoid.sim.chart.Ground;
import subvoid.sim.chart.Picture;
import subvoid.sim.faction.Names;

/**
 * The survey that maps of one world show. It comes from the same formulas that make the land, so nobody has to go there first. Threads in the background make it in squares,
 * and only the thread of the server asks for them. {@code docs/map.md} explains it.
 */
public final class Charts {
    private static final Logger LOG = LogUtils.getLogger();
    /** Cells along the side of a square. */
    private static final int SIDE = 64, KEPT = 400, AT_ONCE = 3;
    /** How much brighter a slope toward the light is, and how much darker a line of the same height. */
    private static final double RELIEF = 7;
    private static final int LINE = 3;
    /** Blocks between two of those lines, for each block of a cell, and the least. */
    private static final int LINES = 5, FINEST_LINES = 10;
    /** Maps with larger cells than this do not show single buildings, and those with larger ones than the other do not show sites. */
    private static final int WALLS = 4, SITES = 16;
    /** Where the colors for heights change. */
    private static final int LOW = 22, HILLS = 60, HIGH = 130;
    /** Cells between two places where it looks for the border of a sector. */
    private static final int COARSE = 8;
    /** The sites that are on the maps. Others are for people to find. */
    private static final ResourceKey<StructureSet> KNOWN = ResourceKey.create(Registries.STRUCTURE_SET, Subvoid.id("places"));

    private record Key(int step, int x, int z) {}

    /** @param land the cells for the layer with the land, without the lines @param heights of the ground */
    private record Square(byte[] land, byte[] relief, short[] heights, List<Chart.Mark> marks) {}

    private final ServerLevel level;
    private final Buildings buildings;
    private final ExecutorService makers;
    private final ThreadLocal<subvoid.mod.far.Ground> ground;
    private final Names names;
    private final Map<Key, Square> squares = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key, Square> eldest) { return size() > KEPT; }
    };
    private final Set<Key> making = new HashSet<>();

    Charts(ServerLevel level, Buildings buildings, Kinds kinds, ExecutorService makers) {
        this.level = level;
        this.buildings = buildings;
        this.makers = makers;
        names = new Names(level.getSeed());
        var source = level.getChunkSource();
        ground = ThreadLocal.withInitial(() -> subvoid.mod.far.Ground.of(level, level.registryAccess(), source.getGenerator(), source.randomState(), kinds));
    }

    /** What a computer in this world can show, or null if nobody knows the land there. @param here where it is, or null if it cannot tell */
    public static @Nullable Chart of(ServerLevel level, @Nullable BlockPos here) {
        Charts charts = FarWorld.charts(level);
        if (charts == null || charts.ground.get() == null) return null;
        Chart.Spot spot = here == null ? null : new Chart.Spot(here.getX(), here.getZ());
        return new Chart() {
            @Override public Sheet look(View view) { return charts.look(view); }
            @Override public @Nullable Spot here() { return spot; }
        };
    }

    private Chart.Sheet look(Chart.View view) {
        byte[] cells = new byte[view.wide() * view.high()];
        int left = view.left(), top = view.top();
        boolean done = true;
        Set<Chart.Mark> marks = new HashSet<>();
        List<Key> missing = new ArrayList<>();
        for (int i = Math.floorDiv(left, SIDE); i <= Math.floorDiv(left + view.wide() - 1, SIDE); i++) for (int j = Math.floorDiv(top, SIDE); j <= Math.floorDiv(top + view.high() - 1, SIDE); j++) {
            Key key = new Key(view.step(), i, j);
            Square square = squares.get(key);
            if (square == null) {
                missing.add(key);
                done = false;
                continue;
            }
            marks.addAll(square.marks);
            byte[] from = view.layer() == Chart.Layer.LAND ? square.land : square.relief;
            int first = Math.max(left, i * SIDE), last = Math.min(left + view.wide(), (i + 1) * SIDE);
            for (int z = Math.max(top, j * SIDE); z < Math.min(top + view.high(), (j + 1) * SIDE); z++) System.arraycopy(from, (z - j * SIDE) * SIDE + first - i * SIDE, cells, (z - top) * view.wide() + first - left, last - first);
        }
        // The middle comes first
        double middleX = left + view.wide() / 2.0, middleZ = top + view.high() / 2.0;
        missing.sort(java.util.Comparator.comparingDouble(key -> Math.hypot((key.x + 0.5) * SIDE - middleX, (key.z + 0.5) * SIDE - middleZ)));
        missing.forEach(this::make);
        subvoid.mod.far.Ground land = ground.get();
        double height = land.height(view.x(), view.z());
        land.look(view.x(), view.z(), height, 0);
        String area = names.area(view.x(), view.z(), land.biome.unwrapKey().map(key -> key.location().getPath()).orElse(""));
        return new Chart.Sheet(cells, List.copyOf(marks), area, land.top, done);
    }

    private void make(Key key) {
        if (making.size() >= AT_ONCE || !making.add(key)) return;
        try {
            makers.execute(() -> {
                Square made = null;
                try {
                    made = draw(key);
                } catch (RuntimeException e) {
                    LOG.warn("Could not draw the map at {}", key, e);
                }
                Square square = made != null ? made : new Square(new byte[SIDE * SIDE], new byte[SIDE * SIDE], new short[SIDE * SIDE], List.of());
                level.getServer().execute(() -> {
                    making.remove(key);
                    squares.put(key, square);
                });
            });
        } catch (RejectedExecutionException e) {
            // The world closes
            making.remove(key);
        }
    }

    // On the threads in the background

    private Square draw(Key key) {
        subvoid.mod.far.Ground land = ground.get();
        int step = key.step, left = key.x * SIDE, top = key.z * SIDE, wide = SIDE + 2, lines = Math.max(FINEST_LINES, LINES * step);
        double[] heights = new double[wide * wide];
        for (int z = 0; z < wide; z++) for (int x = 0; x < wide; x++) heights[z * wide + x] = land.height((left + x - 1) * step + step / 2, (top + z - 1) * step + step / 2);
        byte[] cells = new byte[SIDE * SIDE], relief = new byte[SIDE * SIDE];
        short[] tops = new short[SIDE * SIDE];
        Set<Long> walls = new HashSet<>();
        List<Chart.Mark> marks = new ArrayList<>();
        if (step <= SITES) for (Buildings.Building building : buildings.in(left * step, top * step, SIDE * step, set -> set.is(KNOWN))) {
            var box = building.walls();
            marks.add(new Chart.Mark(title(building), (box.minX() + box.maxX()) / 2, (box.minZ() + box.maxZ()) / 2));
            if (step <= WALLS) walls.addAll(building.cells().keySet());
        }
        boolean[] border = borders(left, top, step);
        for (int z = 0; z < SIDE; z++) for (int x = 0; x < SIDE; x++) {
            int at = (z + 1) * wide + x + 1, i = z * SIDE + x, blockX = (left + x) * step + step / 2, blockZ = (top + z) * step + step / 2;
            double height = heights[at], east = (heights[at + 1] - heights[at - 1]) / (2 * step), south = (heights[at + wide] - heights[at - wide]) / (2 * step);
            land.look(blockX, blockZ, height, Math.hypot(east, south));
            boolean water = land.kind.is(Blocks.WATER);
            tops[i] = (short) land.top;
            // Light comes from the north west, as on maps of old
            double slope = (east + south) * 0.7, lit = Picture.EVEN + RELIEF * slope / (1 + 0.6 * Math.abs(slope));
            if (!water && (line(height, lines) != line(heights[at + 1], lines) || line(height, lines) != line(heights[at + wide], lines))) lit -= LINE;
            int bright = water ? Picture.EVEN : (int) Math.round(lit);
            boolean wall = walls.contains(Buildings.key(blockX, blockZ));
            cells[i] = wall ? Picture.cell(Ground.BUILT, Picture.EVEN) : Picture.cell(border[i] ? Ground.BORDER : ground(land.kind, land.biome.unwrapKey().map(name -> name.location().getPath()).orElse("")), bright);
            relief[i] = wall ? cells[i] : Picture.cell(border[i] ? Ground.BORDER : water ? Ground.WATER : height < LOW ? Ground.LOW : height < HILLS ? Ground.HILLS : height < HIGH ? Ground.HIGH : Ground.PEAKS, bright);
        }
        return new Square(cells, relief, tops, marks);
    }

    private static int line(double height, int lines) { return (int) Math.floor(height / lines); }

    /** What a building is called until someone gives it a better name. */
    private static String title(Buildings.Building building) { return building.name(); }

    /** Cells where a sector ends. It only looks closely where the corners of a part are not in the same one. */
    private boolean[] borders(int left, int top, int step) {
        boolean[] border = new boolean[SIDE * SIDE];
        Map<Long, String> known = new HashMap<>();
        for (int i = 0; i < SIDE; i += COARSE) for (int j = 0; j < SIDE; j += COARSE) {
            String first = sector(known, left + i, top + j, step);
            if (first.equals(sector(known, left + i + COARSE, top + j, step)) && first.equals(sector(known, left + i, top + j + COARSE, step)) && first.equals(sector(known, left + i + COARSE, top + j + COARSE, step))) continue;
            for (int x = i; x < i + COARSE; x++) for (int z = j; z < j + COARSE; z++) {
                String here = sector(known, left + x, top + z, step);
                border[z * SIDE + x] = !here.equals(sector(known, left + x + 1, top + z, step)) || !here.equals(sector(known, left + x, top + z + 1, step));
            }
        }
        return border;
    }

    private String sector(Map<Long, String> known, int x, int z, int step) { return known.computeIfAbsent(BlockPos.asLong(x, 0, z), at -> names.sector((double) x * step, (double) z * step).name()); }

    private static Ground ground(BlockState kind, String biome) {
        if (kind.is(Blocks.WATER)) return Ground.WATER;
        if (kind.is(Blocks.SNOW) || kind.is(Blocks.SNOW_BLOCK) || kind.is(Blocks.POWDER_SNOW)) return Ground.SNOW;
        if (kind.is(BlockTags.SAND) || kind.is(BlockTags.TERRACOTTA) || kind.is(Blocks.SANDSTONE) || kind.is(Blocks.RED_SANDSTONE)) return Ground.SAND;
        if (kind.is(BlockTags.DIRT)) return biome.contains("forest") ? Ground.FOREST : biome.contains("scrub") || biome.contains("shore") ? Ground.SCRUB : Ground.GRASS;
        return Ground.ROCK;
    }
}
