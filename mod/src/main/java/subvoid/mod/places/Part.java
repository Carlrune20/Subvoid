package subvoid.mod.places;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Wire;
import subvoid.blueprint.Area;
import subvoid.blueprint.StructureFile;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Building;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Lights;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.wiring.WireStorage;
import subvoid.mod.wiring.Welds;

/**
 * One piece of a building, made in the block editor and exported to {@code data/subvoid/sites}. All positions count from its lowest corner, before it turns.
 *
 * @param links the machines that get wires from other pieces, by what the wires carry
 * @param gaps blocks in the walls that those wires go through, named after the side
 */
record Part(BlockKey size, List<Placed> blocks, Map<BlockKey, BlockState> states, List<Wire> wires, List<Area> welds, List<Mark> loot, List<Mark> spawns, Map<String, BlockKey> links, List<Mark> gaps) {
    /** @param settings what was chosen for the machine here, or null */
    record Placed(BlockKey at, BlockState state, @Nullable CompoundTag settings) {}

    /** @param name without the number at its end */
    record Mark(String name, BlockKey at) {}

    /** What the wires between pieces carry. */
    static final String POWER = "power", DATA = "data";
    /** The router that leads to the level below. Its first port gets the wire. */
    static final String BELOW = "below";
    private static final Set<String> WIRES = Set.of(POWER, DATA, BELOW);

    /** World generation runs on many threads. */
    private static final Map<String, Part> LOADED = new ConcurrentHashMap<>();

    private static final Map<String, Integer> WATTS = new ConcurrentHashMap<>();
    private static final int COMPUTER = 75;

    static Part get(String name) { return Passage.is(name) ? Passage.get(name) : Bore.is(name) ? Bore.get(name) : LOADED.computeIfAbsent(name, Part::load); }

    /** How much power a piece takes from others on such a level. What has batteries of its own does not count. */
    static int watts(String name, Level.Design design) {
        return WATTS.computeIfAbsent(name + " " + design.bright(), each -> {
            Part part = get(name);
            Set<BlockKey> fed = part.fed();
            return part.blocks.stream().filter(block -> fed.contains(block.at)).mapToInt(block -> watts(block, design)).sum();
        });
    }

    /** If one can look into it from outside. */
    boolean windows() { return states.values().stream().anyMatch(state -> state.is(Building.OFFICE_WINDOW)); }

    /** Everything that power wires lead to from the link to other pieces. */
    private Set<BlockKey> fed() {
        Set<BlockKey> fed = new HashSet<>();
        Deque<BlockKey> next = new ArrayDeque<>();
        if (links.containsKey(POWER)) next.add(links.get(POWER));
        while (!next.isEmpty()) {
            BlockKey at = next.remove();
            if (!fed.add(at)) continue;
            for (Wire wire : wires) {
                if (wire.bus() != Bus.POWER) continue;
                if (wire.a().block().equals(at)) next.add(wire.b().block());
                if (wire.b().block().equals(at)) next.add(wire.a().block());
            }
        }
        return fed;
    }

    private static int watts(Placed block, Level.Design design) {
        if (!(block.state.getBlock() instanceof MachineBlock machine) || !(machine.newBlockEntity(BlockPos.ZERO, block.state) instanceof MachineBlockEntity entity)) return 0;
        // A computer takes nothing before it runs
        if (entity instanceof ComputerMachine) return COMPUTER;
        if (!(entity instanceof Lights.Light)) return (int) (entity.power(POWER).demand() / 1000);
        return off(block.settings, design) ? 0 : (int) (entity.power(POWER).demand() * design.light(bright(block.settings)) / 100 / 1000);
    }

    /** How bright a lamp is by its settings, in percent. */
    static int bright(@Nullable CompoundTag settings) { return settings != null && settings.contains(Lights.Light.BRIGHTNESS) ? Integer.parseInt(settings.getString(Lights.Light.BRIGHTNESS)) : 100; }

    /** Whether a lamp is switched off on such a level. */
    static boolean off(@Nullable CompoundTag settings, Level.Design design) { return design.gloomy() && settings != null && settings.contains(Lights.Light.SPARE); }

    static void forget() {
        LOADED.clear();
        WATTS.clear();
        Passage.forget();
        Bore.forget();
    }

    private static Part load(String name) {
        ResourceLocation file = Subvoid.id("sites/" + name + ".nbt");
        try (InputStream in = ServerLifecycleHooks.getCurrentServer().getResourceManager().open(file)) {
            return read(NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap()));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + file, e);
        }
    }

    private static Part read(CompoundTag tag) {
        CompoundTag extra = tag.getCompound(Subvoid.ID);
        if (extra.getInt("format") != StructureFile.FORMAT) throw new IllegalArgumentException("This file was not made by this version of the block editor");
        HolderGetter<Block> known = BuiltInRegistries.BLOCK.asLookup();
        List<BlockState> palette = tag.getList("palette", Tag.TAG_COMPOUND).stream().map(state -> NbtUtils.readBlockState(known, (CompoundTag) state)).toList();
        List<Placed> blocks = new ArrayList<>();
        Map<BlockKey, BlockState> states = new HashMap<>();
        for (Tag each : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag block = (CompoundTag) each;
            BlockKey at = key(block.getList("pos", Tag.TAG_INT));
            BlockState state = palette.get(block.getInt("state"));
            blocks.add(new Placed(at, state, block.contains("nbt") ? block.getCompound("nbt").getCompound("settings") : null));
            states.put(at, state);
        }
        List<Mark> loot = new ArrayList<>(), spawns = new ArrayList<>(), gaps = new ArrayList<>();
        Map<String, BlockKey> links = new HashMap<>();
        for (Tag each : extra.getList("markers", Tag.TAG_COMPOUND)) {
            CompoundTag marker = (CompoundTag) each;
            int[] at = marker.getIntArray("at");
            Mark mark = new Mark(marker.getString("name").replaceFirst("_\\d+$", ""), new BlockKey(at[0], at[1], at[2]));
            switch (marker.getString("kind")) {
                case "loot" -> loot.add(mark);
                case "spawn" -> spawns.add(mark);
                case "link" -> {
                    if (WIRES.contains(mark.name)) links.put(mark.name, mark.at);
                    else gaps.add(mark);
                }
                default -> {}
            }
        }
        return new Part(key(tag.getList("size", Tag.TAG_INT)), List.copyOf(blocks), Map.copyOf(states),
                WireStorage.CODEC.parse(NbtOps.INSTANCE, extra.get("wires")).getOrThrow(IllegalArgumentException::new), Welds.CODEC.parse(NbtOps.INSTANCE, extra.get("welds")).getOrThrow(IllegalArgumentException::new),
                List.copyOf(loot), List.copyOf(spawns), Map.copyOf(links), List.copyOf(gaps));
    }

    private static BlockKey key(ListTag at) { return new BlockKey(at.getInt(0), at.getInt(1), at.getInt(2)); }
}
