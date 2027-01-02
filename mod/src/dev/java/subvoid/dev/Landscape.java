package subvoid.dev;

import java.io.File;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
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
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import subvoid.mod.Subvoid;
import subvoid.mod.client.FarLand;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.NoteItem;
import subvoid.mod.places.Builder;
import subvoid.mod.sky.Skies;

/**
 * Pictures of the real world instead of the {@link Showcase}: {@code -Pviews=land:x,z,up,yaw,pitch,sky,time;...}. With the name of a structure and an @ before it, as in
 * {@code outpost@20,20,10,...}, the first three count from the floor in the middle of the closest one, and with {@code lab/hall@} or {@code lab/lab_deep/hall@} from the floor in the middle of that piece of it. {@code pylon}, {@code pylon_double} and {@code yard} are the closest of the high-voltage lines. {@code hall}, {@code containers}, {@code cold} and {@code bunker} are new warehouses, and
 * {@code note} is a piece of paper. {@code map} is a map on a laptop, with the keys that someone presses there, such as {@code map + + l@0,0,...}. {@code dark} is a tunnel under the ground, 48 blocks long from its first wall, with one lantern at the start.
 * An eighth number is the brightness in the options, and a ninth word gives night vision.
 */
final class Landscape {
    private static final Logger LOG = LoggerFactory.getLogger(Landscape.class);
    private static final String PREFIX = "land:", WORLD = "landscape";
    private static final long SEED = 1;
    private static final int DISTANCE = Integer.getInteger("subvoid.distance", 12), DRAWING = Integer.getInteger("subvoid.drawing", 35) * 1000, LONGEST = Integer.getInteger("subvoid.wait", 150) * 1000;

    /** @param near a structure or a biome that x and z count from, or nothing for the middle of the world */
    private record View(String near, double x, double z, double up, float yaw, float pitch, String sky, int time, double brightness, boolean nightVision) {
        static View read(String text) {
            String near = text.contains("@") ? text.substring(0, text.indexOf('@')) : "";
            String[] parts = text.substring(text.indexOf('@') + 1).split(",");
            return new View(near, Double.parseDouble(parts[0]), Double.parseDouble(parts[1]), Double.parseDouble(parts[2]), Float.parseFloat(parts[3]), Float.parseFloat(parts[4]), parts[5], Integer.parseInt(parts[6]), parts.length > 7 ? Double.parseDouble(parts[7]) : 0.5, parts.length > 8);
        }
    }

    private static final String ASKED = System.getProperty("subvoid.views", "");
    private static final List<View> VIEWS = asked() ? Arrays.stream((ASKED.substring(PREFIX.length()).split(";")[0] + ";" + ASKED.substring(PREFIX.length())).split(";")).map(View::read).toList() : List.of();
    /** The first picture always comes out empty, so the first view is taken twice. */
    private static final int EMPTY = 1_000;
    /** Kinds of warehouses that it builds itself, without a turn. The first three numbers count from their lowest corner. */
    private static final List<String> BUILT = List.of("hall", "containers", "cold", "bunker");
    private static final String NOTE = "note", MAP = "map", DARK = "dark";
    private static final Map<String, BlockPos> MIDDLES = new HashMap<>(), PIECES = new HashMap<>();
    private static int view = -1;
    private static BlockPos laptop = BlockPos.ZERO;
    private static int pressed;
    private static long since, drawnSince, paused;

    private Landscape() {}

    static boolean asked() { return ASKED.startsWith(PREFIX); }

    /** Whether a note belongs on the screen now. */
    static boolean reading() { return view >= 0 && view < VIEWS.size() && (VIEWS.get(view).near.equals(NOTE) || mapping()); }

    private static boolean mapping() { return VIEWS.get(view).near.startsWith(MAP); }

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
        if (view >= 0 && drawnSince == 0 && (now > since + LONGEST || now > since + 3000 && whole(mc) && FarLand.whole())) {
            LOG.info("LANDSCAPE {}: the land was there after {} s", view, (now - since) / 1000.0);
            drawnSince = now;
            mc.levelRenderer.allChanged();
            if (VIEWS.get(view).near.equals(NOTE)) NoteItem.OPENER.accept("Things to do\n- count the crates again\n- tell Marek that the password is lantern42 now\n- find out who eats my food");
        }
        if (view >= 0 && mapping() && drawnSince > 0) map(mc, player, now - drawnSince);
        mc.noRender = drawnSince == 0 && view >= 0;
        boolean ready = drawnSince > 0 && now > drawnSince + (view == 0 ? EMPTY : DRAWING);
        if (view >= 0 && !ready) {
            if (drawnSince > 0 && now > paused + 800) pause();
            return;
        }
        if (view >= 0) {
            new File(Showcase.SHOTS).mkdirs();
            Screenshot.grab(new File(Showcase.SHOTS), "land-" + view + ".png", mc.getMainRenderTarget(), message -> {});
            LOG.info("LANDSCAPE {} after {} s with {} chunks. {}", view, (now - since) / 1000, mc.level.getChunkSource().getLoadedChunksCount(), FarLand.describe());
        }
        if (view == VIEWS.size() - 1) mc.getSingleplayerServer().executeBlocking(() -> depths(player.serverLevel(), player.blockPosition()));
        if (++view == VIEWS.size()) {
            mc.stop();
            return;
        }
        mc.setScreen(null);
        since = now;
        drawnSince = 0;
        pressed = 0;
        View next = VIEWS.get(view);
        mc.options.gamma().set(next.brightness);
        mc.getSingleplayerServer().execute(() -> {
            var level = player.serverLevel();
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            level.setDayTime(next.time);
            Skies.set(level, next.sky);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            BlockPos middle = next.near.isEmpty() || next.near.equals(NOTE) || next.near.startsWith(MAP) ? BlockPos.ZERO : MIDDLES.computeIfAbsent(next.near, name -> find(level, name));
            double x = middle.getX() + next.x, z = middle.getZ() + next.z;
            // Beside a structure, heights count from its floor
            int ground = next.near.isEmpty() || next.near.equals(NOTE) || next.near.startsWith(MAP) ? level.getChunk((int) x >> 4, (int) z >> 4).getHeight(Heightmap.Types.MOTION_BLOCKING, (int) x & 15, (int) z & 15) : middle.getY() + 1;
            player.teleportTo(level, x, ground + next.up, z, next.yaw, next.pitch);
            player.addEffect(new MobEffectInstance(MobEffects.LEVITATION, -1, 255, false, false));
            if (next.nightVision) player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, -1, 0, false, false));
            else player.removeEffect(MobEffects.NIGHT_VISION);
        });
    }

    /** Puts a laptop down, opens its map and presses the keys, a second apart. */
    private static void map(Minecraft mc, ServerPlayer player, long passed) {
        String[] keys = VIEWS.get(view).near.split(" ");
        if (passed < 1000L * (pressed < 2 ? 5 * pressed : 8 + pressed)) return;
        int step = pressed++;
        if (step == 0) mc.getSingleplayerServer().execute(() -> {
            var level = player.serverLevel();
            laptop = player.blockPosition().relative(player.getDirection(), 1);
            level.setBlockAndUpdate(laptop, Content.LAPTOP.get().defaultBlockState().setValue(MachineBlock.Facing.FACING, player.getDirection().getOpposite()));
            CompoundTag tag = new CompoundTag(), settings = new CompoundTag();
            settings.putString("software", "map");
            tag.put("settings", settings);
            level.getBlockEntity(laptop).loadWithComponents(tag, level.registryAccess());
        });
        else if (step == 1) {
            MachineBlock.OPENER.accept((MachineBlockEntity) mc.level.getBlockEntity(laptop));
            mc.getSingleplayerServer().execute(() -> ((ComputerMachine) player.serverLevel().getBlockEntity(laptop)).act(ComputerMachine.Action.TYPE, "map"));
        } else if (step - 1 < keys.length) mc.getSingleplayerServer().execute(() -> ((ComputerMachine) player.serverLevel().getBlockEntity(laptop)).act(ComputerMachine.Action.KEY, keys[step - 1]));
        // From a few steps back at the end
        if (keys[keys.length - 1].equals("away") && step == keys.length) mc.setScreen(null);
    }

    /** The middle of the closest structure of this kind, on its floor. */
    private static BlockPos find(ServerLevel level, String name) {
        // A piece of a structure
        if (name.contains("/")) {
            find(level, name.substring(0, name.indexOf('/')));
            return PIECES.get(name);
        }
        // Of the high-voltage lines
        BlockPos power = Builder.power(level, name);
        if (power != null) return power;
        if (name.equals(DARK)) return tunnel(level);
        int built = BUILT.indexOf(name);
        if (built >= 0) {
            int x = 160 * built;
            BlockPos corner = new BlockPos(x, level.getChunk(x + 20 >> 4, 0).getHeight(Heightmap.Types.OCEAN_FLOOR, x + 20 & 15, 8), 0);
            Builder.warehouse(level, name, corner);
            return corner;
        }
        // A kind of land
        var biome = ResourceKey.create(Registries.BIOME, Subvoid.id(name));
        if (level.registryAccess().registryOrThrow(Registries.BIOME).containsKey(biome)) {
            var there = level.findClosestBiome3d(holder -> holder.is(biome), BlockPos.ZERO, 6400, 32, 64);
            if (there == null) throw new IllegalStateException("There is no " + name + " nearby");
            LOG.info("LANDSCAPE the closest {} is at {}", name, there.getFirst());
            // Where the water ends
            return there.getFirst().atY(0);
        }
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, Subvoid.id(name)));
        var found = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(structure), BlockPos.ZERO, 100, false);
        if (found == null) throw new IllegalStateException("There is no " + name + " nearby");
        var start = level.structureManager().getStartForStructure(SectionPos.of(found.getFirst()), structure.value(), level.getChunk(found.getFirst()));
        var ground = start.getPieces().getFirst().getBoundingBox();
        var part = start.getPieces().get(1).getBoundingBox();
        BlockPos middle = ground.getCenter().atY(part.minY());
        for (var piece : start.getPieces().subList(1, start.getPieces().size())) {
            var box = piece.getBoundingBox();
            var tag = piece.createTag(StructurePieceSerializationContext.fromLevel(level));
            String file = tag.getString("part");
            // Tunnels have several pieces that only level the ground
            if (file.isEmpty()) continue;
            PIECES.putIfAbsent(name + file.substring(file.indexOf('/')), box.getCenter().atY(box.minY()));
            // Another folder can have a piece of the same name
            PIECES.putIfAbsent(name + "/" + file, box.getCenter().atY(box.minY()));
            LOG.info("PIECE {} {} {} {} {} {}", name, file, box.minX() - middle.getX(), box.minY() - middle.getY(), box.minZ() - middle.getZ(), tag);
        }
        LOG.info("LANDSCAPE the closest {} is at {}, {} by {}, with {}", name, middle, ground.getXSpan(), ground.getZSpan(), start.getPieces().stream().skip(1).map(piece -> piece.createTag(StructurePieceSerializationContext.fromLevel(level)).getString("part")).toList());
        return middle;
    }

    /** A tunnel with chests along its walls, where no light comes in. */
    private static BlockPos tunnel(ServerLevel level) {
        BlockPos start = new BlockPos(0, -30, 0);
        for (BlockPos pos : BlockPos.betweenClosed(start.offset(-4, -1, -1), start.offset(4, 5, 49))) {
            int x = pos.getX() - start.getX(), y = pos.getY() - start.getY(), z = pos.getZ() - start.getZ();
            boolean wall = Math.abs(x) > 2 || y < 1 || y > 4 || z < 0 || z > 48;
            boolean chest = Math.abs(x) == 2 && y == 1 && z % 6 == 3;
            level.setBlockAndUpdate(pos, (wall ? Blocks.STONE_BRICKS : chest ? Blocks.BARREL : x == 0 && y == 1 && z == 1 ? Blocks.LANTERN : Blocks.AIR).defaultBlockState());
        }
        return start;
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
