package subvoid.mod.content;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.CornerShafts;
import subvoid.api.Gear;
import subvoid.api.GearTrain;
import subvoid.api.Port;
import subvoid.api.Side;
import subvoid.mod.Convert;

/** A gearbox that is open at the front and back. A gear on each of its other four sides turns those next to it, around the corner. */
public final class CornerGearbox extends Gearbox {
    /** Thickness of its gears, in pixels, and how deep the teeth of two that meet go into each other. */
    public static final double THICKNESS = 2;
    private static final double OVERLAP = 0.5;
    /** How far shafts reach out from the middle, a little past the sides. */
    public static final double EDGE = 8.05;
    private final List<Side> ways;

    CornerGearbox(BlockPos pos, BlockState state) {
        super(pos, state, CornerShafts.PLACES, CornerShafts.PLACES);
        ways = CornerShafts.SIDES.stream().map(name -> ports().stream().filter(port -> port.name().equals(name)).map(Port::side).findFirst().orElseThrow()).toList();
    }

    @Override Set<Direction> built() { return EnumSet.complementOf(EnumSet.of(Direction.NORTH, Direction.SOUTH)); }
    @Override GearTrain train(Gear[] gears) { return CornerShafts.train(gears, ways); }
    @Override GearTrain.Layout parse(String text) { return CornerShafts.parse(text); }
    @Override boolean room(Gear[] gears, int at, Gear.Size size) { return CornerShafts.room(gears, at, size); }
    @Override public int place(int gear) { return gear; }
    @Override int turns(int gear) { return gear; }
    @Override public String port(int number) { return CornerShafts.SIDES.get(number); }
    @Override public int named(String name) { return CornerShafts.SIDES.indexOf(name); }
    @Override public Direction.Axis axle(int number) { return Convert.axis(way(number)); }

    @Override
    Vec3 middle(int gear) {
        double depth = depth(gear);
        return switch (gear) {
            case 0 -> new Vec3(8, 8 + depth, 8);
            case 1 -> new Vec3(8 - depth, 8, 8);
            case 2 -> new Vec3(8, 8 - depth, 8);
            default -> new Vec3(8 + depth, 8, 8);
        };
    }

    /** Where this side really is. */
    public Side way(int place) { return ways.get(place); }

    /** How far the middle of a gear is from the middle of the block, in pixels. That depends on the gears beside it. */
    public double depth(int place) {
        LooseGear before = gear((place + 3) % CornerShafts.PLACES), after = gear((place + 1) % CornerShafts.PLACES), beside = before != null ? before : after != null ? after : gear(place);
        int teeth = beside == null ? Gear.Size.LARGE.teeth : beside.gear.size().teeth;
        return teeth * SPACING / Gear.BESIDE + THICKNESS / 2 - OVERLAP;
    }

    @Override
    @Nullable Pick pick(Vec3 from, Vec3 point) {
        Vec3 way = point.subtract(from);
        // Only through one of the two open sides.
        if (!(Math.abs(point.z) < 0.01 && way.z > 1e-3) && !(Math.abs(point.z - 16) < 0.01 && way.z < -1e-3)) return null;
        Vec3 at = point.add(way.scale((8 - point.z) / way.z));
        double x = at.x - 8, y = at.y - 8;
        if (Math.max(Math.abs(x), Math.abs(y)) > 8) return null;
        int side = Math.abs(y) >= Math.abs(x) ? y > 0 ? 0 : 2 : x < 0 ? 1 : 3;
        return new Pick(side, side);
    }

    @Override
    public AABB outline(Pick pick, boolean shaft) {
        int side = pick.place();
        double depth = depth(side), out = shaft ? EDGE : depth + THICKNESS / 2, in = shaft ? depth : depth - THICKNESS / 2;
        double radius = shaft ? 0.8 : gear(side) == null ? 1.4 : gear(side).gear.size().teeth * SPACING / Gear.BESIDE;
        return switch (side) {
            case 0 -> new AABB(8 - radius, 8 + in, 8 - radius, 8 + radius, 8 + out, 8 + radius);
            case 1 -> new AABB(8 - out, 8 - radius, 8 - radius, 8 - in, 8 + radius, 8 + radius);
            case 2 -> new AABB(8 - radius, 8 - out, 8 - radius, 8 + radius, 8 - in, 8 + radius);
            default -> new AABB(8 + in, 8 - radius, 8 - radius, 8 + out, 8 + radius, 8 + radius);
        };
    }

    @Override public Set<String> settingNames() { return Set.of("gears", OPEN, Chains.SETTING); }
}
