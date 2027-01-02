package subvoid.blueprint;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import java.io.IOException;
import java.io.Reader;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import subvoid.api.Bus;
import subvoid.api.Join;
import subvoid.api.MaterialProfile;
import subvoid.api.Port;

/** Every block the mod has, read from the file that the mod exports. */
public final class Catalog {
    public static final int FORMAT = 3;

    /** Part of a block's shape, from 0 to 1 along each edge. */
    public record Box(double x0, double y0, double z0, double x1, double y1, double z1) {
        boolean contains(double x, double y, double z) { return x >= x0 && x < x1 && y >= y0 && y < y1 && z >= z0 && z < z1; }
    }

    public record State(BlockRef ref, int light, List<Box> shape, List<Port> ports, List<Join> joins) {
        public boolean solid(double x, double y, double z) { return shape.stream().anyMatch(box -> box.contains(x, y, z)); }

        /** Whether it fills its whole block. */
        public boolean full() { return shape.size() == 1 && shape.getFirst().equals(new Box(0, 0, 0, 1, 1, 1)); }

        public Port port(String name) { return ports.stream().filter(p -> p.name().equals(name)).findFirst().orElse(null); }
    }

    /**
     * @param choices every value each property can have
     * @param settings what can be chosen for one machine, where {@code /} stands for the name of any file
     */
    public record BlockType(String id, MaterialProfile material, State usual, Map<BlockRef, State> states, Map<String, List<String>> choices, List<String> settings) {
        /** Whether it has a setting with this name. */
        public boolean takes(String setting) { return settings.contains(setting) || setting.length() > 1 && setting.startsWith("/") && settings.contains("/"); }

        /** Whether a person can get through it in at least one state, like a door. */
        boolean passable() { return states.values().stream().anyMatch(state -> !state.solid(0.5, 0.5, 0.5)); }
    }

    public record WireType(String id, Bus bus, long capacity) {}

    /** The only blocks that are not from the mod, apart from air. Earth stands for whatever the land is made of where the world puts a building. */
    public static final String WATER = "minecraft:water", EARTH = "minecraft:dirt";
    private static final State AIR = new State(BlockRef.AIR, 0, List.of(), List.of(), List.of());

    /** Minecraft's number for the version the blocks came from. Structure files must carry it. */
    public final int dataVersion;
    private final Map<String, BlockType> blocks = new LinkedHashMap<>();
    private final Map<String, WireType> wires = new LinkedHashMap<>();

    private record JsonState(Map<String, String> properties, @SerializedName("default") boolean usual, int light, double[][] shape,
            List<Port> ports, List<Join> joins) {}

    private record JsonBlock(String id, MaterialProfile material, List<String> settings, List<JsonState> states) {}

    private record Json(int format, int dataVersion, List<WireType> wires, List<JsonBlock> blocks) {}

    public Catalog(Reader reader) throws IOException {
        Json json = new Gson().fromJson(reader, Json.class);
        if (json == null || json.format != FORMAT) throw new IOException("This block catalog is from another version. Run ./gradlew :mod:runGameTest to write it again.");
        dataVersion = json.dataVersion;
        for (WireType wire : json.wires) wires.put(wire.id, wire);
        for (JsonBlock block : json.blocks) {
            Map<BlockRef, State> states = new LinkedHashMap<>();
            Map<String, List<String>> choices = new TreeMap<>();
            State usual = null;
            for (JsonState s : block.states) {
                BlockRef ref = new BlockRef(block.id, s.properties);
                List<Box> shape = java.util.Arrays.stream(s.shape).map(b -> new Box(b[0], b[1], b[2], b[3], b[4], b[5])).toList();
                State state = new State(ref, s.light, shape, s.ports == null ? List.of() : List.copyOf(s.ports), s.joins == null ? List.of() : List.copyOf(s.joins));
                states.put(ref, state);
                if (s.usual) usual = state;
                s.properties.forEach((name, value) -> {
                    List<String> values = choices.computeIfAbsent(name, n -> new java.util.ArrayList<>());
                    if (!values.contains(value)) values.add(value);
                });
            }
            blocks.put(block.id, new BlockType(block.id, block.material, usual, states, choices, block.settings == null ? List.of() : List.copyOf(block.settings)));
        }
    }

    public Collection<BlockType> blocks() { return blocks.values(); }

    public Collection<WireType> wires() { return wires.values(); }

    public BlockType type(String id) { return blocks.get(id); }

    public WireType wire(String id) { return wires.get(id); }

    /** The first wire that suits a bus, or null. */
    public WireType wire(Bus bus) { return wires.values().stream().filter(w -> w.bus == bus).findFirst().orElse(null); }

    /** What is known about a block, or null if the mod has no such block or state. */
    public State state(BlockRef ref) {
        if (ref.air()) return AIR;
        BlockType type = blocks.get(ref.id());
        return type == null ? null : type.states.get(ref);
    }

    /** A block from a file that may be older than one of its properties. It gets the usual value of those. What nobody knows stays as it is. */
    BlockRef renew(BlockRef ref) {
        BlockType type = blocks.get(ref.id());
        return type == null || type.states.containsKey(ref) || !ref.properties().entrySet().stream().allMatch(p -> type.choices.getOrDefault(p.getKey(), List.of()).contains(p.getValue())) ? ref : complete(ref);
    }

    /** Fills in the properties that were left out. */
    public BlockRef complete(BlockRef ref) {
        if (ref.air()) return BlockRef.AIR;
        BlockType type = blocks.get(ref.id());
        if (type == null) throw new IllegalArgumentException("There is no block called " + ref.id());
        BlockRef full = type.usual.ref;
        for (Map.Entry<String, String> property : ref.properties().entrySet()) {
            List<String> values = type.choices.get(property.getKey());
            if (values == null || !values.contains(property.getValue())) throw new IllegalArgumentException(
                    ref.id() + " cannot have " + property.getKey() + "=" + property.getValue() + (values == null ? "" : ". Choices: " + String.join(", ", values)));
            full = full.with(property.getKey(), property.getValue());
        }
        return full;
    }
}
