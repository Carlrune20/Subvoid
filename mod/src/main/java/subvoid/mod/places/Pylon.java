package subvoid.mod.places;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.DeferredBlock;
import subvoid.mod.content.Bars;
import subvoid.mod.content.HighVoltage;

/**
 * A tower for high-voltage cables, block by block. Zero is the middle of its foot, on the height where its legs begin. Its arms run along x.
 *
 * @param blocks without the footings and what is between them and the ground
 * @param clamps where its cables go, from the west to the east
 * @param peaks where the wires against lightning go
 * @param feet the places of its legs
 * @param height of the lowest clamp
 */
public record Pylon(Map<BlockPos, BlockState> blocks, List<BlockPos> clamps, List<BlockPos> peaks, List<BlockPos> feet, int height) {
    /** The shapes that there are. */
    public enum Kind {
        /** A wide head on a V, with three cables side by side. */
        PORTAL,
        /** Two pairs of arms, with four cables. */
        DOUBLE
    }

    /** Blocks from the middle to a leg, and how much higher a tower can be than usual. */
    static final int HALF = 5, STEP = 10, TALLEST = 2 * STEP;
    /** The farthest that anything of it is from its middle, to the side. */
    static final int REACH = 9;

    /** From the middle to a leg above the first step. */
    private static final int BODY = 4;

    private static final Map<List<Object>, Pylon> KNOWN = new java.util.concurrent.ConcurrentHashMap<>();

    /** @param extra how much longer its legs are, in steps of {@link #STEP} */
    public static Pylon of(Kind kind, int extra) { return KNOWN.computeIfAbsent(List.of(kind, extra), key -> new Draft(extra).draw(kind)); }

    /** The same with arms along z. */
    @SuppressWarnings("deprecation")
    Pylon turned() {
        Map<BlockPos, BlockState> turned = new HashMap<>();
        blocks.forEach((at, state) -> turned.put(at.rotate(Rotation.CLOCKWISE_90), state.rotate(Rotation.CLOCKWISE_90)));
        return new Pylon(turned, turned(clamps), turned(peaks), turned(feet), height);
    }

    private static List<BlockPos> turned(List<BlockPos> all) { return all.stream().map(at -> at.rotate(Rotation.CLOCKWISE_90)).toList(); }

    private static final class Draft {
        private final Map<BlockPos, BlockState> blocks = new HashMap<>();
        private final int extra;

        Draft(int extra) { this.extra = extra; }

        Pylon draw(Kind kind) {
            for (int i = 0; i < extra; i += STEP) cage(i - extra, HALF);
            // They lean in, so they step toward the middle on the way up
            legs(0, 3, HALF);
            legs(4, 8, BODY);
            ring(8, BODY);
            // The feet stand free below an upside-down V
            sides(-BODY, 4);
            sides(BODY, 4);
            legs(9, 15, 3);
            cross(9, 3);
            ring(15, 3);
            legs(16, 20, 2);
            cross(16, 2);
            ring(20, 2);
            List<BlockPos> clamps, peaks;
            if (kind == Kind.PORTAL) {
                clamps = List.of(hang(-9, 27, 3, HighVoltage.GLASS_INSULATOR), hang(0, 27, 3, HighVoltage.GLASS_INSULATOR), hang(9, 27, 3, HighVoltage.GLASS_INSULATOR));
                peaks = portal();
            } else {
                legs(20, 24, 2);
                cross(20, 2);
                ring(24, 2);
                legs(25, 31, 1);
                for (int y = 25; y < 31; y += 2) {
                    cross(y, 1);
                    ring(y + 2, 1);
                }
                for (int y = 32; y <= 34; y++) strut(0, y, 0);
                for (int side = -1; side <= 1; side += 2) {
                    arm(side, 2, 20, 8, 4);
                    arm(side, 1, 27, 6, 4);
                    light(side * 8, 21, side < 0 ? HighVoltage.GREEN_LIGHT : HighVoltage.AMBER_LIGHT);
                    light(side * 6, 28, side < 0 ? HighVoltage.GREEN_LIGHT : HighVoltage.AMBER_LIGHT);
                }
                light(0, 35, HighVoltage.RED_LIGHT);
                clamps = List.of(hang(-8, 19, 3, HighVoltage.GLASS_INSULATOR), hang(-6, 26, 3, HighVoltage.GLASS_INSULATOR), hang(6, 26, 3, HighVoltage.GLASS_INSULATOR), hang(8, 19, 3, HighVoltage.GLASS_INSULATOR));
                peaks = List.of(new BlockPos(0, 34, 0));
            }
            List<BlockPos> feet = List.of(new BlockPos(-HALF, 0, -HALF), new BlockPos(HALF, 0, -HALF), new BlockPos(-HALF, 0, HALF), new BlockPos(HALF, 0, HALF));
            Map<BlockPos, BlockState> raised = new HashMap<>();
            blocks.forEach((at, state) -> raised.put(at.above(extra), state));
            return new Pylon(Map.copyOf(raised), up(clamps), up(peaks), feet, up(clamps).stream().mapToInt(Vec3i::getY).min().orElseThrow());
        }

        private List<BlockPos> up(List<BlockPos> all) { return all.stream().map(at -> at.above(extra)).toList(); }

        /** The head: a V that carries a beam with two horns. */
        private List<BlockPos> portal() {
            for (int side = -1; side <= 1; side += 2) for (int z = -1; z <= 1; z += 2) {
                int[] outer = {3, 3, 4, 4, 4, 5, 5}, inner = {0, 1, 2, 2, 3, 3, 4};
                for (int i = 0; i < outer.length; i++) {
                    strut(side * outer[i], 21 + i, z);
                    strut(side * inner[i], 21 + i, z);
                }
                brace(side * 3, 23, z, Bars.Way.X);
                brace(side * 4, 26, z, Bars.Way.X);
                // The beam, and slopes at its ends
                for (int x = 0; x <= 7; x++) strut(side * x, 28, z);
                for (int x = 0; x <= 6; x++) strut(side * x, 30, z);
                strut(side * 7, 29, z);
                for (int x = 1; x < 7; x += 2) brace(side * x, 29, z, Bars.Way.X_CROSS);
                strut(side * 6, 31, z);
            }
            for (int side = -1; side <= 1; side += 2) {
                for (int y = 32; y <= 35; y++) strut(side * 6, y, 0);
                strut(side * 8, 28, 0);
                strut(side * 9, 28, 0);
                strut(side * 7, 30, 0);
                brace(side * 3, 30, 0, Bars.Way.Z);
                brace(side * 5, 28, 0, Bars.Way.Z);
                light(side * 6, 36, HighVoltage.AMBER_LIGHT);
                light(side * 9, 29, side < 0 ? HighVoltage.AMBER_LIGHT : HighVoltage.GREEN_LIGHT);
            }
            strut(0, 28, 0);
            brace(0, 30, 0, Bars.Way.Z);
            return List.of(new BlockPos(-6, 35, 0), new BlockPos(6, 35, 0));
        }

        /** One arm: two bars below that meet at its tip, and one above that comes down to it. */
        private void arm(int side, int from, int y, int to, int rise) {
            for (int x = from + 1; x < to; x++) {
                int z = x < to - 1 ? 1 : 0;
                strut(side * x, y, z);
                strut(side * x, y, -z);
                strut(side * x, y + Math.round((float) rise * (to - x) / (to - from)), 0);
            }
            strut(side * to, y, 0);
        }

        private BlockPos hang(int x, int y, int length, DeferredBlock<HighVoltage.Held> insulator) {
            for (int i = 0; i < length; i++) blocks.put(new BlockPos(x, y - i, 0), insulator.get().defaultBlockState().setValue(HighVoltage.Held.FACING, Direction.DOWN));
            BlockPos clamp = new BlockPos(x, y - length, 0);
            blocks.put(clamp, HighVoltage.CLAMP.get().defaultBlockState().setValue(HighVoltage.Held.FACING, Direction.DOWN));
            return clamp;
        }

        private void light(int x, int y, DeferredBlock<HighVoltage.Held> light) { blocks.put(new BlockPos(x, y, 0), light.get().defaultBlockState()); }

        // Parts of the body

        private void strut(int x, int y, int z) { blocks.put(new BlockPos(x, y, z), HighVoltage.STRUT.get().defaultBlockState()); }

        private void brace(int x, int y, int z, Bars.Way way) {
            BlockPos at = new BlockPos(x, y, z);
            BlockState there = blocks.get(at);
            if (there != null && there.is((Block) HighVoltage.STRUT.get())) return;
            Bars.Way both = there != null && there.hasProperty(Bars.Brace.WAY) ? Bars.Way.both(there.getValue(Bars.Brace.WAY), way) : null;
            blocks.put(at, HighVoltage.BRACE.get().defaultBlockState().setValue(Bars.Brace.WAY, both != null ? both : way));
        }

        /** One that goes up along a side. @param rise 1 if it goes up toward higher numbers */
        private void brace(int x, int y, int z, boolean along, int rise) { brace(x, y, z, along ? Bars.Way.along(1, rise, 0) : Bars.Way.along(0, rise, 1)); }

        /** Half of an upside-down V on each of the four sides, from a foot to the middle. @param from -4 or 4 */
        private void sides(int from, int y) {
            int toward = -Integer.signum(from);
            for (int i = 1; i < BODY; i++) for (int side = -BODY; side <= BODY; side += 2 * BODY) {
                int u = from + toward * i;
                brace(u, y + i, side, true, toward);
                brace(side, y + i, u, false, toward);
            }
        }

        private void legs(int from, int to, int half) { for (int y = from; y <= to; y++) for (int x = -half; x <= half; x += 2 * half) for (int z = -half; z <= half; z += 2 * half) strut(x, y, z); }

        private void ring(int y, int half) {
            for (int i = -half; i <= half; i++) for (int side = -half; side <= half; side += 2 * half) {
                strut(i, y, side);
                strut(side, y, i);
            }
        }

        /** An X on each side, as high as it is wide. */
        private void cross(int y, int half) {
            for (int i = 1; i < 2 * half; i++) for (int side = -half; side <= half; side += 2 * half) {
                brace(-half + i, y + i, side, true, 1);
                brace(half - i, y + i, side, true, -1);
                brace(side, y + i, -half + i, false, 1);
                brace(side, y + i, half - i, false, -1);
            }
        }

        private void cage(int y, int half) {
            legs(y, y + 2 * half, half);
            cross(y, half);
            ring(y + 2 * half, half);
        }
    }
}
