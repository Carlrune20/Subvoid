package subvoid.mod.content;

import java.util.Comparator;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Port;
import subvoid.api.Side;
import subvoid.mod.Convert;

/**
 * Where the wires of a machine without visible ports can end: side by side, on a side that people choose. Machines that were
 * there before people could choose, and those from site files, have their ports where their block says.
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
    /** As if the machine faced north, away from its wall. */
    final List<Side> sides;

    Outlets(boolean mounted, Side... sides) {
        this.mounted = mounted;
        this.sides = List.of(sides);
    }

    /** The first or second port on one of its sides. */
    Port at(Port port, Side side, int index) {
        // Along x next to each other, or upward on the left and right of a machine on a wall, whose back is at the high end of z
        int along = 3 + index, back = mounted ? 7 : side.dy != 0 ? 3 : 0;
        boolean upward = mounted && side.dx != 0;
        return new Port(port.name(), port.bus(), port.flow(), side, upward ? back : along, upward ? along : mounted && side.dz != 0 ? 3 : back, port.grade());
    }

    /** The side that points this way in the world, or null if no wire can end there. */
    @Nullable Side side(MachineBlock block, BlockState state, Direction way) { return sides.stream().filter(side -> facing(block, state, side) == Convert.side(way)).findFirst().orElse(null); }

    /** The side closest to a point, seen from the middle of the block. */
    Side nearest(MachineBlock block, BlockState state, Vec3 point) {
        return sides.stream().max(Comparator.comparingDouble(side -> {
            Side way = facing(block, state, side);
            return point.x * way.dx + point.y * way.dy + point.z * way.dz;
        })).orElseThrow();
    }

    private static Side facing(MachineBlock block, BlockState state, Side side) { return block.led(state, side).getFirst().side(); }
}
