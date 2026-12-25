package subvoid.dev;

import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Building;
import subvoid.mod.content.StorageCrate;

/** Blocks for walls, floors and containers. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class BuildingTests {
    private static final BlockPos AT = new BlockPos(8, 3, 8);

    private BuildingTests() {}

    /** Puts a block down like a player does, on this side of another block. */
    private static void put(GameTestHelper t, ServerPlayer player, Block block, BlockPos against, Direction side) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(block));
        // So that a door they click does not open.
        player.setShiftKeyDown(true);
        click(t, player, against, side);
        player.setShiftKeyDown(false);
        t.assertTrue(t.getBlockState(against.relative(side)).is(block), block + " was not put at " + against.relative(side));
    }

    private static void click(GameTestHelper t, ServerPlayer player, BlockPos at, Direction side) {
        BlockPos pos = t.absolutePos(at);
        Vec3 where = pos.getCenter().add(Vec3.atLowerCornerOf(side.getNormal()).scale(0.5));
        player.gameMode.useItemOn(player, t.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(where, side, pos, false));
    }

    private static ServerPlayer north(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Vec3 at = t.absoluteVec(AT.south(3).getBottomCenter());
        player.moveTo(at.x, at.y, at.z, 180, 0);
        return player;
    }

    private static void reaches(GameTestHelper t, BlockPos at, Direction... sides) {
        BlockState state = t.getBlockState(at);
        List<Direction> open = Stream.of(Direction.values()).filter(side -> state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))).toList();
        t.assertTrue(open.size() == sides.length && open.containsAll(List.of(sides)), "It reaches " + open + ", not " + List.of(sides));
    }

    @GameTest(template = "empty")
    public static void ductsBendTowardEachOther(GameTestHelper t) {
        ServerPlayer player = north(t);
        t.setBlock(AT.north(), Building.BOLTED_PLATE.get());
        Block duct = Building.VENT_DUCT.get();
        put(t, player, duct, AT.north(), Direction.SOUTH);
        reaches(t, AT, Direction.NORTH, Direction.SOUTH);
        put(t, player, duct, AT, Direction.SOUTH);
        put(t, player, duct, AT.south(), Direction.EAST);
        // The end of the first two became a bend, and what was put on goes straight on.
        reaches(t, AT, Direction.NORTH, Direction.SOUTH);
        reaches(t, AT.south(), Direction.NORTH, Direction.EAST);
        reaches(t, AT.south().east(), Direction.WEST, Direction.EAST);
        put(t, player, duct, AT.south(), Direction.UP);
        reaches(t, AT.south(), Direction.NORTH, Direction.EAST, Direction.UP);
        // A pipe is something else.
        put(t, player, Building.HEAVY_PIPE.get(), AT.south(), Direction.WEST);
        reaches(t, AT.south(), Direction.NORTH, Direction.EAST, Direction.UP);
        t.setBlock(AT.south().above(), Blocks.AIR);
        reaches(t, AT.south(), Direction.NORTH, Direction.EAST);
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void pillarsHaveOneFootAndOneHead(GameTestHelper t) {
        ServerPlayer player = north(t);
        for (Block block : List.of(Building.CONCRETE_PILLAR.get(), Building.RETAINING_WALL.get(), Building.OLIVE_CONTAINER.get())) {
            for (int i = 0; i < 3; i++) t.setBlock(AT.above(i), Blocks.AIR);
            t.setBlock(AT.below(), Building.RAW_CONCRETE.get());
            for (int i = 0; i < 3; i++) put(t, player, block, AT.above(i - 1), Direction.UP);
            for (int i = 0; i < 3; i++) {
                BlockState state = t.getBlockState(AT.above(i));
                t.assertTrue(state.getValue(BlockStateProperties.DOWN) == i > 0 && state.getValue(BlockStateProperties.UP) == i < 2, i + ": " + state);
            }
        }
        BodyTests.leave(player);
        t.succeed();
    }

    /** Two leaves, two blocks high. */
    @GameTest(template = "empty")
    public static void containerDoorsOpenTogether(GameTestHelper t) {
        ServerPlayer player = north(t);
        Block door = Building.CONTAINER_DOOR.get();
        for (int x = 0; x < 2; x++) t.setBlock(AT.offset(x, -1, 0), Building.RAW_CONCRETE.get());
        List<BlockPos> leaves = List.of(AT, AT.above(), AT.east(), AT.east().above());
        for (BlockPos leaf : leaves) put(t, player, door, leaf.below(), Direction.UP);
        t.assertTrue(t.getBlockState(AT).getValue(BlockStateProperties.DOOR_HINGE) != t.getBlockState(AT.east()).getValue(BlockStateProperties.DOOR_HINGE), "Both have their hinges on one side");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        for (boolean open : new boolean[] {true, false}) {
            click(t, player, open ? AT : AT.east().above(), Direction.SOUTH);
            for (BlockPos leaf : leaves) t.assertTrue(t.getBlockState(leaf).getValue(BlockStateProperties.OPEN) == open, leaf + " did not follow");
            // Someone can walk through the middle.
            AABB way = new AABB(t.absolutePos(AT)).expandTowards(1, 1, 0).deflate(0.4, 0.1, 0);
            t.assertTrue(t.getLevel().noCollision(way) == open, open ? "The way is blocked" : "The way is free");
        }
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void peopleClimbThroughAnOpenHatch(GameTestHelper t) {
        ServerPlayer player = north(t);
        t.setBlock(AT, Building.FLOOR_HATCH.get());
        Vec3 inside = t.absoluteVec(AT.getBottomCenter()).add(0, 0.5, 0);
        t.assertTrue(!t.getLevel().noCollision(player.getDimensions(player.getPose()).makeBoundingBox(inside)), "A closed hatch lets people through");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        click(t, player, AT, Direction.UP);
        t.assertTrue(t.getLevel().noCollision(player.getDimensions(player.getPose()).makeBoundingBox(inside)), "An open hatch is too narrow");
        player.setPos(inside);
        t.assertTrue(player.onClimbable(), "Nobody can climb in it");
        click(t, player, AT, Direction.UP);
        t.assertTrue(t.getBlockState(AT).getValue(BlockStateProperties.OPEN), "It closed on someone");
        player.setPos(inside.add(3, 0, 0));
        click(t, player, AT, Direction.UP);
        t.assertTrue(!t.getBlockState(AT).getValue(BlockStateProperties.OPEN), "It does not close");
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void peopleFitIntoALadderCage(GameTestHelper t) {
        ServerPlayer player = north(t);
        for (int i = 0; i < 2; i++) t.setBlock(AT.above(i), Building.CAGED_LADDER.get());
        Vec3 inside = t.absoluteVec(AT.getBottomCenter()).add(0, 0, -0.05);
        t.assertTrue(t.getLevel().noCollision(player.getDimensions(player.getPose()).makeBoundingBox(inside)), "The cage is too narrow");
        player.setPos(inside);
        t.assertTrue(player.onClimbable(), "Nobody can climb it");
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void aCrateKeepsItsContentsAndDropsThem(GameTestHelper t) {
        t.setBlock(AT, Building.STORAGE_CRATE.get());
        StorageCrate crate = t.getBlockEntity(AT);
        crate.setItem(5, new ItemStack(Items.IRON_INGOT, 7));
        var saved = crate.saveWithFullMetadata(t.getLevel().registryAccess());
        crate.clearContent();
        crate.loadWithComponents(saved, t.getLevel().registryAccess());
        t.assertTrue(crate.getItem(5).getCount() == 7, "It forgot what was in it");
        t.destroyBlock(AT);
        List<ItemEntity> dropped = t.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(t.absolutePos(AT)).inflate(2), e -> e.getItem().is(Items.IRON_INGOT));
        t.assertTrue(dropped.stream().mapToInt(e -> e.getItem().getCount()).sum() == 7, "It dropped " + dropped);
        t.succeed();
    }

    /** Elevators and doors made of these blocks can turn them. */
    @GameTest(template = "empty")
    public static void allBlocksTurnAllTheWayAround(GameTestHelper t) {
        for (var holder : Building.all())
            for (BlockState state : holder.get().getStateDefinition().getPossibleStates()) {
                BlockState turned = state;
                for (int i = 0; i < 4; i++) turned = turned.rotate(t.getLevel(), BlockPos.ZERO, Rotation.CLOCKWISE_90);
                t.assertTrue(turned == state, state + " became " + turned);
            }
        t.succeed();
    }
}
