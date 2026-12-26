package subvoid.mod.places;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;

/** What a building looks like from outside, before anyone came close enough for it to be built. */
public final class Outline {
    /** Takes the parts of it. */
    public interface Drawer {
        /**
         * The ground that the building stands on is made level.
         *
         * @param floor height of the highest block of ground
         * @param gravel whether that gets a cover of gravel
         * @param slope how many blocks around it are changed too
         * @param steepness how much higher or lower each of them may be than the one before
         */
        void ground(BoundingBox building, int floor, boolean gravel, int slope, double steepness);

        void block(BlockPos pos, BlockState state);
    }

    private static final ThreadLocal<Boolean> WANTED = ThreadLocal.withInitial(() -> false);

    private Outline() {}

    /** Plans buildings that are only looked at from outside. It leaves out the wires, which take nearly all of the time. */
    public static void plan(Runnable planning) {
        WANTED.set(true);
        try {
            planning.run();
        } finally {
            WANTED.set(false);
        }
    }

    static boolean wanted() { return WANTED.get(); }

    /** Draws everything above the ground. Pieces of other mods are left out. */
    public static void draw(List<StructurePiece> pieces, Drawer drawer) {
        for (StructurePiece piece : pieces) {
            if (piece instanceof GroundPiece ground) ground.outline(drawer);
            if (piece instanceof PartPiece part) part.outline(drawer);
        }
    }
}
