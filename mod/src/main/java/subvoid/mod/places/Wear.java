package subvoid.mod.places;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Side;
import subvoid.api.Wire;
import subvoid.mod.content.Glass;

/**
 * What the years did to a place that nobody looks after. Holes open in roofs and walls and what was there lies below them, windows and lamps are broken, and plants and webs come in.
 * Beams, doors, machines, and what wires lie on stay. The same place always falls apart in the same way.
 */
final class Wear {
    /** What breaks out of a building. The steel between it stays. */
    private static final Set<String> WEAK = Set.of("corrugated_steel", "ochre_siding", "olive_siding", "slate_siding", "cinderblock_wall", "concrete", "reinforced_concrete", "raw_cast_concrete", "tie_hole_concrete", "concrete_formwork", "cream_tile", "orange_blast_panel"),
            PANES = Set.of("framed_window", "wire_mesh_glass", "reinforced_glass");
    /** Holes in a building, and how large each is in blocks. */
    private static final int FEWEST = 2, MOST = 4;
    private static final double SMALL = 1.4, LARGE = 3.6, ROUGH = 0.9;
    /** The lowest block of a wall always stays. */
    private static final int LOWEST = 2;
    private static final double BROKEN_PANES = 0.4, BROKEN_LAMPS = 0.25, RUBBLE = 0.6, VINES = 0.13, WEBS = 0.1, DEEP_WEBS = 0.03;

    private record Hole(BlockKey at, double size) {}

    private final Part part;
    private final long seed;
    private final boolean deep, lamps;
    private final List<Hole> holes = new ArrayList<>();
    private final Set<BlockKey> held = new HashSet<>();

    private Wear(String name, long seed) {
        part = Part.get(name);
        this.seed = seed;
        deep = !name.startsWith(Ruin.FOLDER + "/") || name.endsWith("_cellar");
        // The lamps in rooms tell people that they did it
        lamps = !deep || name.endsWith("/lamp");
        if (deep) return;
        for (Wire wire : part.wires()) wire.cells().forEach(cell -> hold(cell.block()));
        part.states().forEach((at, state) -> { if (state.hasBlockEntity()) hold(at); });
        Map<Long, BlockKey> tops = new HashMap<>();
        part.states().forEach((at, state) -> { if (weak(state) && at.y() > LOWEST) tops.merge(BlockPos.asLong(at.x(), 0, at.z()), at, (a, b) -> a.y() > b.y() ? a : b); });
        List<BlockKey> roof = tops.values().stream().sorted(Comparator.comparingInt(BlockKey::x).thenComparingInt(BlockKey::z)).toList();
        Random random = new Random(seed);
        for (int i = FEWEST + random.nextInt(MOST - FEWEST + 1); i > 0 && !roof.isEmpty(); i--) holes.add(new Hole(roof.get(random.nextInt(roof.size())), SMALL + random.nextDouble() * (LARGE - SMALL)));
    }

    /** @param seed of this one piece in the world
     * @return null if someone looks after this piece */
    static @Nullable Wear of(String name, long seed) { return name.startsWith(Ruin.FOLDER + "/") || name.startsWith(Tunnel.FOLDER + "/") ? new Wear(name, seed) : null; }

    private void hold(BlockKey at) {
        held.add(at);
        for (Side side : Side.values()) held.add(at.next(side));
    }

    private double luck(BlockKey at, int what) {
        // The first number of a Random is close for seeds that are close
        Random random = new Random((seed ^ BlockPos.asLong(at.x(), at.y(), at.z()) * 0x9E3779B97F4A7C15L) + what);
        random.nextInt();
        return random.nextDouble();
    }

    private static boolean is(BlockState state, Set<String> blocks) { return blocks.contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath()); }

    private static boolean weak(BlockState state) { return is(state, WEAK); }

    private boolean lost(BlockKey at, BlockState state) {
        if (deep || held.contains(at) || at.y() < LOWEST) return false;
        if (is(state, PANES) && luck(at, 1) < BROKEN_PANES) return true;
        if (!weak(state) && !is(state, PANES)) return false;
        for (Hole hole : holes) {
            double far = Math.sqrt(Math.pow(at.x() - hole.at.x(), 2) + Math.pow((at.y() - hole.at.y()) * 0.8, 2) + Math.pow(at.z() - hole.at.z(), 2));
            if (far + ROUGH * (luck(at, 2) - 0.5) * 2 < hole.size) return true;
        }
        return false;
    }

    /** What is left of a block. */
    BlockState left(BlockKey at, BlockState state) {
        if (lost(at, state)) return Blocks.AIR.defaultBlockState();
        return lamps && state.hasProperty(Glass.STATE) && luck(at, 3) < BROKEN_LAMPS ? state.setValue(Glass.STATE, Glass.State.BROKEN) : state;
    }

    /** What came in since, by its place in the piece. It goes only where air is. */
    Map<BlockKey, BlockState> grown() {
        Map<BlockKey, BlockState> grown = new HashMap<>();
        part.states().forEach((at, state) -> {
            if (state.isAir()) {
                if (corner(at) && luck(at, 4) < (deep ? DEEP_WEBS : WEBS)) grown.put(at, Blocks.COBWEB.defaultBlockState());
            } else if (!deep) {
                if (lost(at, state) && weak(state)) fall(at, state, grown);
                else if (weak(state)) climb(at, grown);
            }
        });
        return grown;
    }

    /** Nothing climbs walls in a desert. */
    static boolean dry(Holder<Biome> biome) { return biome.unwrapKey().map(key -> key.location().getPath().contains("desert")).orElse(false); }

    private BlockState at(BlockKey at) {
        BlockState state = part.states().get(at);
        return state == null || lost(at, state) ? Blocks.AIR.defaultBlockState() : state;
    }

    /** Under a ceiling and between two walls. */
    private boolean corner(BlockKey at) {
        if (held.contains(at) || !full(at(at.next(Side.UP)))) return false;
        boolean x = full(at(at.next(Side.EAST))) || full(at(at.next(Side.WEST))), z = full(at(at.next(Side.NORTH))) || full(at(at.next(Side.SOUTH)));
        return x && z;
    }

    private static boolean full(BlockState state) { return !state.isAir() && state.canOcclude(); }

    /** Lays what was lost on what is below it. */
    private void fall(BlockKey from, BlockState state, Map<BlockKey, BlockState> grown) {
        if (luck(from, 5) > RUBBLE) return;
        BlockKey at = from;
        while (at.y() > 1 && at(at.next(Side.DOWN)).isAir()) at = at.next(Side.DOWN);
        BlockState below = at(at.next(Side.DOWN));
        if (held.contains(at) || grown.containsKey(at) || at.y() > 1 && !full(below)) return;
        double luck = luck(at, 6);
        grown.put(at, luck < 0.22 ? state : luck < 0.7 ? Blocks.COBBLESTONE_SLAB.defaultBlockState() : luck < 0.85 ? Blocks.GRAVEL.defaultBlockState() : Blocks.STONE_SLAB.defaultBlockState());
    }

    /** Vines on the outside of a wall. They hang down from its top. */
    private void climb(BlockKey wall, Map<BlockKey, BlockState> grown) {
        if (wall.y() < 1) return;
        for (Side side : new Side[] {Side.NORTH, Side.EAST, Side.SOUTH, Side.WEST}) {
            BlockKey at = wall.next(side);
            // Inside of a building the piece says that there is air
            if (part.states().containsKey(at) || held.contains(at) || luck(new BlockKey(at.x(), side.ordinal(), at.z()), 7) > VINES || luck(at, 8) < 0.2) continue;
            Direction back = Direction.valueOf(side.name()).getOpposite();
            grown.put(at, Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(back), true));
        }
    }

    /** What earth is here, at the top and below that. */
    static BlockState earth(String part, Holder<Biome> biome, boolean top, double luck) {
        if (part.startsWith(Tunnel.FOLDER + "/")) return (luck < 0.7 ? Blocks.STONE : luck < 0.85 ? Blocks.ANDESITE : Blocks.COBBLESTONE).defaultBlockState();
        // Nothing grows where people walked and no rain falls
        if (part.startsWith(Ruin.FOLDER + "/tent_") && !top) return Blocks.PACKED_MUD.defaultBlockState();
        String name = biome.unwrapKey().map(key -> key.location().getPath()).orElse("");
        Block block = name.equals("dune_desert") ? top ? Blocks.SAND : Blocks.SANDSTONE : name.equals("rocky_desert") || name.equals("high_peaks") ? Blocks.COARSE_DIRT : top ? Blocks.GRASS_BLOCK : Blocks.DIRT;
        return block.defaultBlockState();
    }
}
