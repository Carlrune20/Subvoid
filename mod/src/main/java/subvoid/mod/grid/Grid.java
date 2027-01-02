package subvoid.mod.grid;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.content.Transformer;
import subvoid.mod.places.Atlas;
import subvoid.mod.places.Power;

/**
 * Which places get power over the high-voltage cables of a world. What the world was made with follows from the {@link Atlas}, so only what people changed is saved.
 *
 * <p>Sites and power plants that nobody is close to count with what they usually use and make. Once a plant has been loaded for a while, only what its transformers really
 * send out counts, and if that is nothing, the plant is down until someone gets it going again.
 */
public final class Grid extends SavedData {
    private static final String NAME = "subvoid_grid", PLANT = "plant";
    /** Milliwatts that a power plant makes and that any other site uses when nobody is there. */
    private static final long MAKES = 70_000_000, USES = 2_000_000;
    /** Ticks between two times that it shares, ticks that a plant may take to start, and the least that a working plant sends out. */
    private static final int PAUSE = 20, START = 2400;
    private static final double WORKS = 4_000_000;
    /** Blocks around the ground of a site where a transformer is still on its underground cable. */
    private static final int AROUND = 8;
    private static final int LINE_REACH = 700;

    /** For the threads that make the world. */
    private static final Map<ServerLevel, Grid> ALL = new ConcurrentHashMap<>();

    private ServerLevel level;
    /** Another plan than that of its world, for tests. */
    private @Nullable Atlas plan;
    /** Cables of the world that are gone, and those that people hung. */
    private final Set<Line> gone = ConcurrentHashMap.newKeySet(), hung = new HashSet<>();
    /** Transformers beside sites that are gone, and power plants that do not work. */
    private final Set<BlockPos> lost = new HashSet<>();
    private final Set<Long> down = new HashSet<>();

    private final Map<BlockPos, Transformer> loaded = new HashMap<>();
    private final Map<Long, Power> powers = new HashMap<>();
    /** The sites behind the yards that are known, by their clamps and by their transformer. */
    private final Map<BlockPos, Long> yards = new HashMap<>(), transformers = new HashMap<>();
    private Map<Object, Net> nets = new HashMap<>();
    private Map<Object, Boolean> before = Map.of();
    private boolean known;

    /** Everything that is connected. */
    private static final class Net {
        final Set<Long> sites = new LinkedHashSet<>();
        final Set<Transformer> transformers = new LinkedHashSet<>();
        boolean live;
    }

    private Grid() {}

    public static Grid of(ServerLevel level) {
        Grid grid = level.getDataStorage().computeIfAbsent(new Factory<>(Grid::new, Grid::load), NAME);
        grid.level = level;
        ALL.put(level, grid);
        return grid;
    }

    /** Whether a cable that belongs there has been cut. For any thread. */
    public static boolean missing(ServerLevel level, Line line) {
        Grid grid = ALL.get(level);
        return grid != null && grid.gone.contains(line);
    }

    // What people change

    public void hung(Line line) {
        if (!gone.remove(line)) hung.add(line);
        changed();
    }

    public void cut(Line line) {
        if (!hung.remove(line)) gone.add(line);
        changed();
    }

    private void changed() {
        setDirty();
        forget();
    }

    /** Looks at everything again, and remembers who had power. */
    private void forget() {
        if (nets.isEmpty()) return;
        before = new HashMap<>();
        nets.forEach((key, net) -> before.put(key, net.live));
        nets = new HashMap<>();
    }

    public void join(Transformer transformer) {
        loaded.put(transformer.getBlockPos(), transformer);
        if (lost.remove(transformer.getBlockPos())) setDirty();
        forget();
    }

    public void leave(Transformer transformer) {
        if (!loaded.remove(transformer.getBlockPos(), transformer)) return;
        judge(transformer);
        forget();
    }

    /** Someone broke it. */
    public void broken(Transformer transformer) {
        BlockPos at = transformer.getBlockPos();
        if (planned(at)) lost.add(at);
        else {
            Atlas.Site site = siteOf(at);
            if (site != null && site.kind().equals(PLANT) && loaded.values().stream().noneMatch(other -> other != transformer && generator(other, site.id()))) down.add(site.id());
        }
        loaded.remove(at, transformer);
        changed();
    }

    /** Whether a power plant gives nothing until someone starts it again. */
    public void down(long plant, boolean off) {
        if (off ? down.add(plant) : down.remove(plant)) changed();
    }

    /** Before the land of a power plant goes away, this decides whether it works from now on. */
    private void judge(Transformer transformer) {
        Atlas.Site site = siteOf(transformer.getBlockPos());
        if (site == null || !site.kind().equals(PLANT) || !generator(transformer, site.id()) || transformer.age() < START) return;
        boolean works = works(transformer) || loaded.values().stream().anyMatch(other -> generator(other, site.id()) && works(other));
        down(site.id(), !works);
    }

    private static boolean works(Transformer transformer) { return transformer.usual() > WORKS || transformer.stored() > Transformer.HOLDS / 2; }

    // What the world was made with

    private @Nullable Atlas atlas() { return plan != null ? plan : Atlas.of(level); }

    /** Tests run in a world without sites. They can give it the plan of another one, and take it away again with null. */
    public void plan(@Nullable Atlas other) {
        plan = other;
        powers.clear();
        yards.clear();
        transformers.clear();
        gone.clear();
        down.clear();
        nets.clear();
        before = Map.of();
    }

    /** Whether the world has put a transformer there that joins a site. */
    public boolean planned(BlockPos at) {
        Atlas atlas = atlas();
        if (atlas == null) return false;
        ensure(atlas, at);
        return transformers.containsKey(at);
    }

    private void ensure(Atlas atlas, BlockPos at) { for (Atlas.Group group : atlas.groupsNear(at, LINE_REACH)) ensure(atlas, group); }

    private Power ensure(Atlas atlas, Atlas.Group group) {
        return powers.computeIfAbsent(group.id(), id -> {
            Power power = atlas.power(group);
            for (Power.Station station : power.stations()) {
                transformers.put(station.transformer(), station.site());
                for (BlockPos clamp : station.yard().bushings()) yards.put(station.at().offset(clamp), station.site());
            }
            return power;
        });
    }

    private Atlas.@Nullable Site siteOf(BlockPos at) {
        Atlas atlas = atlas();
        if (atlas == null) return null;
        Long site = planned(at) ? transformers.get(at) : null;
        return site != null ? atlas.site(site) : atlas.siteAt(at, AROUND);
    }

    /** Whether a transformer is where a power plant makes its power, and not in the yard beside it. */
    private boolean generator(Transformer transformer, long site) {
        Atlas.Site at = transformers.containsKey(transformer.getBlockPos()) ? null : siteOf(transformer.getBlockPos());
        return at != null && at.id() == site;
    }

    // Who is connected

    /** Whether the site at this block gets power from outside. True for whatever the grid does not know, or null if nothing stands here. */
    public @Nullable Boolean feeds(BlockPos at) {
        Atlas atlas = atlas();
        Atlas.Site site = atlas == null ? null : atlas.siteAt(at, AROUND);
        if (site == null) return null;
        return ensure(atlas, atlas.group(site.group())).station(site.id()) == null || net(site.id()).live;
    }

    public boolean live(Transformer transformer) { return net(transformer).live; }

    private Net net(Object start) {
        Net there = nets.get(start);
        if (there != null) return there;
        Net net = new Net();
        Atlas atlas = atlas();
        if (!known && atlas != null) for (Line line : hung) for (BlockPos end : List.of(line.a(), line.b())) ensure(atlas, end);
        known = true;
        Map<BlockPos, List<Transformer>> clamps = new HashMap<>();
        for (Transformer transformer : loaded.values()) for (BlockPos clamp : transformer.clamps()) clamps.computeIfAbsent(clamp, at -> new ArrayList<>()).add(transformer);
        Map<BlockPos, List<Line>> extra = new HashMap<>();
        for (Line line : hung) for (BlockPos end : List.of(line.a(), line.b())) extra.computeIfAbsent(end, at -> new ArrayList<>()).add(line);
        ArrayDeque<Object> open = new ArrayDeque<>(List.of(start));
        Set<Object> seen = new HashSet<>(open);
        while (!open.isEmpty()) {
            List<Object> next = new ArrayList<>();
            switch (open.poll()) {
                case Transformer transformer -> {
                    net.transformers.add(transformer);
                    nets.put(transformer, net);
                    next.addAll(transformer.clamps());
                    Atlas.Site site = siteOf(transformer.getBlockPos());
                    if (site != null) next.add(site.id());
                }
                case Long id -> {
                    net.sites.add(id);
                    nets.put(id, net);
                    Atlas.Site site = atlas.site(id);
                    Power.Station station = ensure(atlas, atlas.group(site.group())).station(id);
                    if (station != null && !lost.contains(station.transformer())) yards.forEach((clamp, other) -> { if (other.equals(id)) next.add(clamp); });
                    for (Transformer transformer : loaded.values()) if (id.equals(siteId(transformer))) next.add(transformer);
                }
                case BlockPos clamp -> {
                    for (Power power : powers.values()) for (Line line : power.at(clamp)) if (!line.bare() && !gone.contains(line)) next.add(line.other(clamp));
                    for (Line line : extra.getOrDefault(clamp, List.of())) next.add(line.other(clamp));
                    next.addAll(clamps.getOrDefault(clamp, List.of()));
                    Long site = yards.get(clamp);
                    if (site != null && !lost.contains(ensure(atlas, atlas.group(atlas.site(site).group())).station(site).transformer())) next.add(site);
                }
                default -> throw new IllegalStateException();
            }
            for (Object each : next) if (seen.add(each)) open.add(each);
        }
        boolean was = before.getOrDefault(start, true);
        net.live = was;
        share(net, 0);
        return net;
    }

    private @Nullable Long siteId(Transformer transformer) {
        Atlas.Site site = siteOf(transformer.getBlockPos());
        return site == null ? null : site.id();
    }

    /** What its power plants make and its sites use, when nobody is there, in milliwatts. */
    private long rest(Net net) {
        long rest = 0;
        for (long id : net.sites) {
            if (!atlas().site(id).kind().equals(PLANT)) rest -= USES;
            else if (!down.contains(id) && net.transformers.stream().noneMatch(transformer -> generator(transformer, id) && transformer.age() >= START)) rest += MAKES;
        }
        return rest;
    }

    /** Spreads what its transformers hold, and decides whether it has power. */
    private void share(Net net, int ticks) {
        long rest = rest(net), all = Math.multiplyExact((long) net.transformers.size(), Transformer.HOLDS);
        if (all == 0) {
            net.live = rest >= 0 && net.sites.stream().anyMatch(id -> atlas().site(id).kind().equals(PLANT) && !down.contains(id));
            return;
        }
        long held = Math.clamp(net.transformers.stream().mapToLong(Transformer::stored).sum() + rest * ticks, 0, all);
        // One that ran dry waits until there is enough for a while
        net.live = held > (net.live ? 0 : all / 20);
        long each = held / net.transformers.size();
        for (Transformer transformer : net.transformers) transformer.stored(each);
    }

    @SubscribeEvent
    static void onTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % PAUSE != 0) return;
        Grid grid = ALL.get(level);
        if (grid == null) return;
        for (Transformer transformer : List.copyOf(grid.loaded.values())) {
            grid.net(transformer);
            if (transformer.age() >= START && transformer.age() < START + PAUSE || transformer.age() > START && transformer.age() % 200 < PAUSE) grid.judge(transformer);
        }
        for (Net net : new HashSet<>(grid.nets.values())) grid.share(net, PAUSE);
    }

    @SubscribeEvent
    static void onLoad(LevelEvent.Load event) { if (event.getLevel() instanceof ServerLevel level) of(level); }

    @SubscribeEvent
    static void onUnload(LevelEvent.Unload event) { if (event.getLevel() instanceof ServerLevel level) ALL.remove(level); }

    // Saving

    private static Grid load(CompoundTag tag, HolderLookup.Provider registries) {
        Grid grid = new Grid();
        grid.gone.addAll(Line.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("gone")).result().orElse(List.of()));
        grid.hung.addAll(Line.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("hung")).result().orElse(List.of()));
        for (long at : tag.getLongArray("lost")) grid.lost.add(BlockPos.of(at));
        for (long id : tag.getLongArray("down")) grid.down.add(id);
        return grid;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("gone", Line.CODEC.listOf().encodeStart(NbtOps.INSTANCE, List.copyOf(gone)).getOrThrow());
        tag.put("hung", Line.CODEC.listOf().encodeStart(NbtOps.INSTANCE, List.copyOf(hung)).getOrThrow());
        tag.putLongArray("lost", lost.stream().mapToLong(BlockPos::asLong).toArray());
        tag.putLongArray("down", down.stream().mapToLong(Long::longValue).toArray());
        return tag;
    }
}
