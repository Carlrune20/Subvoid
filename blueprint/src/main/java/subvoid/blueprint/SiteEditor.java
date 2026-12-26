package subvoid.blueprint;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;
import subvoid.api.Bus;
import subvoid.api.BlockKey;
import subvoid.api.Chain;
import subvoid.api.Cell;
import subvoid.api.Port;
import subvoid.api.PortKey;

/**
 * Every change that can be made to a site. The window and the command line both work through this class, so they follow the
 * same rules and share one undo history. A change that breaks a rule throws {@link IllegalArgumentException}, with a message
 * for the person, and leaves the site as it was.
 *
 * <p>Wires follow the blocks they are attached to. When a block is removed its wires go too. When something gets in the way
 * of a wire, it is routed again, and if there is no other way through it stays where it is for {@link SiteCheck} to report.
 */
public final class SiteEditor {
    private static final int HISTORY = 200;

    /** Everything about a site apart from its blocks. */
    private record Rest(BlockKey size, List<SiteWire> wires, List<Area> welds, Map<String, Marker> markers, Map<BlockKey, Map<String, String>> settings) {}

    /** The blocks that differ, or all of them if {@code at} is null. */
    private record Edit(String label, Rest before, Rest after, int[] at, short[] from, short[] to) {}

    public final Catalog catalog;
    private final Site site;
    private final Deque<Edit> done = new ArrayDeque<>(), undone = new ArrayDeque<>();
    private int revision;

    public SiteEditor(Site site, Catalog catalog) {
        this.site = site;
        this.catalog = catalog;
        site.replace(catalog::renew);
    }

    public Site site() { return site; }

    /** Goes up with every change, including undo and redo. */
    public int revision() { return revision; }

    // Blocks

    /** @param block what to place, or null to leave the position alone */
    public void set(BlockKey at, BlockRef block) { fill(new Area(at, at), block); }

    public void fill(Area area, BlockRef block) {
        BlockRef full = known(block);
        edit("Place " + name(full), () -> within(area).each(at -> site.put(at, full)));
    }

    /** Builds walls, a floor and a ceiling around empty space. */
    public void room(Area area, BlockRef walls) {
        BlockRef full = known(walls);
        edit("Build room", () -> within(area).each(at -> site.put(at, area.shell(at) ? full : BlockRef.AIR)));
    }

    /** Swaps one kind of block for another, whatever state it is in. Properties that both have are kept. */
    public void replace(Area area, String from, BlockRef to) {
        BlockRef full = known(to);
        edit("Replace " + from, () -> within(area).each(at -> {
            BlockRef old = site.get(at);
            if (old == null || !old.id().equals(from)) return;
            BlockRef changed = full;
            if (full != null && !full.air()) for (Map.Entry<String, String> p : old.properties().entrySet()) {
                List<String> choices = catalog.type(full.id()).choices().get(p.getKey());
                if (choices != null && choices.contains(p.getValue()) && !to.properties().containsKey(p.getKey())) changed = changed.with(p.getKey(), p.getValue());
            }
            site.put(at, changed);
        }));
    }

    /**
     * Copies blocks, and the wires and welds between them. Positions the site leaves alone are not copied.
     *
     * @param to where the lowest corner of the copy goes
     * @param quarters turn, clockwise seen from above
     * @param mirror whether to swap east and west before turning
     */
    public void copy(Area from, BlockKey to, int quarters, boolean mirror) {
        within(from);
        BlockKey size = from.size();
        BlockKey corner = Area.between(new BlockKey(0, 0, 0), new BlockKey(size.x() - 1, 0, size.z() - 1).turned(quarters)).min();
        BlockKey shift = to.minus(corner);
        Map<BlockKey, BlockRef> copies = new HashMap<>();
        Map<BlockKey, Map<String, String>> settings = new HashMap<>();
        from.each(at -> {
            BlockRef block = site.get(at);
            if (block == null) return;
            BlockRef turned = block.turned(quarters, mirror);
            BlockKey target = moved(at.minus(from.min()), size, quarters, mirror).plus(shift);
            copies.put(target, catalog.state(turned) == null ? block : turned);
            settings.put(target, turned(mirror ? mirrored(block, site.settings(at)) : site.settings(at), quarters, mirror));
        });
        List<SiteWire> wires = new ArrayList<>();
        for (SiteWire wire : site.wires) {
            if (!from.contains(wire.a().block()) || !from.contains(wire.b().block())) continue;
            wires.add(new SiteWire(wire.type(), moved(wire.a(), from, shift, quarters, mirror), moved(wire.b(), from, shift, quarters, mirror),
                    wire.stops().stream().map(c -> moved(c, from, shift, quarters, mirror)).toList(),
                    wire.path().stream().map(c -> moved(c, from, shift, quarters, mirror)).toList()));
        }
        List<Area> welds = site.welds.stream().filter(g -> from.contains(g.min()) && from.contains(g.max()))
                .map(g -> Area.between(moved(g.min().minus(from.min()), size, quarters, mirror).plus(shift), moved(g.max().minus(from.min()), size, quarters, mirror).plus(shift))).toList();
        edit("Copy", () -> {
            for (BlockKey at : copies.keySet()) inside(at);
            copies.forEach(site::put);
            Map<BlockKey, Map<String, String>> chosen = new HashMap<>(site.settings);
            chosen.putAll(settings);
            chosen.values().removeIf(Map::isEmpty);
            site.settings = Map.copyOf(chosen);
            List<SiteWire> all = new ArrayList<>(site.wires);
            for (SiteWire wire : wires) {
                all.removeIf(old -> old.joins(wire.a(), wire.b()));
                all.add(wire);
            }
            site.wires = List.copyOf(all);
            site.welds = Stream.concat(site.welds.stream(), welds.stream()).distinct().toList();
        });
    }

    /** A door that opens to the left opens to the right in a mirror. Left is the usual. */
    private Map<String, String> mirrored(BlockRef block, Map<String, String> settings) {
        if (block.air() || catalog.type(block.id()) == null || !catalog.type(block.id()).takes("slide")) return settings;
        Map<String, String> changed = new TreeMap<>(settings);
        if ("right".equals(changed.remove("slide"))) return Collections.unmodifiableMap(changed);
        changed.put("slide", "right");
        return Collections.unmodifiableMap(changed);
    }

    /** A chain goes the other way when its shaft is turned. */
    private static Map<String, String> turned(Map<String, String> settings, int quarters, boolean mirror) {
        if (!settings.containsKey(Circuit.CHAIN)) return settings;
        try {
            Map<String, String> changed = new TreeMap<>(settings);
            changed.put(Circuit.CHAIN, Chain.write(Chain.parse(settings.get(Circuit.CHAIN)).stream()
                    .map(plan -> new Chain.Plan(plan.from(), new BlockKey(mirror ? -plan.way().x() : plan.way().x(), plan.way().y(), plan.way().z()).turned(quarters), plan.to())).toList()));
            return Collections.unmodifiableMap(changed);
        } catch (IllegalArgumentException e) {
            // The check warns about it.
            return settings;
        }
    }

    /** Turns one block in place. */
    public void turn(BlockKey at, int quarters) {
        BlockRef block = site.get(at);
        if (block == null || block.air()) throw new IllegalArgumentException("There is no block at " + text(at));
        BlockRef turned = catalog.complete(block.turned(quarters, false));
        edit("Turn " + name(block), () -> site.put(at, turned));
    }

    /** Changes how far the site reaches. The lowest corner stays put, and anything outside the new size is lost. */
    public void resize(BlockKey size) {
        Site.checkSize(size);
        edit("Resize", () -> {
            Map<BlockKey, BlockRef> kept = new HashMap<>();
            Area.of(size).each(at -> { if (site.get(at) != null) kept.put(at, site.get(at)); });
            site.size = size;
            site.cells = new short[size.x() * size.y() * size.z()];
            kept.forEach(site::put);
            Map<String, Marker> markers = new HashMap<>(site.markers);
            markers.values().removeIf(m -> !site.contains(m.at()));
            site.welds = site.welds.stream().filter(g -> site.contains(g.max())).toList();
            site.putMarkers(markers);
        });
    }

    // Wires

    /** @param type which wire to use, or null for the usual one */
    public void connect(PortKey a, PortKey b, String type, List<Cell> stops) {
        SiteSpace space = new SiteSpace(site, catalog, site.wires);
        Port from = port(space, a), to = port(space, b);
        if (a.equals(b)) throw new IllegalArgumentException("A wire needs two different ports");
        if (from.bus() == Bus.ROTATION || to.bus() == Bus.ROTATION) throw new IllegalArgumentException("Rotation needs shafts, not wires");
        if (from.bus().fluid() || to.bus().fluid()) throw new IllegalArgumentException("Water and steam need pipes, not wires");
        if (!from.fits(to)) throw new IllegalArgumentException(text(a) + " and " + text(b) + " do not fit together");
        if (site.wires.stream().anyMatch(w -> w.joins(a, b))) throw new IllegalArgumentException(text(a) + " and " + text(b) + " are already connected");
        Catalog.WireType wire = type == null ? catalog.wire(from.bus()) : catalog.wire(type.contains(":") ? type : "subvoid:" + type);
        if (wire == null) throw new IllegalArgumentException("There is no wire called " + type);
        if (wire.bus() != from.bus()) throw new IllegalArgumentException(wire.id() + " does not fit " + text(a));
        List<Cell> path = space.route(a, b, stops).orElseThrow(() -> new IllegalArgumentException("Found no path along surfaces from " + text(a) + " to "
                + text(b) + " within " + WireRouter.MAX_LENGTH / Cell.PER_BLOCK + " blocks. Wires only pass through air that is part of the site."));
        edit("Connect wire", () -> {
            List<SiteWire> wires = new ArrayList<>(site.wires);
            wires.add(new SiteWire(wire.id(), a, b, stops, path));
            site.wires = List.copyOf(wires);
        });
    }

    /** Removes the wires on one port, or on the whole block if no port is given. Returns how many there were. */
    public int cut(BlockKey block, String port) {
        List<SiteWire> kept = site.wires.stream().filter(w -> !ends(w.a(), block, port) && !ends(w.b(), block, port)).toList();
        int cut = site.wires.size() - kept.size();
        if (cut > 0) edit("Remove wires", () -> site.wires = kept);
        return cut;
    }

    // Welds

    /** Holds the blocks in a box together, so that a rope pulley moves them as one. */
    public void weld(Area area) {
        Welded.check(area);
        edit("Weld", () -> site.welds = Stream.concat(site.welds.stream(), Stream.of(within(area))).distinct().toList());
    }

    /** Removes the welds that cover a position. Returns how many boxes there were. */
    public int unweld(BlockKey at) {
        List<Area> kept = site.welds.stream().filter(g -> !g.contains(at)).toList();
        int removed = site.welds.size() - kept.size();
        if (removed > 0) edit("Remove welds", () -> site.welds = kept);
        return removed;
    }

    // Settings

    /** @param value what to choose, or an empty text for the usual */
    public void configure(BlockKey at, String name, String value) {
        Catalog.BlockType type = type(at);
        if (type == null || type.settings().isEmpty()) throw new IllegalArgumentException("Nothing at " + text(at) + " has settings");
        if (!type.takes(name)) throw new IllegalArgumentException(name(site.get(at)) + " has no setting called " + name + ". It has "
                + String.join(", ", type.settings().stream().map(s -> s.equals("/") ? "files such as /boot" : s).toList()));
        edit("Set " + name, () -> {
            Map<String, String> chosen = new TreeMap<>(site.settings(at));
            if (value.isEmpty()) chosen.remove(name);
            else chosen.put(name, value);
            Map<BlockKey, Map<String, String>> all = new HashMap<>(site.settings);
            if (chosen.isEmpty()) all.remove(at);
            else all.put(at, Collections.unmodifiableMap(chosen));
            site.settings = Map.copyOf(all);
        });
    }

    // Markers

    public void mark(Marker marker) {
        if (!marker.name().matches("[a-z0-9_]+")) throw new IllegalArgumentException("Use small letters, digits and _ in marker names");
        edit("Mark " + marker.name(), () -> {
            inside(marker.at());
            Map<String, Marker> markers = new HashMap<>(site.markers);
            markers.put(marker.name(), marker);
            site.putMarkers(markers);
        });
    }

    public void unmark(String name) {
        if (!site.markers.containsKey(name)) throw new IllegalArgumentException("There is no marker called " + name);
        edit("Remove marker " + name, () -> {
            Map<String, Marker> markers = new HashMap<>(site.markers);
            markers.remove(name);
            site.putMarkers(markers);
        });
    }

    // History

    /** Undoes the last change and returns its name, or null if there is none. */
    public String undo() {
        if (done.isEmpty()) return null;
        Edit edit = done.pop();
        apply(edit, edit.before, edit.from);
        undone.push(edit);
        return edit.label;
    }

    /** Repeats the last undone change and returns its name, or null if there is none. */
    public String redo() {
        if (undone.isEmpty()) return null;
        Edit edit = undone.pop();
        apply(edit, edit.after, edit.to);
        done.push(edit);
        return edit.label;
    }

    private void apply(Edit edit, Rest rest, short[] blocks) {
        restore(rest);
        if (edit.at == null) site.cells = blocks.clone();
        else for (int i = 0; i < edit.at.length; i++) site.cells[edit.at[i]] = blocks[i];
        revision++;
    }

    private void edit(String label, Runnable change) {
        Rest before = rest();
        short[] cells = site.cells.clone();
        try {
            change.run();
            if (!Arrays.equals(cells, site.cells)) {
                dropSettings();
                repairWires();
            }
        } catch (RuntimeException e) {
            restore(before);
            site.cells = cells;
            throw e;
        }
        Rest after = rest();
        Edit edit;
        if (cells.length == site.cells.length && before.size.equals(after.size)) {
            int[] at = java.util.stream.IntStream.range(0, cells.length).filter(i -> cells[i] != site.cells[i]).toArray();
            if (at.length == 0 && before.equals(after)) return;
            short[] from = new short[at.length], to = new short[at.length];
            for (int i = 0; i < at.length; i++) {
                from[i] = cells[at[i]];
                to[i] = site.cells[at[i]];
            }
            edit = new Edit(label, before, after, at, from, to);
        } else edit = new Edit(label, before, after, null, cells, site.cells.clone());
        done.push(edit);
        if (done.size() > HISTORY) done.removeLast();
        undone.clear();
        revision++;
    }

    private Rest rest() { return new Rest(site.size, site.wires, site.welds, site.markers, site.settings); }

    private void restore(Rest rest) {
        site.size = rest.size;
        site.wires = rest.wires;
        site.welds = rest.welds;
        site.markers = rest.markers;
        site.settings = rest.settings;
    }

    /** Settings go when their machine does. */
    private void dropSettings() {
        Map<BlockKey, Map<String, String>> kept = new HashMap<>(site.settings);
        kept.entrySet().removeIf(e -> {
            Catalog.BlockType type = type(e.getKey());
            return type == null || e.getValue().keySet().stream().anyMatch(name -> !type.takes(name));
        });
        if (kept.size() != site.settings.size()) site.settings = Map.copyOf(kept);
    }

    private Catalog.BlockType type(BlockKey at) { return site.get(at) == null || site.get(at).air() ? null : catalog.type(site.get(at).id()); }

    private void repairWires() {
        List<SiteWire> wires = new ArrayList<>(site.wires);
        SiteSpace open = new SiteSpace(site, catalog, List.of());
        wires.removeIf(wire -> open.port(wire.a()) == null || open.port(wire.b()) == null);
        for (int i = 0; i < wires.size(); i++) {
            SiteWire wire = wires.get(i);
            if (open.fault(wire) == null || !open.port(wire.a()).fits(open.port(wire.b()))) continue;
            List<SiteWire> others = new ArrayList<>(wires);
            others.remove(i);
            Optional<List<Cell>> path = new SiteSpace(site, catalog, others).route(wire.a(), wire.b(), wire.stops());
            if (path.isPresent()) wires.set(i, new SiteWire(wire.type(), wire.a(), wire.b(), wire.stops(), path.get()));
        }
        if (!wires.equals(site.wires)) site.wires = List.copyOf(wires);
    }

    // Helpers

    private BlockRef known(BlockRef block) { return block == null ? null : catalog.complete(block); }

    private Area within(Area area) {
        inside(area.min());
        inside(area.max());
        return area;
    }

    private void inside(BlockKey at) {
        if (!site.contains(at)) throw new IllegalArgumentException(text(at) + " is outside the site, which is " + text(site.size) + " blocks");
    }

    private Port port(SiteSpace space, PortKey key) {
        Port port = space.port(key);
        if (port != null) return port;
        BlockRef block = site.get(key.block());
        Catalog.State state = block == null ? null : catalog.state(block);
        if (state == null || state.ports().isEmpty()) throw new IllegalArgumentException("Nothing at " + text(key.block()) + " has ports");
        throw new IllegalArgumentException(name(block) + " has no port called " + key.port() + ". It has " + String.join(", ", state.ports().stream().map(Port::name).toList()));
    }

    private static boolean ends(PortKey end, BlockKey block, String port) { return end.block().equals(block) && (port == null || end.port().equals(port)); }

    private static BlockKey moved(BlockKey local, BlockKey size, int quarters, boolean mirror) {
        return (mirror ? new BlockKey(size.x() - 1 - local.x(), local.y(), local.z()) : local).turned(quarters);
    }

    private static PortKey moved(PortKey key, Area from, BlockKey shift, int quarters, boolean mirror) {
        return new PortKey(moved(key.block().minus(from.min()), from.size(), quarters, mirror).plus(shift), key.port());
    }

    private static Cell moved(Cell cell, Area from, BlockKey shift, int quarters, boolean mirror) {
        Cell local = cell.plus(new BlockKey(0, 0, 0).minus(from.min()));
        if (mirror) local = new Cell(from.size().x() * Cell.PER_BLOCK - 1 - local.x(), local.y(), local.z());
        return local.turned(quarters).plus(shift);
    }

    static String name(BlockRef block) { return block == null ? "nothing" : block.id().substring(block.id().indexOf(':') + 1); }

    static String text(BlockKey at) { return at.x() + " " + at.y() + " " + at.z(); }

    static String text(PortKey port) { return port.port() + " at " + text(port.block()); }
}
