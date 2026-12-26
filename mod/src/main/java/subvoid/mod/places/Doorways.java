package subvoid.mod.places;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Wire;

/**
 * What stands in the doorways of rooms under the ground. Sliding doors are made of whole blocks, and what moves them hangs over them in the room. Which kind it is tells
 * what the room is for. Rooms without space for one have a door with hinges.
 */
final class Doorways {
    private static final String ARMOR = "door_armor", GLASS = "door_glass", SHUTTER = "door_shutter", STEEL = "door_steel";
    private static final Map<String, List<String>> SLIDING = Map.of(
            ARMOR, List.of("power", "batteries", "watch", "vault", "ammo", "steam", "casks", "cells", "specimens", "gearworks"),
            GLASS, List.of("office", "desks", "meeting", "lounge", "canteen", "reception", "gym", "clinic", "control", "chemistry", "operations", "court", "gallery", "cold"),
            SHUTTER, List.of("storage", "depot", "workshop", "garage", "hoist", "range"));
    private static final List<String> HINGED = List.of("door_double", "door_double", "door_single"), OPEN = List.of("door_frame");
    /** Whole blocks slide in a room that is at least this wide. */
    private static final int ROOMY = 12;
    /** Of a hundred open doorways, how many have a sliding door if there is space, and how many of the others have hinges. */
    private static final int SLIDES = 85, HINGES = 60;

    private final Plan.Spot room;
    /** Where something is in the room, so that nothing can move there. */
    private final Set<BlockKey> full = new HashSet<>();
    /** The part of that which is only a wall. */
    private final Set<BlockKey> walls = new HashSet<>();

    private Doorways(Plan.Spot room) {
        this.room = room;
        Part part = Part.get(room.part());
        part.states().forEach((at, state) -> {
            if (state.isAir()) return;
            full.add(room.in(at));
            if (!state.hasBlockEntity()) walls.add(room.in(at));
        });
        Set<BlockKey> wired = new HashSet<>();
        for (Wire wire : part.wires()) wire.cells().forEach(cell -> wired.add(cell.turned(room.quarters()).plus(room.at()).block()));
        walls.removeIf(wired::contains);
        full.addAll(wired);
        for (Part.Mark spawn : part.spawns()) full.add(room.in(spawn.at()));
    }

    /**
     * Puts something into every doorway of a room that is there already.
     *
     * @param at where the room is, or null for the lower end of something that starts in the level above
     * @param done open doorways of this level that have a door, to which this adds
     */
    static void fill(Plan.Builder b, String folder, Level.Room room, @Nullable Plan.Spot at, int floor, List<Level.Door> done, RandomSource random) {
        Doorways doorways = Deep.way(room.part) ? null : new Doorways(at);
        for (Level.Door door : room.doors) {
            if (!room.open.contains(door)) {
                String plug = folder + (random.nextBoolean() ? "/plug_wall" : "/plug_shut");
                b.put(plug, corner(door, floor + 1, plug, 0), door.side());
                continue;
            }
            // Two rooms next to each other share one door
            if (doorways == null || done.stream().anyMatch(door::meets)) continue;
            Plan.Spot chosen = doorways.sliding(folder, room, door, floor + 1, random);
            if (chosen == null) {
                List<String> kinds = random.nextInt(100) < HINGES ? HINGED : OPEN;
                String part = folder + "/" + kinds.get(random.nextInt(kinds.size()));
                chosen = new Plan.Spot(part, corner(door, floor + 1, part, 0), door.side());
            }
            b.put(chosen.part(), chosen.at(), chosen.quarters());
            done.add(door);
        }
    }

    /** One of whole blocks, or null if there is no space for it to either side. */
    private @Nullable Plan.Spot sliding(String folder, Level.Room room, Level.Door door, int y, RandomSource random) {
        if (Math.min(room.wide, room.deep) < ROOMY || random.nextInt(100) >= SLIDES) return null;
        String name = room.part.substring(room.part.indexOf('/') + 1);
        String kind = SLIDING.entrySet().stream().filter(each -> each.getValue().contains(name)).map(Map.Entry::getKey).findFirst().orElse(STEEL);
        for (String side : Plan.shuffled(new ArrayList<>(List.of("_left", "_right")), random)) {
            String part = folder + "/" + kind + side;
            // The one that opens to the right has the doorway at its other end
            Plan.Spot spot = new Plan.Spot(part, corner(door, y, part, side.equals("_left") ? 0 : 2), door.side());
            int beside = side.equals("_left") ? 2 : 1;
            // A thin wall that ends at the doorway gets a pocket for the door
            if (Part.get(part).states().keySet().stream().filter(at -> at.z() > 0).allMatch(at -> free(spot.in(at), at.x() == beside && at.z() == 1))) return spot;
        }
        return null;
    }

    /** @param pocket whether a wall may be there */
    private boolean free(BlockKey at, boolean pocket) { return !full.contains(at) || pocket && walls.contains(at); }

    /** Where a piece goes that is drawn for a doorway in the north wall.
     * @param before how many blocks it has west of the doorway */
    private static BlockKey corner(Level.Door door, int y, String part, int before) {
        BlockKey size = Part.get(part).size();
        int after = size.x() - 2 - before, in = size.z() - 1;
        return switch (door.side()) {
            case 0 -> Deep.turned(door.x() - before, y, door.z(), size, 0);
            case 1 -> Deep.turned(door.x() - in, y, door.z() - before, size, 1);
            case 2 -> Deep.turned(door.x() - after, y, door.z() - in, size, 2);
            default -> Deep.turned(door.x(), y, door.z() - after, size, 3);
        };
    }
}
