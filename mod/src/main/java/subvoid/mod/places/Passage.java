package subvoid.mod.places;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;

/**
 * All corridors of one level as a single {@link Part}. Their floor can have any shape, and its name says which, so that it can be saved like any other piece.
 *
 * <p>What they look like comes from profiles made in the block editor: a stretch of corridor, drawn for a wall in the north. Its first row is the wall, the second is what
 * stands along the wall, and the third is the middle. They are repeated along every wall and turned with it.
 */
final class Passage {
    /** Floor of a wide corridor, floor of a narrow one, a place where a room stands, which has its own walls, and everything else. */
    static final char WIDE = 'w', NARROW = 'n', ROOM = 'r', NOTHING = '.';
    /** What fills a window of a room where there is no corridor behind it. */
    static final char SHUT = 's';
    private static final String WALL = "/shut";
    /** The two kinds of floor beside a lamp. Nothing runs along the wall there, because it would be in the way of the wires. */
    static final char WIDE_LAMP = 'W', NARROW_LAMP = 'N';
    private static final String WAY = "/way_";
    private static final int KEPT = 96;
    private static final BlockKey[] SIDES = {new BlockKey(0, 0, -1), new BlockKey(1, 0, 0), new BlockKey(0, 0, 1), new BlockKey(-1, 0, 0)};
    /** The last ones that were used. The game asks for the same one for every chunk that it reaches into. */
    private static final Map<String, Part> DRAWN = new LinkedHashMap<>(KEPT, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Part> eldest) { return size() > KEPT; }
    };

    private Passage() {}

    /**
     * The name for corridors of this shape.
     *
     * @param floor rows from north to south, which are all as long as the first. There has to be nothing at the edges, because the walls stand there
     */
    static String name(String folder, String style, List<String> floor) {
        StringBuilder name = new StringBuilder(folder).append(WAY).append(style).append(':').append(floor.getFirst().length()).append(':');
        String all = String.join("", floor);
        for (int from = 0, to = 0; from < all.length(); from = to) {
            while (to < all.length() && all.charAt(to) == all.charAt(from)) to++;
            name.append(to - from).append(all.charAt(from));
        }
        return name.toString();
    }

    static boolean is(String name) { return name.contains(WAY) && name.indexOf(':') > 0; }

    static String profile(String folder, String style, char kind) { return folder + "/" + (kind == WIDE ? "wide_" : "narrow_") + style; }

    static Part get(String name) {
        synchronized (DRAWN) {
            Part known = DRAWN.get(name);
            if (known != null) return known;
        }
        Part part = draw(name);
        synchronized (DRAWN) { DRAWN.put(name, part); }
        return part;
    }

    static void forget() { synchronized (DRAWN) { DRAWN.clear(); } }

    private static Part draw(String name) {
        String[] parts = name.split(":");
        String folder = name.substring(0, name.indexOf(WAY)), style = parts[0].substring(parts[0].indexOf(WAY) + WAY.length());
        Drawing drawing = new Drawing(Integer.parseInt(parts[1]), parts[2], Part.get(profile(folder, style, WIDE)), Part.get(profile(folder, style, NARROW)), parts[2].indexOf(SHUT) < 0 ? null : Part.get(folder + WALL));
        for (int z = 0; z < drawing.deep; z++) for (int x = 0; x < drawing.wide; x++) drawing.column(x, z);
        return new Part(new BlockKey(drawing.wide, drawing.main.size().y(), drawing.deep), List.copyOf(drawing.blocks), Map.copyOf(drawing.states), List.of(), List.of(), List.of(), List.of(), Map.of(), List.of());
    }

    private static final class Drawing {
        final int wide, deep;
        final String floor;
        final Part main, side;
        final @Nullable Part shut;
        final List<Part.Placed> blocks = new ArrayList<>();
        final Map<BlockKey, BlockState> states = new HashMap<>();

        Drawing(int wide, String runs, Part main, Part side, @Nullable Part shut) {
            StringBuilder all = new StringBuilder();
            for (int from = 0, to = 0; from < runs.length(); from = to + 1) {
                to = from;
                while (Character.isDigit(runs.charAt(to))) to++;
                all.repeat(runs.charAt(to), Integer.parseInt(runs.substring(from, to)));
            }
            this.wide = wide;
            this.floor = all.toString();
            this.deep = floor.length() / wide;
            this.main = main;
            this.side = side;
            this.shut = shut;
        }

        private char at(int x, int z) { return x < 0 || z < 0 || x >= wide || z >= deep ? NOTHING : floor.charAt(z * wide + x); }

        private boolean open(int x, int z) { return at(x, z) != ROOM && at(x, z) != NOTHING; }

        /** All blocks above one place on the ground. */
        void column(int x, int z) {
            if (at(x, z) == ROOM) return;
            if (shut != null) {
                if (at(x, z) == SHUT) put(x, z, shut, 0, 0);
                return;
            }
            if (open(x, z)) {
                int walls = 0, wall = 0;
                for (int i = 0; i < SIDES.length; i++) if (!open(x + SIDES[i].x(), z + SIDES[i].z())) {
                    walls++;
                    wall = i;
                }
                // In a corner there is no one direction for what runs along the wall
                put(x, z, at(x, z), walls == 1 && (at(x, z) == WIDE || at(x, z) == NARROW) ? 1 : 2, wall);
                return;
            }
            for (int i = 0; i < SIDES.length; i++) {
                if (!open(x - SIDES[i].x(), z - SIDES[i].z())) continue;
                put(x, z, at(x - SIDES[i].x(), z - SIDES[i].z()), 0, i);
                return;
            }
            for (int dx = -1; dx <= 1; dx += 2) for (int dz = -1; dz <= 1; dz += 2) if (open(x + dx, z + dz)) {
                put(x, z, at(x + dx, z + dz), 0, 0);
                return;
            }
        }

        /** @param row of the profile
         * @param wall the side with the wall */
        private void put(int x, int z, char kind, int row, int wall) {
            put(x, z, kind == WIDE || kind == WIDE_LAMP ? main : side, row, wall);
        }

        @SuppressWarnings("deprecation") // There is no world here that the states could turn in
        private void put(int x, int z, Part profile, int row, int wall) {
            int along = Math.floorMod(wall % 2 == 0 ? x : z, profile.size().x());
            for (int y = 0; y < profile.size().y(); y++) {
                BlockState state = profile.states().get(new BlockKey(along, y, row));
                if (state == null) continue;
                state = state.rotate(Rotation.values()[wall]);
                BlockKey at = new BlockKey(x, y, z);
                blocks.add(new Part.Placed(at, state, null));
                states.put(at, state);
            }
        }
    }
}
