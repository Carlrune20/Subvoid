package subvoid.mod.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A bare pipe. It is thin enough that people who hug it have their feet in its block, which is what makes a ladder in Minecraft. */
public final class Pipe extends RotatedPillarBlock {
    private static final VoxelShape X = box(0, 6, 6, 16, 10, 10), Y = box(6, 0, 6, 10, 16, 10), Z = box(6, 6, 0, 10, 10, 16);

    public Pipe(Properties properties) { super(properties); }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(AXIS)) {
            case X -> X;
            case Y -> Y;
            case Z -> Z;
        };
    }

    @Override public boolean isLadder(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) { return state.getValue(AXIS) == Direction.Axis.Y; }
}
