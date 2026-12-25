package subvoid.mod.content;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Port;
import subvoid.api.Side;
import subvoid.mod.Convert;

/** Turns things about an axis, clockwise for someone who looks at the front of it. */
final class Turn {
    /** What says which way a block stands. The rest of its state does not change when it turns. */
    private static final Set<Property<?>> WAYS = Set.of(BlockStateProperties.FACING, BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.FACING_HOPPER, BlockStateProperties.AXIS,
            BlockStateProperties.HORIZONTAL_AXIS, BlockStateProperties.ATTACH_FACE, BlockStateProperties.HALF, BlockStateProperties.SLAB_TYPE, BlockStateProperties.STAIRS_SHAPE,
            BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH, BlockStateProperties.WEST, BlockStateProperties.UP, BlockStateProperties.DOWN);
    private static final Vec3 MIDDLE = new Vec3(0.5, 0.5, 0.5);

    private Turn() {}

    static Vec3 point(Vec3 point, Direction axis, double degrees) {
        Vec3 front = Vec3.atLowerCornerOf(axis.getNormal()), along = front.scale(front.dot(point));
        double angle = Math.toRadians(degrees);
        return along.add(point.subtract(along).scale(Math.cos(angle))).subtract(front.cross(point).scale(Math.sin(angle)));
    }

    static BlockPos block(BlockPos at, Direction axis, int quarters) { return Convert.pos(Convert.key(at).about(Convert.side(axis), quarters)); }

    /**
     * How a block stands after a turn, or null if it cannot stand that way, like a ladder on its side.
     *
     * <p>About a vertical axis every block knows the answer. For the others this looks for the state with the right shape.
     */
    static @Nullable BlockState state(Level level, BlockState state, Direction axis, int quarters) {
        int turns = Math.floorMod(quarters, 4);
        if (turns == 0) return state;
        if (axis.getAxis() == Direction.Axis.Y) return state.rotate(level, BlockPos.ZERO, Rotation.values()[axis == Direction.UP ? turns : 4 - turns]);
        VoxelShape shape = turned(shape(state), axis, turns);
        List<BlockState> fits = state.getBlock().getStateDefinition().getPossibleStates().stream()
                .filter(other -> state.getProperties().stream().allMatch(p -> WAYS.contains(p) || state.getValue(p).equals(other.getValue(p))))
                .filter(other -> !Shapes.joinIsNotEmpty(shape, shape(other), BooleanOp.NOT_SAME) && portsFit(state, other, axis, turns)).toList();
        if (fits.size() < 2) return fits.isEmpty() ? null : fits.getFirst();
        // Several look alike from outside, so the front decides. A furnace has no way to stand with its front up.
        return fits.stream().filter(other -> frontFits(state, other, axis, turns)).findFirst()
                .orElse(state.hasProperty(BlockStateProperties.ATTACH_FACE) ? fits.getFirst() : null);
    }

    private static VoxelShape shape(BlockState state) { return state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO); }

    private static VoxelShape turned(VoxelShape shape, Direction axis, int quarters) {
        return shape.toAabbs().stream().map(box -> Shapes.create(new AABB(point(box.getMinPosition().subtract(MIDDLE), axis, quarters * 90).add(MIDDLE),
                point(box.getMaxPosition().subtract(MIDDLE), axis, quarters * 90).add(MIDDLE)))).reduce(Shapes.empty(), Shapes::or);
    }

    private static boolean frontFits(BlockState from, BlockState to, Direction axis, int quarters) {
        for (Property<?> property : from.getProperties()) {
            if (from.getValue(property) instanceof Direction front && to.getValue(property) != turned(front, axis, quarters)) return false;
            if (from.getValue(property) instanceof Direction.Axis way
                    && to.getValue(property) != turned(Direction.fromAxisAndDirection(way, Direction.AxisDirection.POSITIVE), axis, quarters).getAxis()) return false;
        }
        return true;
    }

    private static Direction turned(Direction side, Direction axis, int quarters) { return Direction.from3DDataValue(Convert.side(side).about(Convert.side(axis), quarters).ordinal()); }

    /** Whether wires on the ports would still reach them. */
    private static boolean portsFit(BlockState from, BlockState to, Direction axis, int quarters) {
        if (!(from.getBlock() instanceof MachineBlock machine)) return true;
        Side front = Convert.side(axis);
        Set<Object> wanted = new HashSet<>(), found = new HashSet<>();
        BlockKey here = new BlockKey(0, 0, 0);
        // Shafts sit in the middle of a side, and the ends of one are alike.
        for (Port port : machine.ports(from)) wanted.add(port.bus() == Bus.ROTATION ? port.side().about(front, quarters) : List.of(port.name(), port.cell(here).about(front, quarters)));
        for (Port port : machine.ports(to)) found.add(port.bus() == Bus.ROTATION ? port.side() : List.of(port.name(), port.cell(here)));
        return wanted.equals(found);
    }
}
