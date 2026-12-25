package subvoid.mod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import subvoid.api.BlockKey;
import subvoid.api.Cell;
import subvoid.api.CellBox;
import subvoid.api.Side;

/** Converts between Minecraft's types and the plain ones in the api module. */
public final class Convert {
    private Convert() {}

    public static BlockKey key(BlockPos pos) { return new BlockKey(pos.getX(), pos.getY(), pos.getZ()); }

    public static BlockPos pos(BlockKey key) { return new BlockPos(key.x(), key.y(), key.z()); }

    public static Direction direction(Side side) { return Direction.from3DDataValue(side.ordinal()); }

    public static Side side(Direction direction) { return Side.of(direction.ordinal()); }

    public static Direction.Axis axis(Side side) { return Direction.from3DDataValue(side.ordinal()).getAxis(); }

    /** The cells that fill one block. */
    public static CellBox cells(BlockPos pos) {
        int x = pos.getX() * Cell.PER_BLOCK, y = pos.getY() * Cell.PER_BLOCK, z = pos.getZ() * Cell.PER_BLOCK;
        return new CellBox(x, y, z, x + Cell.PER_BLOCK, y + Cell.PER_BLOCK, z + Cell.PER_BLOCK);
    }
}
