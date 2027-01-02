package subvoid.mod.places;

import it.unimi.dsi.fastutil.HashCommon;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.neoforged.neoforge.registries.DeferredBlock;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Chain;
import subvoid.api.Side;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Building;
import subvoid.mod.content.Lights;
import subvoid.mod.content.Locker;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.guard.Guard;
import subvoid.mod.wiring.Welds;
import subvoid.mod.wiring.Wiring;

/** One piece of a building in the world. The game asks for it once for every chunk that it reaches into. */
final class PartPiece extends StructurePiece {
    /** What stands for the color of the walls in the pieces. */
    private static final DeferredBlock<?> WALL = Building.OCHRE_SIDING;
    static final List<DeferredBlock<?>> WALLS = List.of(Building.OCHRE_SIDING, Building.OLIVE_SIDING, Building.SLATE_SIDING, Building.CORRUGATED_STEEL);
    private static final List<DeferredBlock<?>> CRATES = List.of(Building.STORAGE_CRATE, Building.OLIVE_CRATE, Building.RUSTY_CRATE);
    /** How many crates of a hundred are not there, and how many are of another kind than drawn. */
    private static final int GONE = 15, OTHER = 35;
    /** How many of a hundred places for a guard have one, and how many of those under the ground, where there are many more. A leader is always there. */
    private static final int GUARDED = 65, GUARDED_DEEP = 35;
    /** What is in a container if its site does not say. */
    private static final Map<String, String> CONTENTS = Map.ofEntries(Map.entry("ammo_case", "ammo"), Map.entry("medical_case", "medical"), Map.entry("bolted_locker", "locker"), Map.entry("lab_fridge", "food"), Map.entry("weapon_rack", "guns"),
            Map.entry("cage_locker", "armory"), Map.entry("armory_safe", "safe"), Map.entry("steel_storage_crate", "fittings"), Map.entry("rusty_cargo_crate", "machinery"), Map.entry("office_locker", "office"), Map.entry("filing_cabinet", "office"),
            Map.entry("office_desk_drawers", "office"));
    private static final String GOODS = "goods", NOTES = "locker", LEADER = "leader", CHAIN = "chain";

    private final String name;
    /** Where the lowest corner of the piece goes. It turns about this block. */
    private final BlockPos origin;
    private final int quarters, wall;
    /** The same for all pieces of a building. */
    private final long seed;
    private final int strength;
    /** How many levels under the ground it is, or 0. */
    private final int depth;
    /** The second number of all addresses in the building. */
    private final int region;
    /** Its place in the {@link Atlas}, or {@link Atlas#NOWHERE}. */
    private final long site;

    PartPiece(String name, BlockPos origin, int quarters, int wall, long seed, int strength, int depth, int region, long site) {
        super(Places.PART.get(), 0, box(origin, Part.get(name).size(), quarters));
        this.name = name;
        this.origin = origin;
        this.quarters = quarters;
        this.wall = wall;
        this.seed = seed;
        this.strength = strength;
        this.depth = depth;
        this.region = region;
        this.site = site;
    }

    PartPiece(StructurePieceSerializationContext context, CompoundTag tag) {
        super(Places.PART.get(), tag);
        name = tag.getString("part");
        origin = BlockPos.of(tag.getLong("origin"));
        quarters = tag.getInt("quarters");
        wall = Math.floorMod(tag.getInt("wall"), WALLS.size());
        seed = tag.getLong("seed");
        strength = Math.clamp(tag.getInt("strength"), Puzzle.EASIEST, Puzzle.HARDEST);
        depth = tag.getInt("depth");
        region = tag.getInt("region");
        site = tag.contains("site") ? tag.getLong("site") : Atlas.NOWHERE;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putString("part", name);
        tag.putLong("origin", origin.asLong());
        tag.putInt("quarters", quarters);
        tag.putInt("wall", wall);
        tag.putLong("seed", seed);
        tag.putInt("strength", strength);
        tag.putInt("depth", depth);
        tag.putInt("region", region);
        tag.putLong("site", site);
    }

    String part() { return name; }

    /** The id of the place that it belongs to, or {@link Atlas#NOWHERE}. */
    long site() { return site; }

    /** @param now the time of the world, in ticks */
    private Story story(ServerLevel level, long now) { return new Story(seed, strength, Groups.of(level).home(site, seed, name.substring(0, name.indexOf('/')).replace("_deep", ""), now), depth, region); }

    /** Every machine, as it will be. */
    void machines(ServerLevel level, MachineReader reader) {
        Part part = Part.get(name);
        Story story = story(level, level.getDayTime());
        for (Part.Placed block : part.blocks()) if (block.state().getBlock() instanceof MachineBlock) reader.read(world(block.at()), block.state(), block.settings() == null ? new CompoundTag() : story.settings(block.settings()), block.at().equals(part.links().get(Part.BELOW)) ? depth + 1 : depth);
    }

    interface MachineReader {
        /** @param level which level it has its wires from, or which one a router leads to */
        void read(BlockPos pos, BlockState state, CompoundTag settings, int level);
    }

    /** What something of this size fills after it turns about its lowest corner. */
    static BoundingBox box(BlockPos origin, BlockKey size, int quarters) {
        return BoundingBox.fromCorners(origin, Convert.pos(new BlockKey(size.x() - 1, size.y() - 1, size.z() - 1).turned(quarters).plus(Convert.key(origin))));
    }

    BlockPos world(BlockKey at) { return Convert.pos(at.turned(quarters).plus(Convert.key(origin))); }

    /** Different for each block and each building, and the same whenever it is asked for. */
    private long luck(BlockPos pos) { return seed ^ HashCommon.mix(pos.asLong()); }

    @Override
    public void postProcess(WorldGenLevel world, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox reach, ChunkPos chunk, BlockPos middle) {
        Part part = Part.get(name);
        Rotation rotation = Rotation.values()[quarters];
        Story story = story(world.getLevel(), world.dayTime());
        Map<BlockKey, String> notes = notes(part, story);
        Wear wear = Wear.of(name, luck(origin));
        for (Part.Placed block : part.blocks()) {
            BlockPos pos = world(block.at());
            if (!reach.isInside(pos)) continue;
            BlockState state = chosen(part, block, new Random(luck(pos)), wear);
            if (state.is(Blocks.DIRT)) state = Wear.earth(name, world.getBiome(pos), !part.states().containsKey(block.at().next(Side.UP)), new Random(luck(pos)).nextDouble());
            world.setBlock(pos, state.rotate(world, pos, rotation), Block.UPDATE_CLIENTS);
            if (state.hasBlockEntity()) fill(world, pos, part, block, state, story, notes.get(block.at()));
        }
        if (wear != null) wear.grown().forEach((at, state) -> {
            BlockPos pos = world(at);
            // The world only knows the land near this chunk, and the piece can start far away
            if (reach.isInside(pos) && world.getBlockState(pos).canBeReplaced() && !(state.is(Blocks.VINE) && Wear.dry(world.getBiome(pos)))) world.setBlock(pos, state.rotate(world, pos, rotation), Block.UPDATE_CLIENTS);
        });
        Wiring.generate(world, chunk, part.wires().stream().map(wire -> Wiring.moved(wire, new UUID(wire.id().getMostSignificantBits() ^ luck(origin), wire.id().getLeastSignificantBits()), quarters, Convert.key(origin))).toList());
        Welds.generate(world, chunk, part.welds().stream().map(weld -> Welds.moved(weld, quarters, Convert.key(origin))).toList());
        for (Part.Mark spawn : part.spawns()) {
            BlockPos pos = world(spawn.at());
            boolean leader = spawn.name().equals(LEADER);
            if (reach.isInside(pos) && (leader || new Random(luck(pos)).nextInt(100) < (Deep.under(name) ? GUARDED_DEEP : GUARDED))) Guard.post(world, pos, leader, site);
        }
    }

    void outline(Outline.Drawer drawer) {
        if (depth > 0 || name.startsWith(Tunnel.FOLDER + "/")) return;
        Part part = Part.get(name);
        Wear wear = Wear.of(name, luck(origin));
        for (Part.Placed block : part.blocks()) {
            BlockPos pos = world(block.at());
            drawer.block(pos, chosen(part, block, new Random(luck(pos)), wear));
        }
    }

    /** The walls of a building have one color, and no two stacks of crates look the same. */
    private BlockState chosen(Part part, Part.Placed block, Random random, @Nullable Wear wear) {
        BlockState state = wear == null ? block.state() : wear.left(block.at(), block.state());
        if (state.is(WALL)) return like(state, WALLS.get(wall));
        if (CRATES.stream().noneMatch(state::is)) return state;
        BlockState above = part.states().get(new BlockKey(block.at().x(), block.at().y() + 1, block.at().z()));
        boolean free = (above == null || above.isAir()) && part.loot().stream().noneMatch(mark -> mark.at().equals(block.at()));
        if (free && random.nextInt(100) < GONE) return Blocks.AIR.defaultBlockState();
        return random.nextInt(100) < OTHER ? like(state, CRATES.get(random.nextInt(CRATES.size()))) : state;
    }

    private static BlockState like(BlockState state, DeferredBlock<?> other) { return other.get().withPropertiesOf(state); }

    /** Which of the lockers that can have a note about a computer have one. */
    private Map<BlockKey, String> notes(Part part, Story story) {
        Map<BlockKey, String> all = new HashMap<>();
        for (String computer : part.loot().stream().map(Part.Mark::name).filter(name -> name.startsWith(Puzzle.NOTE)).distinct().toList()) {
            List<BlockKey> lockers = new ArrayList<>(part.loot().stream().filter(mark -> mark.name().equals(computer)).map(Part.Mark::at).toList());
            Collections.shuffle(lockers, new Random(luck(origin)));
            List<String> texts = story.puzzle().notes(computer.substring(Puzzle.NOTE.length()));
            for (int i = 0; i < texts.size(); i++) all.merge(lockers.get(i % lockers.size()), texts.get(i), (a, b) -> a + "\n\n" + b);
        }
        return all;
    }

    /** Gives a machine its settings and a container its loot. */
    private void fill(WorldGenLevel level, BlockPos pos, Part part, Part.Placed block, BlockState state, Story story, @Nullable String note) {
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity == null) return;
        CompoundTag tag = new CompoundTag();
        CompoundTag settings = block.settings() == null ? new CompoundTag() : story.settings(block.settings());
        // Where the other end of a chain is
        if (settings.contains(CHAIN)) settings.putString(CHAIN, Chain.write(Chain.parse(settings.getString(CHAIN)).stream().map(plan -> new Chain.Plan(plan.from(), plan.way().turned(quarters), plan.to())).toList()));
        if (note != null) settings.putString(Locker.NOTE, note);
        Level.Design design = CompoundKind.design(name, depth);
        if (design != null && entity instanceof Lights.Light) {
            int own = Part.bright(settings);
            settings.putString(Lights.Light.BRIGHTNESS, String.valueOf(design.light(own)));
            settings.putString(Lights.Light.BULB, String.valueOf(design.bulb(own)));
            if (Part.off(settings, design)) tag.putBoolean(Lights.Light.DISABLED, true);
        }
        if (!settings.isEmpty()) tag.put("settings", settings);
        if (entity instanceof RandomizableContainer container && container.getContainerSize() > 0) {
            String usual = CONTENTS.getOrDefault(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath(), GOODS);
            String loot = part.loot().stream().filter(mark -> mark.at().equals(block.at())).map(mark -> mark.name().startsWith(Puzzle.NOTE) ? NOTES : mark.name()).findFirst().orElse(usual);
            tag.putString(RandomizableContainer.LOOT_TABLE_TAG, ResourceKey.create(Registries.LOOT_TABLE, Subvoid.id("places/" + loot)).location().toString());
            tag.putLong(RandomizableContainer.LOOT_TABLE_SEED_TAG, luck(pos) | 1);
        }
        if (!tag.isEmpty()) entity.loadWithComponents(tag, level.registryAccess());
    }
}
