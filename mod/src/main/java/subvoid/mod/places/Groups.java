package subvoid.mod.places;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import org.jetbrains.annotations.Nullable;
import subvoid.sim.faction.Formation;
import subvoid.sim.faction.Garrison;
import subvoid.sim.faction.Names;
import subvoid.sim.faction.Traffic;

/** Gives the places of the {@link Atlas} their names and their people. Like the atlas it can be asked from any thread, about land that nobody has seen. */
public final class Groups {
    private static final Map<ServerLevel, Groups> ALL = new ConcurrentHashMap<>();

    /**
     * Who a site belongs to.
     *
     * @param group its id in the atlas
     * @param traffic everything that the group writes
     */
    public record Place(long group, Traffic traffic, Garrison site) {}

    /** What is written on a map next to a place. @param group such as Ares-Delta79 */
    public record Label(String name, String group, String area) {}

    private final @Nullable Atlas atlas;
    private final Names names;
    private final Function<BlockPos, Holder<Biome>> biomes;
    private final Map<Long, Traffic> traffic = new ConcurrentHashMap<>();

    /** Places that are not in the atlas. Only tests have those, because they run in a flat world. */
    final Map<Long, Place> others = new ConcurrentHashMap<>();

    Groups(@Nullable Atlas atlas, long seed, Function<BlockPos, Holder<Biome>> biomes) {
        this.atlas = atlas;
        names = new Names(seed);
        this.biomes = biomes;
    }

    public static Groups of(ServerLevel level) {
        Groups known = ALL.get(level);
        return known != null ? known : ALL.computeIfAbsent(level, each -> {
            var chunks = each.getChunkSource();
            return new Groups(Atlas.of(each), each.getSeed(), pos -> chunks.getGenerator().getBiomeSource().getNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(pos.getY()), QuartPos.fromBlock(pos.getZ()), chunks.randomState().sampler()));
        });
    }

    static void forget() { ALL.clear(); }

    /** The name of the land at a block, such as Delta79-Des. */
    public static String area(ServerLevel level, int x, int z) {
        Groups groups = of(level);
        return groups.area(new BlockPos(x, groups.atlas == null ? level.getChunkSource().getGenerator().getSeaLevel() : groups.atlas.height(x, z), z));
    }

    /** What to write next to the place whose structure starts in this chunk, or null if none does. */
    public static @Nullable Label label(ServerLevel level, ChunkPos chunk) {
        Groups groups = of(level);
        Atlas.Site site = groups.atlas == null ? null : groups.atlas.starts(chunk);
        Place place = site == null ? null : groups.place(site);
        return place == null ? null : new Label(place.site.title(), place.traffic.group().name(), place.site.area());
    }

    /** The site with an id of the atlas, or null if there is none. */
    public @Nullable Place place(long id) {
        Atlas.Site site = atlas == null ? null : atlas.site(id);
        return site == null ? others.get(id) : place(site);
    }

    /** The middle of a site, on the height of its floor. @param other the answer for a site that is on no map */
    BlockPos center(long id, BlockPos other) {
        Atlas.Site site = atlas == null ? null : atlas.site(id);
        return site == null ? other : site.center();
    }

    /** The place whose ground is at most this far from here, or null. */
    public @Nullable Place at(BlockPos pos, int margin) {
        Atlas.Site site = atlas == null ? null : atlas.siteAt(pos, margin);
        return site == null ? null : place(site);
    }

    /** Who a building belongs to. One that stands outside the atlas gets a group that is made up. */
    Home home(long id, long seed, String kind, long now) {
        Place place = place(id);
        return place == null ? Home.alone(seed, kind) : new Home(place.traffic, place.site, now);
    }

    private Place place(Atlas.Site site) {
        Traffic all = traffic(atlas.group(site.group()));
        return new Place(site.group(), all, all.group().site(site.id()));
    }

    private Traffic traffic(Atlas.Group group) {
        Traffic known = traffic.get(group.id());
        return known != null ? known : traffic.computeIfAbsent(group.id(), id -> new Traffic(formation(group)));
    }

    private Formation formation(Atlas.Group group) {
        List<Formation.Post> posts = group.sites().stream().map(site -> new Formation.Post(site.id(), site.kind(), area(site.center()), names.sector(site.center().getX(), site.center().getZ()).name(), site.strength(), site.equals(group.head()))).toList();
        return Formation.of(group.seed(), posts);
    }

    private String area(BlockPos pos) {
        return names.area(pos.getX(), pos.getZ(), biomes.apply(pos).unwrapKey().map(key -> key.location().getPath()).orElse("land"));
    }
}
