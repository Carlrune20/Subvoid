package subvoid.blueprint;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.UnaryOperator;
import subvoid.api.BlockKey;
import subvoid.api.Side;

/** One building or place, as edited. Change it through {@link SiteEditor}, which can undo. */
public final class Site {
    public static final int MAX_EDGE = 256, MAX_VOLUME = 4_000_000;

    BlockKey size;
    /** One number per position, which points into {@link #states}. Zero leaves the position alone. */
    short[] cells;
    private final List<BlockRef> states = new ArrayList<>();
    private final Map<BlockRef, Short> numbers = new HashMap<>();
    /** Names, channels, files and other choices for single machines. */
    Map<BlockKey, Map<String, String>> settings = Map.of();
    List<SiteWire> wires = List.of();
    /** Boxes whose blocks move as one. */
    List<Area> welds = List.of();
    Map<String, Marker> markers = Map.of();
    /** Letters that stand for blocks in the saved file. Kept so that saving again changes as little as possible. */
    final Map<BlockRef, String> letters = new LinkedHashMap<>();

    public Site(BlockKey size) {
        states.add(null);
        checkSize(size);
        this.size = size;
        cells = new short[size.x() * size.y() * size.z()];
    }

    static void checkSize(BlockKey size) {
        if (Math.min(size.x(), Math.min(size.y(), size.z())) < 1 || Math.max(size.x(), Math.max(size.y(), size.z())) > MAX_EDGE
                || (long) size.x() * size.y() * size.z() > MAX_VOLUME)
            throw new IllegalArgumentException("A site can be 1 to " + MAX_EDGE + " blocks along each edge and " + MAX_VOLUME + " blocks in all");
    }

    public BlockKey size() { return size; }

    public boolean contains(BlockKey at) { return at.x() >= 0 && at.y() >= 0 && at.z() >= 0 && at.x() < size.x() && at.y() < size.y() && at.z() < size.z(); }

    /** The block here, or null if the site leaves this position alone or does not reach it. */
    public BlockRef get(BlockKey at) { return contains(at) ? states.get(cells[index(at)]) : null; }

    /** What was chosen for the machine here, by name. */
    public Map<String, String> settings(BlockKey at) { return settings.getOrDefault(at, Map.of()); }

    public List<SiteWire> wires() { return wires; }

    public List<Area> welds() { return welds; }

    /** What moves together with the block here. */
    public Welded welded(BlockKey at) {
        return Welded.to(at, new Welded.Blocks() {
            @Override public boolean movable(BlockKey at) { return get(at) != null && !get(at).air(); }
            @Override public Side hangsOn(BlockKey at) { return get(at) == null ? null : get(at).hangsOn(); }
            @Override public List<Area> welds(BlockKey at) { return welds.stream().filter(weld -> weld.contains(at)).toList(); }
        });
    }

    public Map<String, Marker> markers() { return markers; }

    void put(BlockKey at, BlockRef block) { cells[index(at)] = number(block); }

    void putMarkers(Map<String, Marker> changed) { markers = java.util.Collections.unmodifiableMap(new TreeMap<>(changed)); }

    /** Puts others in the place of blocks everywhere. They keep their letters in the file. */
    void replace(UnaryOperator<BlockRef> change) {
        short[] now = new short[states.size()];
        for (short i = 1; i < now.length; i++) {
            BlockRef before = states.get(i), after = change.apply(before);
            now[i] = number(after);
            if (!after.equals(before) && letters.containsKey(before)) letters.putIfAbsent(after, letters.remove(before));
        }
        for (int i = 0; i < cells.length; i++) cells[i] = now[cells[i]];
    }

    private int index(BlockKey at) { return (at.y() * size.z() + at.z()) * size.x() + at.x(); }

    private short number(BlockRef block) {
        if (block == null) return 0;
        return numbers.computeIfAbsent(block, b -> {
            if (states.size() > Short.MAX_VALUE) throw new IllegalStateException("Too many different block states");
            states.add(b);
            return (short) (states.size() - 1);
        });
    }
}
