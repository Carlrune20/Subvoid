package subvoid.blueprint;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import subvoid.api.BlockKey;
import subvoid.api.Cell;
import subvoid.api.PortKey;

/**
 * The project file. Blocks are drawn as text, one floor at a time from the bottom up. In each floor the first line is the
 * north edge and the first letter is the west edge. The palette says what each letter means.
 */
public final class SiteFile {
    private static final int FORMAT = 1;
    private static final char NOTHING = '.', AIR = ' ';
    private static final String LETTERS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789#%&*+-/:;=?@^_|~$!<>()[]{}";
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private record JsonWire(String type, String from, String to, int[][] stops, int[][] path) {}

    private record JsonMarker(String kind, int[] at) {}

    private record Json(int format, int[] size, Map<String, String> palette, List<List<String>> layers, List<JsonWire> wires, Map<String, JsonMarker> markers, Map<String, Map<String, String>> settings, int[][] welds) {}

    private SiteFile() {}

    public static Site read(Path file) throws IOException { return parse(Files.readString(file)); }

    /** Writes a new file and then swaps it in, so a crash cannot leave half a site behind. */
    public static void write(Site site, Path file) throws IOException {
        Path target = file.toAbsolutePath(), draft = target.resolveSibling(target.getFileName() + ".tmp");
        Files.createDirectories(target.getParent());
        Files.writeString(draft, print(site));
        Files.move(draft, target, StandardCopyOption.REPLACE_EXISTING);
    }

    public static Site parse(String text) throws IOException {
        try {
            Json json = GSON.fromJson(text, Json.class);
            if (json == null || json.format != FORMAT) throw new IOException("This is not a site file that this editor can read");
            Site site = new Site(block(json.size));
            Map<String, BlockRef> palette = new HashMap<>();
            json.palette.forEach((letter, block) -> {
                BlockRef ref = BlockRef.parse(block);
                palette.put(letter, ref);
                site.letters.put(ref, letter);
            });
            int width = json.palette.keySet().stream().mapToInt(String::length).max().orElse(1);
            if (json.layers.size() != site.size().y()) throw new IOException("Expected " + site.size().y() + " layers");
            for (int y = 0; y < site.size().y(); y++) {
                List<String> rows = json.layers.get(y);
                if (rows.size() != site.size().z()) throw new IOException("Layer " + y + " should have " + site.size().z() + " rows");
                for (int z = 0; z < rows.size(); z++) {
                    String row = rows.get(z);
                    if (row.length() != site.size().x() * width) throw new IOException("Layer " + y + ", row " + z + " should be " + site.size().x() * width + " letters long");
                    for (int x = 0; x < site.size().x(); x++) {
                        String letter = row.substring(x * width, (x + 1) * width);
                        BlockRef ref = letter.isBlank() ? BlockRef.AIR : palette.get(letter);
                        if (ref == null && letter.charAt(0) != NOTHING) throw new IOException("Layer " + y + ", row " + z + " uses " + letter + ", which is not in the palette");
                        site.put(new BlockKey(x, y, z), ref);
                    }
                }
            }
            List<SiteWire> wires = new ArrayList<>();
            for (JsonWire w : json.wires) {
                if (w.path.length == 0) throw new IOException("A wire has no path");
                wires.add(new SiteWire(w.type, port(w.from), port(w.to), cells(w.stops), cells(w.path)));
            }
            site.wires = List.copyOf(wires);
            Map<String, Marker> markers = new HashMap<>();
            json.markers.forEach((name, m) -> markers.put(name, new Marker(Marker.Kind.valueOf(m.kind.toUpperCase(Locale.ROOT)), name, block(m.at))));
            site.putMarkers(markers);
            Map<BlockKey, Map<String, String>> settings = new HashMap<>();
            if (json.settings != null) json.settings.forEach((at, chosen) -> settings.put(at(at), Collections.unmodifiableMap(new TreeMap<>(chosen))));
            site.settings = Map.copyOf(settings);
            if (json.welds != null) site.welds = Arrays.stream(json.welds).map(g -> Area.between(new BlockKey(g[0], g[1], g[2]), new BlockKey(g[3], g[4], g[5]))).toList();
            return site;
        } catch (JsonParseException | IllegalArgumentException | NullPointerException | ArrayIndexOutOfBoundsException e) {
            throw new IOException("The site file is damaged: " + e.getMessage(), e);
        }
    }

    public static String print(Site site) {
        Set<BlockRef> used = new LinkedHashSet<>();
        Area all = Area.of(site.size());
        all.each(at -> { if (site.get(at) != null) used.add(site.get(at)); });
        used.remove(BlockRef.AIR);
        int width = chooseLetters(site, used);

        StringBuilder out = new StringBuilder("{\n  \"format\": " + FORMAT + ",\n  \"size\": " + GSON.toJson(ints(site.size())) + ",\n  \"palette\": {");
        List<String> lines = new ArrayList<>();
        site.letters.forEach((ref, letter) -> lines.add("\n    " + GSON.toJson(letter) + ": " + GSON.toJson(ref.toString())));
        out.append(String.join(",", lines)).append(lines.isEmpty() ? "" : "\n  ").append("},\n  \"layers\": [");
        for (int y = 0; y < site.size().y(); y++) {
            out.append(y == 0 ? "\n    [" : ",\n    [");
            for (int z = 0; z < site.size().z(); z++) {
                StringBuilder row = new StringBuilder();
                for (int x = 0; x < site.size().x(); x++) {
                    BlockRef ref = site.get(new BlockKey(x, y, z));
                    row.append(ref == null ? String.valueOf(NOTHING).repeat(width) : ref.air() ? String.valueOf(AIR).repeat(width) : site.letters.get(ref));
                }
                out.append(z == 0 ? "\n      " : ",\n      ").append(GSON.toJson(row));
            }
            out.append("\n    ]");
        }
        out.append("\n  ],\n  \"wires\": [");
        lines.clear();
        for (SiteWire w : site.wires()) lines.add("\n    " + GSON.toJson(new JsonWire(w.type(), text(w.a()), text(w.b()), ints(w.stops()), ints(w.path()))));
        out.append(String.join(",", lines)).append(lines.isEmpty() ? "" : "\n  ").append("],\n  \"markers\": {");
        lines.clear();
        site.markers().forEach((name, m) -> lines.add("\n    " + GSON.toJson(name) + ": " + GSON.toJson(new JsonMarker(m.kind().name().toLowerCase(Locale.ROOT), ints(m.at())))));
        return out.append(String.join(",", lines)).append(lines.isEmpty() ? "" : "\n  ").append("}").append(settings(site)).append(welds(site)).append("\n}\n").toString();
    }

    private static String settings(Site site) {
        List<String> lines = new ArrayList<>();
        Area.of(site.size()).each(at -> { if (!site.settings(at).isEmpty()) lines.add("\n    " + GSON.toJson(SiteEditor.text(at)) + ": " + GSON.toJson(site.settings(at))); });
        return lines.isEmpty() ? "" : ",\n  \"settings\": {" + String.join(",", lines) + "\n  }";
    }

    private static String welds(Site site) {
        if (site.welds().isEmpty()) return "";
        return ",\n  \"welds\": [" + String.join(",", site.welds().stream().map(g -> "\n    " + GSON.toJson(ints(g))).toList()) + "\n  ]";
    }

    /** Gives every block a letter, or two each if there are too many. Blocks keep the letters they have. */
    private static int chooseLetters(Site site, Set<BlockRef> used) {
        int width = used.size() > LETTERS.length() ? 2 : 1;
        site.letters.entrySet().removeIf(e -> !used.contains(e.getKey()) || e.getValue().length() != width);
        Set<String> taken = new LinkedHashSet<>(site.letters.values());
        for (BlockRef ref : used) {
            if (site.letters.containsKey(ref)) continue;
            String name = SiteEditor.name(ref);
            String wishes = name + name.toUpperCase(Locale.ROOT) + LETTERS;
            String letter = null;
            for (int i = 0; letter == null; i++) {
                String wish = width == 1 ? wishes.substring(i, i + 1) : "" + LETTERS.charAt(i / LETTERS.length()) + LETTERS.charAt(i % LETTERS.length());
                if (LETTERS.contains(wish.substring(0, 1)) && taken.add(wish)) letter = wish;
            }
            site.letters.put(ref, letter);
        }
        return width;
    }

    private static String text(PortKey key) { return SiteEditor.text(key.block()) + " " + key.port(); }

    private static PortKey port(String text) {
        String[] parts = text.split(" ", 4);
        return new PortKey(new BlockKey(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])), parts[3]);
    }

    private static BlockKey at(String text) {
        String[] parts = text.split(" ", 3);
        return new BlockKey(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
    }

    private static BlockKey block(int[] at) { return new BlockKey(at[0], at[1], at[2]); }

    private static List<Cell> cells(int[][] cells) { return Arrays.stream(cells).map(c -> new Cell(c[0], c[1], c[2])).toList(); }

    static int[] ints(BlockKey at) { return new int[] {at.x(), at.y(), at.z()}; }

    static int[] ints(Area area) { return new int[] {area.min().x(), area.min().y(), area.min().z(), area.max().x(), area.max().y(), area.max().z()}; }

    static int[] ints(Cell cell) { return new int[] {cell.x(), cell.y(), cell.z()}; }

    private static int[][] ints(List<Cell> cells) { return cells.stream().map(SiteFile::ints).toArray(int[][]::new); }
}
