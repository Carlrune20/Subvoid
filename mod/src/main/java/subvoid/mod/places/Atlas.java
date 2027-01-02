package subvoid.mod.places;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntBinaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.Subvoid;
import subvoid.mod.land.Terrain;

/**
 * Which place stands where in the whole world, and which of them belong together. Everything follows from the seed of the world, so it can answer for land that nobody has
 * seen, from any thread, and nothing has to be saved. The structures only build what it says.
 *
 * <p>The grid of the structure set {@code places} has room for one place in each cell. Each cell belongs to the group whose middle is closest. A group has one or two power
 * plants and one headquarters if there is ground for them, and after that whatever fits.
 */
public final class Atlas {
    /** The id of what stands outside the plan, because of a command or a test. */
    public static final long NOWHERE = Long.MIN_VALUE;
    private static final ResourceKey<StructureSet> PLACES = ResourceKey.create(Registries.STRUCTURE_SET, Subvoid.id("places"));
    /** Cells between the middles of two groups, and how far a middle can be from the middle of its square, as a share of that. */
    private static final int ACROSS = 4;
    private static final double SHIFT = 0.3;
    /** Groups of a hundred that have a second power plant if there is ground for it. */
    private static final int SECOND = 60;
    /** Blocks between a pylon and other buildings, and how far a line can be from the land of its group. */
    private static final int BESIDE = 4, LINES = 400;
    private static final String PLANT = "plant";
    private static final List<String> HEADS = List.of("base", "lab");
    private static final int GROUP_SALT = 7_340_033, CHOICE_SALT = 15_485_863;

    private static final Map<RandomState, Atlas> ALL = new ConcurrentHashMap<>();

    /**
     * One place.
     *
     * @param id of its cell, and so the same in every game with this world
     * @param group the id of its group
     * @param kind such as {@code base} or {@code warehouse}, like the structure and the folder of its pieces
     * @param chunk where its structure starts
     * @param center of its ground, on the height of its floor
     * @param ground what it takes above the ground. The levels below can be wider
     */
    public record Site(long id, long group, String kind, int strength, ChunkPos chunk, BlockPos center, BoundingBox ground, Planned.Found found) {
        @Override public boolean equals(Object other) { return other instanceof Site site && site.id == id; }
        @Override public int hashCode() { return Long.hashCode(id); }
    }

    /**
     * Places that belong together.
     *
     * @param seed for names and everything else that is different in each group
     * @param sites all of them, in the order of their cells
     * @param head the headquarters, or null for a group without any place
     */
    public record Group(long id, long seed, List<Site> sites, @Nullable Site head) {
        /** Its power plants. In steep land there may be none. */
        public List<Site> plants() { return sites.stream().filter(site -> site.kind.equals(PLANT)).toList(); }

        public @Nullable Site site(long id) { return sites.stream().filter(site -> site.id == id).findFirst().orElse(null); }

        @Override public boolean equals(Object other) { return other instanceof Group group && group.id == id; }
        @Override public int hashCode() { return Long.hashCode(id); }
    }

    private record Cell(int x, int z) {
        long id() { return ChunkPos.asLong(x, z); }
    }

    private record Kind(Planned planned, Structure structure, int weight) {}

    private final RegistryAccess registries;
    private final ChunkGenerator generator;
    private final BiomeSource biomes;
    private final RandomState state;
    private final StructureTemplateManager templates;
    private final long seed;
    private final LevelHeightAccessor heights;
    private final RandomSpreadStructurePlacement placement;
    private final List<Kind> kinds;
    private final Map<Long, Group> groups = new ConcurrentHashMap<>();
    private final Map<Long, Power> powers = new ConcurrentHashMap<>();

    private Atlas(RegistryAccess registries, ChunkGenerator generator, BiomeSource biomes, RandomState state, StructureTemplateManager templates, long seed, LevelHeightAccessor heights, StructureSet set) {
        this.registries = registries;
        this.generator = generator;
        this.biomes = biomes;
        this.state = state;
        this.templates = templates;
        this.seed = seed;
        this.heights = heights;
        placement = (RandomSpreadStructurePlacement) set.placement();
        kinds = set.structures().stream().filter(entry -> entry.structure().value() instanceof Planned).map(entry -> new Kind((Planned) entry.structure().value(), entry.structure().value(), entry.weight())).toList();
    }

    /** The plan of this world, or null if it is not our planet. */
    public static @Nullable Atlas of(ServerLevel level) {
        var chunks = level.getChunkSource();
        return of(level.registryAccess(), chunks.getGenerator(), chunks.getGenerator().getBiomeSource(), chunks.randomState(), level.getStructureManager(), chunks.getGeneratorState().getLevelSeed(), level);
    }

    static @Nullable Atlas of(Structure.GenerationContext context) {
        return of(context.registryAccess(), context.chunkGenerator(), context.biomeSource(), context.randomState(), context.structureTemplateManager(), context.seed(), context.heightAccessor());
    }

    /** All of it without a world, for tests too. */
    static @Nullable Atlas of(RegistryAccess registries, ChunkGenerator generator, BiomeSource biomes, RandomState state, StructureTemplateManager templates, long seed, LevelHeightAccessor heights) {
        Atlas known = ALL.get(state);
        if (known != null) return known;
        StructureSet set = Terrain.of(generator, state) == null ? null : registries.registryOrThrow(Registries.STRUCTURE_SET).get(PLACES);
        if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement)) return null;
        return ALL.computeIfAbsent(state, each -> new Atlas(registries, generator, biomes, state, templates, seed, LevelHeightAccessor.create(heights.getMinBuildHeight(), heights.getHeight()), set));
    }

    /** Worlds of another game are gone. */
    static void forget() { ALL.clear(); }

    // Questions

    /** The place that this chunk starts, or null. */
    @Nullable Site starts(ChunkPos chunk) {
        Site site = cell(new Cell(Math.floorDiv(chunk.x, placement.spacing()), Math.floorDiv(chunk.z, placement.spacing())));
        return site != null && site.chunk.equals(chunk) ? site : null;
    }

    /** Whether this is the one chunk of its cell where a place can start. */
    boolean decides(ChunkPos chunk) { return placement.getPotentialStructureChunk(seed, chunk.x, chunk.z).equals(chunk); }

    /** The place with this id, or null. */
    public @Nullable Site site(long id) { return id == NOWHERE ? null : cell(new Cell(ChunkPos.getX(id), ChunkPos.getZ(id))); }

    /** The place whose cell this is in, or null if nothing stands in that cell. It can be a few hundred blocks away. */
    public @Nullable Site near(BlockPos pos) { return cell(cellOf(pos)); }

    /** The place whose ground is at most this far from here, above it or under it, or null. */
    public @Nullable Site siteAt(BlockPos pos, int margin) {
        // A place can reach over the edge of its cell
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Cell cell = cellOf(pos);
            Site site = cell(new Cell(cell.x + dx, cell.z + dz));
            if (site != null && site.ground.inflatedBy(margin).intersects(pos.getX(), pos.getZ(), pos.getX(), pos.getZ())) return site;
        }
        return null;
    }

    public @Nullable Site siteAt(BlockPos pos) { return siteAt(pos, 0); }

    /** The group whose land this is. */
    public Group groupAt(BlockPos pos) { return group(owner(cellOf(pos)).id()); }

    public Group group(long id) {
        Group known = groups.get(id);
        return known != null ? known : groups.computeIfAbsent(id, this::plan);
    }

    /** All groups that have land within so many blocks. */
    public Collection<Group> groupsNear(BlockPos pos, int reach) {
        Cell from = cellOf(pos.offset(-reach, 0, -reach)), to = cellOf(pos.offset(reach, 0, reach));
        Map<Long, Group> found = new HashMap<>();
        for (int x = from.x; x <= to.x; x++) for (int z = from.z; z <= to.z; z++) found.computeIfAbsent(owner(new Cell(x, z)).id(), this::group);
        return found.values();
    }

    private @Nullable Site cell(Cell cell) { return group(owner(cell).id()).site(cell.id()); }

    private Cell cellOf(BlockPos pos) { return new Cell(Math.floorDiv(pos.getX(), 16 * placement.spacing()), Math.floorDiv(pos.getZ(), 16 * placement.spacing())); }

    /** The high-voltage lines of a group. */
    public Power power(Group group) {
        Power known = powers.get(group.id);
        if (known != null) return known;
        // Lines also keep away from the sites of others
        List<BoundingBox> sites = group.sites.stream().flatMap(site -> groupsNear(site.center, 16 * placement.spacing()).stream()).distinct().flatMap(other -> other.sites.stream()).map(Site::ground).toList();
        return powers.computeIfAbsent(group.id, id -> new Power(this, group, sites));
    }

    /** Whether no pylon and no yard of a power station is in this box or right beside it, at any height. */
    boolean clear(BoundingBox box) {
        BoundingBox around = box.inflatedBy(BESIDE);
        return groupsNear(box.getCenter(), LINES).stream().map(this::power).flatMap(power -> Stream.concat(power.towers().stream().map(Power.Tower::box), power.stations().stream().map(Power.Station::box)))
                .noneMatch(other -> other.intersects(around.minX(), around.minZ(), around.maxX(), around.maxZ()));
    }

    // Planning

    /** The height of the highest water of the sea. */
    int water() { return generator.getSeaLevel() - 1; }


    /** The height of the highest block of ground, which needs no chunk. */
    int height(int x, int z) { return Siting.height(Terrain.of(generator, state), x, z); }

    private RandomSource random(long id, int salt) { return RandomSource.create(seed * 31 + id * 0x9E3779B97F4A7C15L + salt); }

    /** The group that a cell belongs to, by the number of its square. */
    private Cell owner(Cell cell) {
        Cell best = null;
        double least = Double.MAX_VALUE;
        int x = Math.floorDiv(cell.x, ACROSS), z = Math.floorDiv(cell.z, ACROSS);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            Cell group = new Cell(x + dx, z + dz);
            RandomSource random = random(group.id(), GROUP_SALT);
            double mx = ACROSS * (group.x + 0.5 + SHIFT * (2 * random.nextDouble() - 1)), mz = ACROSS * (group.z + 0.5 + SHIFT * (2 * random.nextDouble() - 1));
            double far = Math.hypot(cell.x + 0.5 - mx, cell.z + 0.5 - mz);
            if (far >= least) continue;
            least = far;
            best = group;
        }
        return best;
    }

    private Group plan(long id) {
        Cell group = new Cell(ChunkPos.getX(id), ChunkPos.getZ(id));
        List<Cell> cells = new ArrayList<>();
        for (int x = (group.x - 1) * ACROSS; x < (group.x + 2) * ACROSS; x++) for (int z = (group.z - 1) * ACROSS; z < (group.z + 2) * ACROSS; z++) if (owner(new Cell(x, z)).equals(group)) cells.add(new Cell(x, z));
        RandomSource random = random(id, CHOICE_SALT);
        long own = random.nextLong();
        Choice choice = new Choice(id, Plan.shuffled(cells, random), random);
        choice.put(PLANT);
        if (random.nextInt(100) < SECOND) choice.put(PLANT);
        for (String head : Plan.shuffled(HEADS, random)) if (choice.put(head)) break;
        choice.fill();
        List<Site> sites = choice.sites.values().stream().sorted(Comparator.comparingLong(Site::id)).toList();
        Site head = sites.stream().max(Comparator.comparingInt((Site site) -> HEADS.contains(site.kind) ? 1 : 0).thenComparingInt(Site::strength).thenComparingInt(site -> site.kind.equals(PLANT) ? 0 : 1).thenComparingLong(Site::id)).orElse(null);
        return new Group(id, own, sites, head);
    }

    /** What stands in each cell of one group, while it is decided. */
    private final class Choice {
        private final long group;
        private final List<Cell> cells;
        private final RandomSource random;
        private final Map<Cell, Site> sites = new HashMap<>();
        private final Map<Cell, IntBinaryOperator> grounds = new HashMap<>();

        Choice(long group, List<Cell> cells, RandomSource random) {
            this.group = group;
            this.cells = cells;
            this.random = random;
        }

        /** Puts one of a kind on the first ground that is free and fits. Two of them stay apart if they can. */
        boolean put(String name) {
            Kind kind = kinds.stream().filter(each -> each.planned.kind().equals(name)).findFirst().orElse(null);
            if (kind == null) return false;
            Map<Boolean, List<Cell>> free = cells.stream().filter(cell -> !sites.containsKey(cell)).collect(Collectors.partitioningBy(cell -> sites.entrySet().stream().noneMatch(other -> other.getValue().kind.equals(name) && Math.max(Math.abs(other.getKey().x - cell.x), Math.abs(other.getKey().z - cell.z)) < 2)));
            return Stream.concat(free.get(true).stream(), free.get(false).stream()).anyMatch(cell -> put(kind, cell));
        }

        private boolean put(Kind kind, Cell cell) {
            Site site = at(kind, cell, group, grounds);
            if (site != null) sites.put(cell, site);
            return site != null;
        }

        /** Every other cell gets something by its weight, or nothing if nothing fits. */
        void fill() {
            for (Cell cell : cells) {
                if (sites.containsKey(cell)) continue;
                List<Kind> left = new ArrayList<>(kinds.stream().filter(kind -> !kind.planned.kind().equals(PLANT)).toList());
                while (!left.isEmpty()) {
                    int ticket = random.nextInt(left.stream().mapToInt(Kind::weight).sum());
                    Kind chosen = null;
                    for (Kind kind : left) if (chosen == null && (ticket -= kind.weight) < 0) chosen = kind;
                    if (put(chosen, cell)) break;
                    left.remove(chosen);
                }
            }
        }
    }

    /** Where something of a kind would stand in a cell, or null if it does not fit there. */
    private @Nullable Site at(Kind kind, Cell cell, long group, Map<Cell, IntBinaryOperator> grounds) {
        ChunkPos chunk = placement.getPotentialStructureChunk(seed, cell.x * placement.spacing(), cell.z * placement.spacing());
        Structure.GenerationContext context = new Structure.GenerationContext(registries, generator, biomes, state, templates, seed, chunk, heights, kind.structure.biomes()::contains);
        Optional<Planned.Found> found = kind.planned.find(context, grounds.computeIfAbsent(cell, each -> Siting.ground(context)));
        if (found.isEmpty()) return null;
        BlockPos center = center(found.get());
        Holder<net.minecraft.world.level.biome.Biome> biome = biomes.getNoiseBiome(QuartPos.fromBlock(center.getX()), QuartPos.fromBlock(center.getY()), QuartPos.fromBlock(center.getZ()), state.sampler());
        if (!kind.structure.biomes().contains(biome)) return null;
        return new Site(cell.id(), group, kind.planned.kind(), kind.planned.strength(found.get()), chunk, center, found.get().site().box(), found.get());
    }

    static BlockPos center(Planned.Found found) { return found.site().box().getCenter().atY(found.site().origin().getY()); }

    /** Which pieces a place has. */
    Plan plan(Site site) { return kinds.stream().filter(kind -> kind.planned.kind().equals(site.kind)).findFirst().orElseThrow().planned.plan(site.found); }

    /** What a structure builds at a chunk: what the plan says, or what fits where the plan does not reach. */
    static Optional<Structure.GenerationStub> stub(Planned planned, Structure.GenerationContext context) {
        Atlas atlas = of(context);
        boolean decides = atlas != null && atlas.decides(context.chunkPos());
        Site site = decides ? atlas.starts(context.chunkPos()) : null;
        if (decides && (site == null || !site.kind.equals(planned.kind()))) return Optional.empty();
        Optional<Planned.Found> found = decides ? Optional.of(site.found) : planned.find(context, Siting.ground(context));
        return found.map(each -> new Structure.GenerationStub(center(each), builder -> Warehouse.pieces(each.site().box(), each.site().origin(), each.site().quarters(), planned.plan(each), RandomSource.create(each.seed() + 1), site == null ? NOWHERE : site.id).forEach(builder::addPiece)));
    }
}
