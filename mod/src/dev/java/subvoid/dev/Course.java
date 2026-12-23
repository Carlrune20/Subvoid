package subvoid.dev;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import subvoid.mod.body.Movement;
import subvoid.mod.content.Content;

/** A course for a real player on a real client, who presses keys to get through it. Each lane tries one thing. */
final class Course {
    private static final Logger LOG = LogUtils.getLogger();
    /** Milliseconds that everything takes on its way to the server, and again on the way back. */
    private static final int LAG = Integer.getInteger("subvoid.lag", 0);
    private static final int WIDTH = 4, START = 8, WALL = 5;
    static final int TICKS = 130;
    private static final InputConstants.Key LIE = InputConstants.getKey("key.keyboard.z");

    /** Where the player must be at the end, from the middle of the lane and the start of the wall. */
    private record Lane(String name, boolean crawl, Predicate<Vec3> goal) {}

    static final List<String> NAMES = List.of("two", "two-and-a-half", "three", "vent", "low-vent", "pipe", "one");
    private static final List<Lane> LANES = List.of(new Lane("two", false, at -> at.y == 2), new Lane("two-and-a-half", false, at -> at.y == 2.5), new Lane("three", false, at -> at.y < 1.5 && at.z > 0),
            new Lane("vent", false, at -> at.y == 1.5 && at.z < -1.2), new Lane("low-vent", true, at -> at.y == 0 && at.z < -1.2), new Lane("pipe", false, at -> at.y >= 4), new Lane("one", false, at -> at.y == 1));

    private static double furthest;
    /** For how many ticks the server thought that a climb went on after it was over. */
    private static int late;
    private static boolean busy, wrong, there;

    private Course() {}

    static double x(String name) { return NAMES.indexOf(name) * WIDTH + 1.5; }

    static double startZ() { return START + 0.5; }

    /** Delays everything between the client and its server. */
    static void slowDown(Minecraft mc) {
        var pipeline = mc.getConnection().getConnection().channel().pipeline();
        if (LAG <= 0 || pipeline.get("lag") != null) return;
        pipeline.addBefore("packet_handler", "lag", new ChannelDuplexHandler() {
            @Override
            public void channelRead(ChannelHandlerContext context, Object message) { context.executor().schedule(() -> context.fireChannelRead(message), LAG, TimeUnit.MILLISECONDS); }

            @Override
            public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) { context.executor().schedule(() -> context.writeAndFlush(message, promise), LAG, TimeUnit.MILLISECONDS); }
        });
        LOG.info("COURSE everything takes {} ms longer each way", LAG);
    }

    static void build(ServerLevel level, BlockPos at) {
        level.getServer().tickRateManager().setFrozen(false);
        level.setDayTime(6000);
        var stone = Content.CONCRETE.get().defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(NAMES.size() * WIDTH, -1, START + 3))) level.setBlock(pos, stone, Block.UPDATE_CLIENTS);
        for (int lane = 0; lane < NAMES.size(); lane++) {
            BlockPos from = at.offset(lane * WIDTH, 0, 0);
            int height = switch (NAMES.get(lane)) {
                case "three" -> 3;
                case "two", "two-and-a-half" -> 2;
                case "pipe" -> 4;
                case "one" -> 1;
                default -> 0;
            };
            if (height > 0) for (BlockPos pos : BlockPos.betweenClosed(from, from.offset(2, height - 1, WALL - 1))) level.setBlock(pos, stone, Block.UPDATE_CLIENTS);
            switch (NAMES.get(lane)) {
                case "two-and-a-half" -> { for (BlockPos pos : BlockPos.betweenClosed(from.above(2), from.offset(2, 2, WALL - 1))) level.setBlock(pos, Blocks.STONE_SLAB.defaultBlockState(), Block.UPDATE_CLIENTS); }
                case "vent" -> {
                    for (BlockPos pos : BlockPos.betweenClosed(from, from.offset(2, 3, WALL - 1))) level.setBlock(pos, stone, Block.UPDATE_CLIENTS);
                    // An opening one block high, half a block above the first.
                    for (int z = 0; z < WALL; z++) {
                        level.setBlock(from.offset(1, 1, z), Blocks.STONE_SLAB.defaultBlockState(), Block.UPDATE_CLIENTS);
                        level.setBlock(from.offset(1, 2, z), Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP), Block.UPDATE_CLIENTS);
                    }
                }
                case "low-vent" -> {
                    for (BlockPos pos : BlockPos.betweenClosed(from, from.offset(2, 2, WALL - 1))) level.setBlock(pos, stone, Block.UPDATE_CLIENTS);
                    for (int z = 0; z < WALL; z++) level.setBlock(from.offset(1, 0, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                case "pipe" -> { for (int y = 0; y < 5; y++) level.setBlock(from.offset(1, y, WALL), Content.PIPE.get().defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y), Block.UPDATE_CLIENTS); }
                default -> {}
            }
        }
    }

    /** Presses the keys for one lane. */
    static void run(Minecraft mc, ServerPlayer player, String name, int left, BlockPos at) {
        Options keys = mc.options;
        Lane lane = LANES.get(NAMES.indexOf(name));
        boolean go = left < TICKS - 35 && left > 12;
        if (left == TICKS - 5) {
            mc.getSingleplayerServer().execute(() -> {
                player.setGameMode(GameType.SURVIVAL);
                player.removeAllEffects();
                player.setHealth(player.getMaxHealth());
            });
            furthest = late = 0;
            busy = wrong = there = false;
        }
        if (left == TICKS - 36 && lane.crawl) KeyMapping.click(LIE);
        // Stops soon after the edge.
        if (left < TICKS - 35 && mc.player.getZ() < at.getZ() + WALL - 1.5) there = true;
        go &= !there;
        keys.keyUp.setDown(go);
        keys.keyJump.setDown(go && !lane.crawl);
        if (go) {
            busy |= Movement.handsBusy(player);
            if (Movement.climbing(player) && !Movement.climbing(mc.player)) late++;
            furthest = Math.max(furthest, mc.player.position().distanceTo(player.position()));
            // The game puts a player back by moving them against their will.
            if (mc.player.getZ() - mc.player.zo > 0.3) wrong = true;
        }
        if (left == 2) {
            Vec3 here = mc.player.position().subtract(at.getX() + NAMES.indexOf(name) * WIDTH + 1.5, at.getY(), at.getZ() + WALL);
            boolean agree = mc.player.position().distanceTo(player.position()) < 0.01 && mc.player.getPose() == player.getPose();
            LOG.info("COURSE {} {}: ends at {} {}, server agrees {}, hands were busy {} and {} ticks late, apart by up to {}, pulled back {}, health {}", lane.goal.test(here) && agree && !wrong ? "PASS" : "FAIL", name,
                    here, mc.player.getPose(), agree, busy, late, "%.2f".formatted(furthest), wrong, player.getHealth());
            if (Movement.prone(mc.player)) KeyMapping.click(LIE);
        }
    }
}
