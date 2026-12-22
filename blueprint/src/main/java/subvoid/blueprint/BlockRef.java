package subvoid.blueprint;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import subvoid.api.Side;

/** A block and its state, written like {@code subvoid:lamp[facing=east]}. */
public record BlockRef(String id, Map<String, String> properties) {
    public static final String ACTIVE = "active";
    /** Clears whatever was there. A site can also leave a position alone, which is written as null. */
    public static final BlockRef AIR = new BlockRef("minecraft:air", Map.of());

    public BlockRef {
        properties = Collections.unmodifiableMap(new TreeMap<>(properties));
    }

    /** Reads the written form. The namespace may be left out for Subvoid's own blocks. */
    public static BlockRef parse(String text) {
        int open = text.indexOf('[');
        String id = open < 0 ? text : text.substring(0, open);
        Map<String, String> properties = new TreeMap<>();
        if (open >= 0) {
            if (!text.endsWith("]")) throw new IllegalArgumentException("Missing ] in " + text);
            for (String part : text.substring(open + 1, text.length() - 1).split(",")) {
                String[] pair = part.split("=", 2);
                if (pair.length != 2) throw new IllegalArgumentException("Expected name=value in " + text);
                properties.put(pair[0].strip(), pair[1].strip());
            }
        }
        if (id.equals("air")) return AIR;
        return new BlockRef(id.contains(":") ? id : "subvoid:" + id, properties);
    }

    public boolean air() { return id.equals(AIR.id); }

    public String get(String property) { return properties.get(property); }

    public BlockRef with(String property, String value) {
        Map<String, String> changed = new TreeMap<>(properties);
        changed.put(property, value);
        return new BlockRef(id, changed);
    }

    /** This block after a mirror from east to west, if asked for, and then a turn in quarters clockwise seen from above. */
    public BlockRef turned(int quarters, boolean mirror) {
        Map<String, String> changed = new TreeMap<>();
        properties.forEach((name, value) -> changed.put(side(name, quarters, mirror),
                name.equals("axis") && quarters % 2 != 0 && !value.equals("y") ? value.equals("x") ? "z" : "x" : side(value, quarters, mirror)));
        return new BlockRef(id, changed);
    }

    /** Turns the name of a horizontal side. Other words stay as they are. */
    private static String side(String word, int quarters, boolean mirror) {
        for (Side side : Side.values()) {
            if (side.dy != 0 || !side.name().equalsIgnoreCase(word)) continue;
            return (mirror && side.dx != 0 ? side.opposite() : side).turned(quarters).name().toLowerCase(java.util.Locale.ROOT);
        }
        return word;
    }

    @Override
    public String toString() {
        return properties.isEmpty() ? id : id + properties.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(",", "[", "]"));
    }

    /** The side that something mounted on another block hangs on, or null for a block that stands by itself. */
    public Side hangsOn() {
        String face = get("face");
        if (face == null || get("facing") == null) return null;
        return switch (face) {
            case "floor" -> Side.DOWN;
            case "ceiling" -> Side.UP;
            default -> Side.valueOf(get("facing").toUpperCase(java.util.Locale.ROOT)).opposite();
        };
    }
}
