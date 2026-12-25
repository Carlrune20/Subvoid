package subvoid.dev;

import java.io.File;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import subvoid.mod.sky.Skies;

/** Pictures of the real world instead of the {@link Showcase}: {@code -Pviews=land:x,z,up,yaw,pitch,sky,time;...} */
final class Landscape {
    private static final Logger LOG = LoggerFactory.getLogger(Landscape.class);
    private static final String PREFIX = "land:", WORLD = "landscape";
    private static final long SEED = 1;
    private static final int DISTANCE = Integer.getInteger("subvoid.distance", 12), DRAWING = Integer.getInteger("subvoid.drawing", 35) * 1000, LONGEST = Integer.getInteger("subvoid.wait", 150) * 1000;

    private record View(double x, double z, double up, float yaw, float pitch, String sky, int time) {
        static View read(String text) {
            String[] parts = text.split(",");
            return new View(Double.parseDouble(parts[0]), Double.parseDouble(parts[1]), Double.parseDouble(parts[2]), Float.parseFloat(parts[3]), Float.parseFloat(parts[4]), parts[5], Integer.parseInt(parts[6]));
        }
    }

    private static final String ASKED = System.getProperty("subvoid.views", "");
    private static final List<View> VIEWS = asked() ? Arrays.stream((ASKED.substring(PREFIX.length()).split(";")[0] + ";" + ASKED.substring(PREFIX.length())).split(";")).map(View::read).toList() : List.of();
    /** The first picture always comes out empty, so the first view is taken twice. */
    private static final int EMPTY = 1_000;
    private static int view = -1;
    private static long since, drawnSince, paused;

    private Landscape() {}

    static boolean asked() { return ASKED.startsWith(PREFIX); }

    static void open(Minecraft mc) {
        mc.options.pauseOnLostFocus = false;
        mc.options.hideGui = true;
        mc.options.renderDistance().set(DISTANCE);
        var settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(SEED, true, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(Boolean.getBoolean("subvoid.vanilla") ? WorldPresets.LARGE_BIOMES : WorldPresets.NORMAL).value().createWorldDimensions(), mc.screen);
    }

    static void tick(Minecraft mc, ServerPlayer player) {
        if (view == VIEWS.size()) return;
        long now = System.currentTimeMillis();
        // Drawing takes the whole processor here, so it waits until the land is there
        if (view >= 0 && drawnSince == 0 && (now > since + LONGEST || now > since + 3000 && whole(mc))) {
            LOG.info("LANDSCAPE {}: the land was there after {} s", view, (now - since) / 1000.0);
            drawnSince = now;
            mc.levelRenderer.allChanged();
        }
        mc.noRender = drawnSince == 0 && view >= 0;
        boolean ready = drawnSince > 0 && now > drawnSince + (view == 0 ? EMPTY : DRAWING);
        if (view >= 0 && !ready) {
            if (drawnSince > 0 && now > paused + 800) pause();
            return;
        }
        if (view >= 0) {
            new File(Showcase.SHOTS).mkdirs();
            Screenshot.grab(new File(Showcase.SHOTS), "land-" + view + ".png", mc.getMainRenderTarget(), message -> {});
            LOG.info("LANDSCAPE {} after {} s with {} chunks", view, (now - since) / 1000, mc.level.getChunkSource().getLoadedChunksCount());
        }
        if (view == VIEWS.size() - 1) mc.getSingleplayerServer().executeBlocking(() -> depths(player.serverLevel(), player.blockPosition()));
        if (++view == VIEWS.size()) {
            mc.stop();
            return;
        }
        since = now;
        drawnSince = 0;
        View next = VIEWS.get(view);
        mc.getSingleplayerServer().execute(() -> {
            var level = player.serverLevel();
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            level.setDayTime(next.time);
            Skies.set(level, next.sky);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            int ground = level.getChunk((int) next.x >> 4, (int) next.z >> 4).getHeight(Heightmap.Types.MOTION_BLOCKING, (int) next.x & 15, (int) next.z & 15);
            player.teleportTo(level, next.x, ground + next.up, next.z, next.yaw, next.pitch);
            player.addEffect(new MobEffectInstance(MobEffects.LEVITATION, -1, 255, false, false));
        });
    }

    private static boolean whole(Minecraft mc) {
        int x = mc.player.chunkPosition().x, z = mc.player.chunkPosition().z;
        for (int i = -DISTANCE; i <= DISTANCE; i++) for (int j = -DISTANCE; j <= DISTANCE; j++) if (i * i + j * j < DISTANCE * DISTANCE && mc.level.getChunkSource().getChunk(x + i, z + j, ChunkStatus.FULL, false) == null) return false;
        return true;
    }

    /** What is down there: how much of the rock at some heights is open, and where lava is. */
    private static void depths(ServerLevel level, BlockPos at) {
        for (int y = level.getMinBuildHeight() + 6; y < 0; y += 8) {
            int open = 0, lava = 0, water = 0, all = 0;
            for (BlockPos pos : BlockPos.betweenClosed(at.getX() - 60, y, at.getZ() - 60, at.getX() + 60, y, at.getZ() + 60)) {
                BlockState state = level.getBlockState(pos);
                all++;
                if (state.isAir()) open++;
                if (state.is(Blocks.LAVA)) lava++;
                if (state.is(Blocks.WATER)) water++;
            }
            LOG.info("LANDSCAPE at {}: {}% open, {}% lava, {}% water", y, 100 * open / all, 100 * lava / all, 100 * water / all);
        }
    }

    private static void pause() {
        try {
            Thread.sleep(400);
            paused = System.currentTimeMillis();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
