package subvoid.mod.content;

import java.util.Comparator;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Flow;
import subvoid.api.Port;
import subvoid.api.Side;
import subvoid.mod.Convert;

/**
 * Where the wires of a light can end: both side by side, on a side that people choose. Lights that were there before people
 * could choose, and those from site files, have their ports where their block says.
 */
enum Outlets {
    /** Along the edges, at the surface that it is on. */
    WALL(true, Side.WEST, Side.EAST, Side.DOWN, Side.UP),
    /** The same for a full block, or in the middle of its front or back. */
    WALL_CUBE(true, Side.values()),
    /** At the bottom of its four sides, or in the middle of its top or underside. */
    CUBE(false, Side.values()),
    /** On the floor around it. */
    STANDING(false, Side.NORTH, Side.SOUTH, Side.WEST, Side.EAST);

    private final boolean mounted;
    /** As if the light faced north, away from its wall. */
    final List<Side> sides;

    Outlets(boolean mounted, Side... sides) {
        this.mounted = mounted;
        this.sides = List.of(sides);
    }

    /** The ports on one of its sides. */
    List<Port> at(MachineBlockEntity light, Side side) {
        // Along x next to each other, or upward on the left and right of a light on a wall, whose back is at the high end of z
        boolean upward = mounted && side.dx != 0;
        int back = mounted ? 7 : side.dy != 0 ? 3 : 0;
        int across = mounted && side.dz != 0 ? 3 : back;
        Port power = Content.power("power", Flow.IN, side, upward ? back : 3, upward ? 3 : across), data = Content.data(Flow.IN, side, upward ? back : 4, upward ? 4 : across);
        MachineBlock block = (MachineBlock) light.getBlockState().getBlock();
        return List.of(block.stand(power, light.getBlockState()), block.stand(data, light.getBlockState()));
    }

    /** The side that points this way in the world, or null if no wire can end there. */
    @Nullable Side side(MachineBlockEntity light, Direction way) { return sides.stream().filter(side -> facing(light, side) == Convert.side(way)).findFirst().orElse(null); }

    /** The side closest to a point, seen from the middle of the block. */
    Side nearest(MachineBlockEntity light, Vec3 point) {
        return sides.stream().max(Comparator.comparingDouble(side -> {
            Side way = facing(light, side);
            return point.x * way.dx + point.y * way.dy + point.z * way.dz;
        })).orElseThrow();
    }

    private Side facing(MachineBlockEntity light, Side side) { return at(light, side).getFirst().side(); }
}
