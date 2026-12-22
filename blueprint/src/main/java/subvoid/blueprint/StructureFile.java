package subvoid.blueprint;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import subvoid.api.BlockKey;
import subvoid.api.PortKey;

/**
 * Writes a site as a Minecraft structure. Wires, welds and markers go in an extra section called {@code subvoid}, which the mod reads
 * and Minecraft ignores.
 */
public final class StructureFile {
    /** Version of the extra section. */
    public static final int FORMAT = 1;

    private static final String MACHINE = "subvoid:machine";

    private StructureFile() {}

    /** Refuses a site that has errors, because the game would build something else. */
    public static void write(Site site, Catalog catalog, OutputStream out) throws IOException {
        List<SiteCheck.Issue> errors = SiteCheck.check(site, catalog).stream().filter(SiteCheck.Issue::error).toList();
        if (!errors.isEmpty()) throw new IllegalArgumentException("Fix this first: " + errors.getFirst().message()
                + (errors.size() > 1 ? " (and " + (errors.size() - 1) + " more)" : ""));

        Map<BlockRef, Integer> palette = new LinkedHashMap<>();
        List<Object> blocks = new ArrayList<>();
        Area.of(site.size()).each(at -> {
            BlockRef ref = site.get(at);
            if (ref == null) return;
            Integer state = palette.get(ref);
            if (state == null) palette.put(ref, state = palette.size());
            Map<String, Object> block = ordered("pos", list(at), "state", state);
            // Settings go where Minecraft keeps what is special about one block.
            if (!site.settings(at).isEmpty()) block.put("nbt", ordered("id", MACHINE, "settings", site.settings(at)));
            blocks.add(block);
        });
        List<Object> states = new ArrayList<>();
        for (BlockRef ref : palette.keySet()) states.add(ref.properties().isEmpty() ? Map.of("Name", ref.id()) : ordered("Name", ref.id(), "Properties", ref.properties()));

        List<Object> wires = new ArrayList<>(), markers = new ArrayList<>();
        for (SiteWire wire : site.wires()) {
            Catalog.WireType type = catalog.wire(wire.type());
            wires.add(ordered("id", id(wire), "type", type.id(), "bus", type.bus().name(), "a", port(wire.a()), "b", port(wire.b()), "capacity", type.capacity(),
                    "corners", wire.path().stream().map(SiteFile::ints).toList()));
        }
        for (Marker m : site.markers().values()) markers.add(ordered("kind", m.kind().name().toLowerCase(Locale.ROOT), "name", m.name(), "at", SiteFile.ints(m.at())));

        Nbt.write(ordered("DataVersion", catalog.dataVersion, "size", list(site.size()), "palette", states, "blocks", blocks, "entities", List.of(),
                "subvoid", ordered("format", FORMAT, "wires", wires, "welds", site.welds().stream().map(SiteFile::ints).toList(), "markers", markers)), out);
    }

    /** Only has to differ between wires of one site. The game gives every wire it places a new id. */
    private static int[] id(SiteWire wire) {
        UUID id = UUID.nameUUIDFromBytes((wire.a() + " " + wire.b()).getBytes(StandardCharsets.UTF_8));
        long high = id.getMostSignificantBits(), low = id.getLeastSignificantBits();
        return new int[] {(int) (high >> 32), (int) high, (int) (low >> 32), (int) low};
    }

    private static Map<String, Object> port(PortKey key) { return ordered("block", SiteFile.ints(key.block()), "port", key.port()); }

    private static List<Integer> list(BlockKey at) { return List.of(at.x(), at.y(), at.z()); }

    /** Keeps the order, so the same site always gives the same file. */
    private static Map<String, Object> ordered(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }
}
