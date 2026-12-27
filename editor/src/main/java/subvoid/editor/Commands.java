package subvoid.editor;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import org.joml.Vector3f;
import subvoid.api.BlockKey;
import subvoid.api.Cell;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.blueprint.Area;
import subvoid.blueprint.BlockRef;
import subvoid.blueprint.Catalog;
import subvoid.blueprint.Marker;
import subvoid.blueprint.Site;
import subvoid.blueprint.SiteCheck;
import subvoid.blueprint.SiteEditor;
import subvoid.blueprint.SiteWire;
import subvoid.blueprint.StructureFile;

/** Typed commands, from a script or from the window. Each one returns what to tell the person. */
final class Commands {
    private static final String NOTHING = "nothing";
    /** Field of view for overviews. A narrow one keeps edges parallel. */
    private static final float LONG_LENS = 40;

    interface Command {
        String run(Words words) throws IOException;
    }

    private record Entry(String usage, String help, Command command) {}

    /** The rest of a command line, read word by word. */
    static final class Words {
        private final Deque<String> words;

        Words(String line) { words = new ArrayDeque<>(Arrays.asList(line.strip().split("\\s+"))); }

        boolean more() { return !words.isEmpty(); }

        String word() { return words.pop(); }

        boolean take(String word) { return word.equals(words.peek()) && words.pop() != null; }

        String rest() {
            String rest = String.join(" ", words);
            words.clear();
            return rest;
        }

        int whole() {
            String word = word();
            try {
                return Integer.parseInt(word);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Expected a whole number instead of " + word);
            }
        }

        float number() {
            String word = word();
            try {
                return Float.parseFloat(word);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Expected a number instead of " + word);
            }
        }

        BlockKey position() { return new BlockKey(whole(), whole(), whole()); }

        Vector3f point() { return new Vector3f(number(), number(), number()); }

        Area area() { return Area.between(position(), position()); }

        BlockRef block() { return take(NOTHING) ? null : BlockRef.parse(word()); }

        Cell cell() { return new Cell(whole(), whole(), whole()); }

        PortKey port() { return new PortKey(position(), word()); }
    }

    private final Map<String, Entry> commands = new LinkedHashMap<>();
    private final SiteEditor editor;
    private final Assets assets;
    private Previews previews;

    Commands(SiteEditor editor, Assets assets) {
        this.editor = editor;
        this.assets = assets;
        add("set", "x y z block", "Place one block. Use air for empty space, or nothing to leave the terrain as it is", w -> {
            editor.set(w.position(), w.block());
            return "Placed";
        });
        add("fill", "x y z x y z block", "Fill a box with a block", w -> {
            editor.fill(w.area(), w.block());
            return "Filled";
        });
        add("room", "x y z x y z block", "Build walls, floor and ceiling around air", w -> {
            editor.room(w.area(), w.block());
            return "Built";
        });
        add("replace", "x y z x y z old new", "Swap one kind of block for another", w -> {
            editor.replace(w.area(), BlockRef.parse(w.word()).id(), w.block());
            return "Replaced";
        });
        add("copy", "x y z x y z to x y z [turn 90|180|270] [mirror]", "Copy a box and the wires in it. The last position is the lowest corner of the copy", w -> {
            Area from = w.area();
            if (!w.take("to")) throw new NoSuchElementException();
            BlockKey to = w.position();
            int turn = w.take("turn") ? w.whole() : 0;
            if (turn % 90 != 0) throw new IllegalArgumentException("Copies turn by 90, 180 or 270 degrees");
            editor.copy(from, to, turn / 90, w.take("mirror"));
            return "Copied";
        });
        add("turn", "x y z", "Turn a block a quarter clockwise", w -> {
            editor.turn(w.position(), 1);
            return "Turned";
        });
        add("resize", "x y z", "Change the size of the site", w -> {
            editor.resize(w.position());
            return "Resized";
        });
        add("wire", "x y z port x y z port [type name] [via x y z ...]", "Connect two ports. Stops after via are in wire cells, 8 to a block", w -> {
            PortKey a = w.port(), b = w.port();
            String type = w.take("type") ? w.word() : null;
            List<Cell> stops = new ArrayList<>();
            if (w.take("via")) while (w.more()) stops.add(w.cell());
            editor.connect(a, b, type, stops);
            return "Connected";
        });
        add("setting", "x y z name [value]", "Name a machine, choose its radio channel, and so on. Without a value it goes back to the usual", w -> {
            BlockKey at = w.position();
            editor.configure(at, w.word(), w.rest());
            return "Set";
        });
        add("load", "x y z /name file.txt", "Put a text file on a computer, or on the disk in an external drive. /etc/startup runs when a computer starts, /boot on a microcontroller. /media/tape/ is its tape", w -> {
            BlockKey at = w.position();
            editor.configure(at, w.word(), Files.readString(Path.of(w.word())).replace("\r", ""));
            return "Loaded";
        });
        add("cut", "x y z [port]", "Remove the wires on a block or on one port", w -> "Wires removed: " + editor.cut(w.position(), w.more() ? w.word() : null));
        add("weld", "x y z x y z", "Join the blocks in a box that touch each other, so that a rope pulley or door drive moves them as one. Boxes that share a block hold on to each other", w -> {
            editor.weld(w.area());
            return "Welded";
        });
        add("unweld", "x y z", "Remove the welds that cover a position", w -> "Welds removed: " + editor.unweld(w.position()));
        add("mark", "loot|spawn|node|link name x y z", "Add or move a marker", w -> {
            Marker.Kind kind;
            try {
                kind = Marker.Kind.valueOf(w.word().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Markers are loot, spawn, node or link");
            }
            editor.mark(new Marker(kind, w.word(), w.position()));
            return "Marked";
        });
        add("unmark", "name", "Remove a marker", w -> {
            editor.unmark(w.word());
            return "Removed";
        });
        add("undo", "", "Undo the last change", w -> told("Undid: ", editor.undo(), "Nothing to undo"));
        add("redo", "", "Repeat the last undone change", w -> told("Redid: ", editor.redo(), "Nothing to redo"));
        add("blocks", "", "List every block and its choices", w -> blocks());
        add("look", "x y z", "Describe a position, its ports and its wires", w -> look(w.position()));
        add("check", "", "List mistakes in the site", w -> check());
        add("export", "file.nbt", "Write the structure file for the game", w -> {
            Path file = Path.of(w.word());
            export(editor.site(), editor.catalog, file);
            return "Exported " + file;
        });
        add("picture", "file.png [from x y z to x y z | top | corner] [below layer] [light 0-1] [size w h]",
                "Save a preview. Below hides that layer and everything over it", w -> picture(w));
        add("help", "", "List the commands", w -> {
            StringBuilder out = new StringBuilder();
            commands.forEach((name, e) -> out.append((name + " " + e.usage).strip()).append("\n    ").append(e.help).append('\n'));
            return out.toString().stripTrailing();
        });
    }

    void add(String name, String usage, String help, Command command) { commands.put(name, new Entry(usage, help, command)); }

    /** Runs one line. Mistakes throw {@link IllegalArgumentException} with a message for the person. */
    String run(String line) throws IOException {
        Words words = new Words(line);
        String name = words.word();
        Entry entry = commands.get(name);
        if (entry == null) throw new IllegalArgumentException("There is no command called " + name + ". Try help");
        try {
            String result = entry.command.run(words);
            if (words.more()) throw new IllegalArgumentException("Done, but the end of the line was not understood: " + String.join(" ", words.words));
            return result;
        } catch (NoSuchElementException e) {
            throw new IllegalArgumentException("Usage: " + name + " " + entry.usage);
        }
    }

    static void export(Site site, Catalog catalog, Path file) throws IOException {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        StructureFile.write(site, catalog, bytes);
        Files.createDirectories(file.toAbsolutePath().getParent());
        try (OutputStream out = Files.newOutputStream(file)) {
            bytes.writeTo(out);
        }
    }

    private static String told(String before, String label, String none) { return label == null ? none : before + label; }

    private String blocks() {
        StringBuilder out = new StringBuilder("air\n" + NOTHING);
        for (Catalog.BlockType type : editor.catalog.blocks()) {
            out.append('\n').append(type.id());
            type.choices().forEach((name, values) -> out.append("  ").append(name).append('=').append(String.join("|", values)));
        }
        return out.toString();
    }

    private String look(BlockKey at) {
        BlockRef block = editor.site().get(at);
        if (block == null) return NOTHING;
        StringBuilder out = new StringBuilder(block.toString());
        Catalog.State state = editor.catalog.state(block);
        if (state != null) for (Port port : state.ports()) {
            PortKey key = new PortKey(at, port.name());
            out.append("\n  ").append(port.name()).append(": ").append((port.bus() + " " + port.flow() + ", " + port.side()).toLowerCase(Locale.ROOT)).append(" side");
            for (SiteWire wire : editor.site().wires()) {
                PortKey other = wire.a().equals(key) ? wire.b() : wire.b().equals(key) ? wire.a() : null;
                if (other != null) out.append(", wired to ").append(other.port()).append(" at ").append(other.block().x()).append(' ').append(other.block().y()).append(' ').append(other.block().z());
            }
        }
        int welded = editor.site().welded(at).blocks().size();
        if (welded > 1) out.append("\n  welded together with ").append(welded - 1).append(" other blocks");
        editor.site().settings(at).forEach((name, value) -> out.append("\n  ").append(name).append(" = ").append(value.strip().replace("\n", "\n    ")));
        return out.toString();
    }

    private String check() {
        List<SiteCheck.Issue> issues = SiteCheck.check(editor.site(), editor.catalog);
        if (issues.isEmpty()) return "No problems found";
        return String.join("\n", issues.stream().map(i -> (i.error() ? "error: " : "warning: ") + i.message()).toList());
    }

    private String picture(Words w) throws IOException {
        Path file = Path.of(w.word());
        Site site = editor.site();
        Camera camera = new Camera();
        camera.frame(site.size(), 135, 35, LONG_LENS);
        int top = site.size().y() - 1, width = 1280, height = 720;
        float ambient = 0.6f;
        while (w.more()) {
            String word = w.word();
            switch (word) {
                case "from" -> {
                    camera = new Camera();
                    camera.eye.set(w.point());
                    if (!w.take("to")) throw new NoSuchElementException();
                    camera.lookAt(w.point());
                    ambient = 0.35f;
                }
                case "top" -> camera.frame(site.size(), 180, 90, LONG_LENS);
                case "corner" -> camera.frame(site.size(), 135, 35, LONG_LENS);
                case "below" -> top = w.whole() - 1;
                case "light" -> ambient = w.number();
                case "size" -> {
                    width = w.whole();
                    height = w.whole();
                    if (width < 16 || height < 16 || width > 8192 || height > 8192) throw new IllegalArgumentException("Pictures can be 16 to 8192 pixels along each edge");
                }
                default -> throw new IllegalArgumentException("Did not understand " + word);
            }
        }
        if (previews == null) previews = new Previews(editor.catalog, new BlockModels(assets, editor.catalog));
        previews.save(site, camera, top, ambient, width, height, file);
        return "Saved " + file;
    }
}
