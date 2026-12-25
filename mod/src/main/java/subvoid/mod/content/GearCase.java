package subvoid.mod.content;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Gear;
import subvoid.api.GearTrain;
import subvoid.api.NineShafts;

/** The nine-shaft gearbox. Turning comes in at the back in the middle, and leaves at the front at the speed that its gears make. */
public final class GearCase extends Gearbox {
    /** Middle of the gears at the back and in front, from the open side, in pixels. */
    private static final double[] DEPTHS = {10.4, 4.6};
    /** Where shafts start and end, and where the two in the middle meet. */
    public static final double FRONT = 1.4, BACK = 14, MEET = 7.5;
    private static final double THICKNESS = 4;
    /** How much closer to the front of a shaft a look has to be than to its back, in pixels. */
    private static final double CLEARLY = 0.3;

    GearCase(BlockPos pos, BlockState state) { super(pos, state, NineShafts.PLACES, NineShafts.GEARS); }

    // Where the shafts are, with the block facing north

    /** The left of someone who looks in is at the high end. */
    public static double x(int place) { return 8 + (1 - place % NineShafts.ROW) * SPACING; }

    public static double y(int place) { return 8 + (1 - place / NineShafts.ROW) * SPACING; }

    public static double z(int gear) { return DEPTHS[gear % NineShafts.LAYERS]; }

    @Override Set<Direction> built() { return EnumSet.complementOf(EnumSet.of(Direction.NORTH)); }
    @Override GearTrain train(Gear[] gears) { return NineShafts.train(gears, chains()::on); }
    @Override int turns(int gear) { return NineShafts.shaft(gear); }
    @Override Vec3 middle(int gear) { return new Vec3(x(place(gear)), y(place(gear)), z(gear)); }
    @Override public String port(int number) { return NineShafts.port(number); }
    @Override public int named(String name) { return NineShafts.named(name); }
    @Override public Direction.Axis axle(int number) { return front().getAxis(); }
    @Override GearTrain.Layout parse(String text) { return NineShafts.parse(text); }
    @Override boolean room(Gear[] gears, int at, Gear.Size size) { return NineShafts.room(gears, at, size); }
    @Override boolean fixed(int place) { return place == NineShafts.MIDDLE; }
    @Override public int place(int gear) { return gear / NineShafts.LAYERS; }

    /** Other gears in the same layer can be in the way. The chain is as wide as the wheels at its ends. */
    @Override
    public boolean crowded(int from, int to) {
        double x = x(place(from)), y = y(place(from)), dx = x(place(to)) - x, dy = y(place(to)) - y, square = dx * dx + dy * dy, wide = Math.max(gear(from).radius(), gear(to).radius()) * 16;
        for (int place = 0; place < NineShafts.PLACES; place++) {
            int gear = NineShafts.gear(place, from % NineShafts.LAYERS);
            if (gear == from || gear == to || gear(gear) == null) continue;
            double part = ((x(place) - x) * dx + (y(place) - y) * dy) / square;
            if (part > 0 && part < 1 && Math.hypot(x + part * dx - x(place), y + part * dy - y(place)) < wide + gear(gear).radius() * 16) return true;
        }
        return false;
    }

    @Override
    @Nullable Pick pick(Vec3 from, Vec3 point) {
        Vec3 way = point.subtract(from);
        // Only through the open side.
        if (way.z < 1e-3 || Math.abs(point.z) > 0.01) return null;
        for (int layer = NineShafts.LAYERS - 1; layer >= 0; layer--) {
            Vec3 at = at(point, way, DEPTHS[layer] - THICKNESS / 2);
            for (int place = 0; place < NineShafts.PLACES; place++) {
                int gear = NineShafts.gear(place, layer);
                if (gear(gear) != null && Math.hypot(at.x - x(place), at.y - y(place)) < gear(gear).gear.size().teeth * SPACING / Gear.BESIDE) return new Pick(place, gear);
            }
        }
        // Then the nearest shaft, or the nearest hole in the back.
        Pick best = null;
        double least = SPACING / 2;
        for (int place = 0; place < NineShafts.PLACES; place++) for (int layer = 0; layer < (shaft(place) ? NineShafts.LAYERS : 1); layer++) {
            double off = shaft(place) ? distance(point, way, place, layer == 0 ? MEET : FRONT, layer == 0 ? BACK : MEET) + layer * CLEARLY : distance(point, way, place, BACK, BACK);
            if (off >= least) continue;
            least = off;
            best = new Pick(place, NineShafts.gear(place, layer));
        }
        return best;
    }

    private static Vec3 at(Vec3 point, Vec3 way, double z) { return point.add(way.scale((z - point.z) / way.z)); }

    /** How close a look comes to part of a shaft. */
    private static double distance(Vec3 point, Vec3 way, int place, double front, double back) {
        Vec3 start = at(point, way, 0);
        double x = start.x - x(place), y = start.y - y(place), dx = way.x / way.z, dy = way.y / way.z, turn = dx * dx + dy * dy;
        double z = Math.clamp(turn < 1e-9 ? back : -(x * dx + y * dy) / turn, front, back);
        return Math.hypot(x + dx * z, y + dy * z);
    }

    @Override
    public AABB outline(Pick pick, boolean shaft) {
        double x = x(pick.place()), y = y(pick.place());
        if (shaft) return new AABB(x, y, FRONT, x, y, BACK).inflate(0.7, 0.7, 0);
        int gear = gear(pick.gear()) != null || taken(pick) < 0 ? pick.gear() : taken(pick);
        double radius = gear(gear) == null ? 1.2 : gear(gear).gear.size().teeth * SPACING / Gear.BESIDE;
        return new AABB(x, y, z(gear), x, y, z(gear)).inflate(radius, radius, THICKNESS / 2 - 0.3);
    }

    /** Speed of the shaft at the front, above 0 if it is clockwise from behind, and load. */
    @Override protected String state() { return String.format(Locale.ROOT, "%.0f %.0f", Machines.clockwise(turning("front"), front()), turning("front").effort() * 100); }
}
