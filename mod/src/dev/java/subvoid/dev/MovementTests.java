package subvoid.dev;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;
import subvoid.mod.body.Movement;
import subvoid.mod.content.Content;

/** The rules for lying down and climbing. {@link Course} tries them with a real client. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class MovementTests {
    private static final BlockPos WALL = new BlockPos(5, 2, 4);

    private MovementTests() {}

    /** Someone in the air next to the wall, with their feet this high above the floor. */
    private static ServerPlayer facingWall(GameTestHelper t, double height) {
        ServerPlayer player = BodyTests.player(t);
        Vec3 at = t.absoluteVec(new Vec3(WALL.getX() + 0.5, WALL.getY() + height, WALL.getZ() + 1.31));
        player.moveTo(at.x, at.y, at.z, 180, 0);
        player.setOnGround(false);
        return player;
    }

    private static void wall(GameTestHelper t, int height) { for (int x = -1; x <= 1; x++) for (int y = 0; y < height; y++) for (int z = -1; z <= 0; z++) t.setBlock(WALL.offset(x, y, z), Content.CONCRETE.get()); }

    @GameTest(template = "empty")
    public static void ledgesAreFoundOnlyInReach(GameTestHelper t) {
        ServerPlayer player = facingWall(t, 1.2);
        t.assertTrue(Movement.ledge(player).isEmpty(), "A ledge in thin air");
        wall(t, 2);
        var ledge = Movement.ledge(player);
        t.assertTrue(ledge.isPresent() && !ledge.get().low() && Math.abs(ledge.get().to().y - t.absolutePos(WALL).getY() - 2) < 0.05, "Two blocks: " + ledge);
        t.setBlock(WALL.above(3), Content.CONCRETE.get());
        t.assertTrue(Movement.ledge(player).map(Movement.Ledge::low).orElse(false), "With a low ceiling: " + Movement.ledge(player));
        t.setBlock(WALL.above(2), Content.CONCRETE.get());
        t.assertTrue(Movement.ledge(player).isEmpty(), "A wall without a ledge: " + Movement.ledge(player));
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void lyingPeopleFitThroughLowGaps(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        t.assertTrue(Movement.lie(player, true), "Cannot lie down");
        player.doTick();
        t.assertTrue(player.getBbHeight() < 0.7, "Lies " + player.getBbHeight() + " high");
        t.setBlock(BodyTests.PLACE.above(), Content.CONCRETE.get());
        Movement.lie(player, false);
        player.doTick();
        t.assertTrue(player.getBbHeight() < 0.7, "Stands up into the ceiling");
        t.setBlock(BodyTests.PLACE.above(), Blocks.AIR);
        player.doTick();
        t.assertTrue(player.getBbHeight() > 1.7, "Does not get up");
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyUprightPipesCanBeClimbed(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        t.setBlock(BodyTests.PLACE, Content.PIPE.get().defaultBlockState());
        t.assertTrue(player.onClimbable(), "Cannot climb the pipe");
        t.setBlock(BodyTests.PLACE, Content.PIPE.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        // The game only looks at the block again when someone comes to it.
        Vec3 at = player.position();
        player.setPos(at.add(1, 0, 0));
        player.setPos(at);
        t.assertTrue(!player.onClimbable(), "Climbs a pipe that lies down");
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void climbersCannotUseTheirHands(GameTestHelper t) {
        wall(t, 2);
        ServerPlayer player = facingWall(t, 1.2);
        t.assertTrue(!Movement.handsBusy(player), "Busy too early");
        Movement.Ledge ledge = Movement.ledge(player).orElseThrow();
        Movement.climb(player, ledge, Movement.climbTicks(player, player.position(), ledge));
        t.assertTrue(Movement.handsBusy(player), "Hands are free");
        player.setPos(ledge.to());
        player.doTick();
        t.assertTrue(!Movement.handsBusy(player), "Still busy at the top");
        BodyTests.leave(player);
        t.succeed();
    }
}
