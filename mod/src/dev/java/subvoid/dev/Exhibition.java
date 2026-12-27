package subvoid.dev;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.Difficulty;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CommandBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Loaded;
import subvoid.mod.arms.Target;
import subvoid.mod.content.Arms;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.land.Terrain;
import subvoid.mod.sky.Skies;
import subvoid.mod.wiring.SitePlacer;
import subvoid.sim.land.Land;

/**
 * Makes the world that shows everything: the site {@code sites/showcase.site.json} on a flat place in the hills, with items, labels, targets and
 * buttons in it. {@code -Pviews=map:} and names of views, or {@code all}, builds it in {@code run/showcase/saves}, takes pictures and quits.
 * A second run opens the same world again.
 */
final class Exhibition {
    private static final Logger LOG = LoggerFactory.getLogger(Exhibition.class);
    private static final String PREFIX = "map:", WORLD = "Subvoid Showcase", ASKED = System.getProperty("subvoid.views", "");
    private static final long SEED = 1;
    private static final int WIDTH = 124, HEIGHT = 36, LENGTH = 33, ROOM = 16;
    /** What sticks out of the long walls. The site has this much more on both sides, and places here count from the wall. */
    private static final int EDGE = 2;
    /** How far around the middle of the world it looks for a flat place, and in which steps. */
    private static final int SEARCH = 3000, STEP = 40;
    private static final int LOADING = 100, SETTLING = 200, PAUSE = 60;

    /** What a player sees from one point of the site to another. */
    private record View(String name, double x, double y, double z, double toX, double toY, double toZ, int delay) {
        View(String name, double x, double y, double z, double toX, double toY, double toZ) { this(name, x, y, z, toX, toY, toZ, PAUSE); }
    }

    private static final List<View> ALL = List.of(
            new View("outside", -26, 20, 58, 40, 5, 16, 200), new View("entrance", -7, 3.8, 18, 4, 5, 16.5, 200), new View("side", 24, 4, 52, 60, 6, 33, 160), new View("corridor", 12.5, 3.8, 16.5, 60, 3.4, 16),
            new View("power", 18.5, 4.6, 11.8, 9, 3.8, 1), new View("power-grid", 13, 4.2, 7, 5, 4.4, 6.5), new View("lights", 28, 4, 11.8, 28, 4, 1), new View("lights-mixing", 27, 4, 5, 34, 3.6, 12),
            new View("gears", 47.5, 5, 9.5, 42, 4, 2), new View("gears-shifting", 45, 5, 8, 50, 3.8, 3.5), new View("moving", 60, 4.4, 12.3, 61, 4, 3), new View("hoist", 62, 4, 9, 54, 4, 4),
            new View("computers", 76, 4.2, 12.2, 76, 4.2, 1), new View("computers-terminals", 76, 4.2, 7.2, 69, 3.6, 7), new View("computers-desk", 77, 4.2, 6.5, 84, 3.4, 6.5), new View("computers-wall", 76, 4.6, 5.6, 76, 5.2, 1),
            new View("computers-patch", 78, 4.4, 7, 80.5, 4.4, 13), new View("computers-monitors", 80.5, 4.1, 4, 81.2, 4.9, 1), new View("chips", 92, 4.2, 12, 90, 4.4, 1), new View("vault", 91, 4.2, 11, 98, 4, 6), new View("radio", 112, 4.6, 12, 104, 4, 1, 160), new View("pulse", 108, 4.2, 4, 114.5, 3.4, 9),
            new View("archive", 17.5, 5, 20.8, 9, 4.2, 30), new View("theater", 28, 4.6, 20.8, 28, 4.8, 31), new View("theater-later", 28, 4.6, 20.8, 28, 4.8, 31, 90), new View("armory", 47, 4.4, 21.5, 43, 4.2, 31),
            new View("range", 58, 4.4, 25.5, 80, 3.6, 25.5), new View("course", 98, 5, 20.8, 91, 3.4, 27), new View("care", 114, 4.8, 20.8, 107, 3.8, 30, 160), new View("elevator", 113, 4, 16.5, 121, 4, 16),
            new View("deck", 112, 15.4, 27, 60, 11.5, 6), new View("roof-solar", 52, 14, 30, 64, 12, 24, 200), new View("roof-wind", 82, 14, 31, 94, 17, 20, 300), new View("range-glass", 73, 4.6, 25, 82, 5, 25), new View("parts", 44.5, 4.6, 27, 44.5, 4.6, 20),
            new View("path", -2, 3.9, 17, 3, 4.2, 19.4, 160), new View("yard", 3, 9, 47, 60, 3, 44, 160), new View("water", 30, 4, 46.5, 40, 2, 34), new View("well", 90, 5, 46, 90, 3, 36), new View("places", 13.5, 4, 45, 13.5, 4, 36),
            new View("stores", 12, 4, 56, 11.5, 3.4, 67), new View("blocks", 30.5, 4, 56, 30.5, 4, 69), new View("blocks-side", 34, 4, 60, 20, 4.4, 62), new View("networks", 50.5, 4.2, 56, 48.5, 3.4, 66), new View("gate", 78, 3.8, 45, 78, 3.6, 52),
            new View("steam", 78, 8, 68, 78, 4, 52), new View("steam-pool", 67, 9, 66.5, 60, 4, 57), new View("steam-core", 90, 5, 65, 90, 4, 54), new View("steam-inside", 61, 9, 63.5, 61, 4, 57), new View("guards", 108, 4.4, 53.5, 113, 3, 66), new View("guards-buttons", 112, 4, 55.7, 112, 4, 51), new View("guards-fight", 120, 6, 58, 108, 2.6, 65, 160), new View("skies", 40.5, 13.4, 13, 40.5, 13.6, 2));
    private static final List<View> VIEWS = asked() ? ALL.stream().filter(view -> ASKED.equals(PREFIX + "all") || Arrays.stream(ASKED.substring(PREFIX.length()).split(",")).anyMatch(view.name::equals)).toList() : List.of();

    /** Where the lowest corner of the site is. */
    private static BlockPos corner;
    private static int ticks, view, due;

    private Exhibition() {}

    static boolean asked() { return ASKED.startsWith(PREFIX); }

    // Taking pictures

    static void open(Minecraft mc) {
        mc.options.pauseOnLostFocus = false;
        mc.options.hideGui = true;
        mc.options.renderDistance().set(Integer.getInteger("subvoid.distance", 12));
        mc.options.cloudStatus().set(CloudStatus.OFF);
        if (mc.getLevelSource().levelExists(WORLD)) {
            mc.createWorldOpenFlows().openWorld(WORLD, () -> LOG.error("The showcase world did not open"));
            // The game asks about worlds with an underground like this, unless it was told before
            if (mc.screen instanceof BackupConfirmScreen screen && screen.children().get(1) instanceof Button open) open.onPress();
            return;
        }
        var settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(SEED, true, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), mc.screen);
    }

    static void tick(Minecraft mc, ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        ticks++;
        if (ticks == 1) mc.getSingleplayerServer().executeBlocking(() -> {
            corner = place(Terrain.of(level));
            LOG.info("EXHIBITION at {}", corner);
            look(player, new View("start", 60, 30, 16, 60, 0, 17));
        });
        if (ticks == LOADING) mc.getSingleplayerServer().executeBlocking(() -> {
            if (level.getBlockState(corner).is(Content.CONCRETE.get())) LOG.info("EXHIBITION loaded from disk");
            else build(mc, level);
        });
        if (ticks < LOADING + SETTLING || ticks < due) return;
        if (view == 0) mc.getSingleplayerServer().executeBlocking(() -> report(level));
        if (view > 0) {
            new File(Showcase.SHOTS).mkdirs();
            Screenshot.grab(new File(Showcase.SHOTS), "map-" + VIEWS.get(view - 1).name + ".png", mc.getMainRenderTarget(), message -> {});
            LOG.info("EXHIBITION {} at {} pictures a second, {} ms for a tick", VIEWS.get(view - 1).name, mc.getFps(), level.getServer().getCurrentSmoothedTickTime());
        }
        if (view == VIEWS.size()) {
            if (due == Integer.MAX_VALUE) return;
            due = Integer.MAX_VALUE;
            mc.getSingleplayerServer().executeBlocking(() -> welcome(player));
            mc.stop();
            return;
        }
        View next = VIEWS.get(view++);
        due = ticks + next.delay;
        mc.getSingleplayerServer().execute(() -> {
            if (next.name.equals("guards-fight")) Wing.fight(level);
            look(player, next);
        });
    }

    private static void look(ServerPlayer player, View view) {
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        double dx = view.toX - view.x, dy = view.toY - view.y, dz = view.toZ - view.z;
        player.connection.teleport(corner.getX() + view.x, corner.getY() + view.y - player.getEyeHeight(), corner.getZ() + view.z,
                (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
    }

    private static void report(ServerLevel level) {
        for (BlockPos pos : BlockPos.betweenClosed(corner.offset(0, Wing.AT.getY(), 0), corner.offset(WIDTH, HEIGHT, Wing.AT.getZ() + Wing.LENGTH)))
            if (level.getBlockEntity(pos) instanceof MachineBlockEntity machine)
                LOG.info("EXHIBITION {} {} {}: {}", pos.subtract(corner).toShortString(), machine.address(), BuiltInRegistries.BLOCK.getKey(machine.getBlockState().getBlock()).getPath(), machine.reading());
    }

    // The place

    /** A flat place well above the water, with high land in sight. */
    private static BlockPos place(Land land) {
        BlockPos best = BlockPos.ZERO;
        double least = Double.MAX_VALUE;
        for (int x = -SEARCH; x <= SEARCH; x += STEP) for (int z = -SEARCH; z <= SEARCH; z += STEP) {
            double low = Double.MAX_VALUE, high = -Double.MAX_VALUE, far = 0;
            for (int i = -10; i <= WIDTH + 10; i += 12) for (int j = -10; j <= Wing.AT.getZ() + Wing.LENGTH + 10; j += 10) {
                double height = land.at(x + i, z + j).height();
                low = Math.min(low, height);
                high = Math.max(high, height);
            }
            if (low < 12) continue;
            for (int way = 0; way < 12; way++) far = Math.max(far, land.at(x + 62 + 700 * Math.cos(way * Math.PI / 6), z + 16 + 700 * Math.sin(way * Math.PI / 6)).height());
            double cost = high - low - Math.min(far - high, 100) / 25;
            if (cost >= least) continue;
            least = cost;
            best = new BlockPos(x, (int) Math.ceil(high) + 1, z);
        }
        return best;
    }

    private static void build(Minecraft mc, ServerLevel level) {
        BlockState concrete = Content.CONCRETE.get().defaultBlockState(), steel = Content.STEEL_PLATE.get().defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        for (int x = -4; x < WIDTH + 4; x++) for (int z = -4 - EDGE; z < Wing.AT.getZ() + Wing.LENGTH + 4; z++) {
            boolean under = x >= 0 && z >= -EDGE && x < WIDTH && z < Wing.AT.getZ() + Wing.LENGTH;
            int ground = level.getChunkAt(corner.offset(x, 0, z)).getHeight(Heightmap.Types.WORLD_SURFACE, corner.getX() + x, corner.getZ() + z);
            for (int y = corner.getY() + (under ? 0 : 1); y <= ground; y++) level.setBlock(corner.offset(x, y - corner.getY(), z), air, Block.UPDATE_CLIENTS);
            for (int y = -1; under && y > -40 && !holds(level, corner.offset(x, y, z)); y--) level.setBlock(corner.offset(x, y, z), concrete, Block.UPDATE_CLIENTS);
        }
        try {
            SitePlacer.place(level, SiteTests.site("showcase"), corner.offset(0, 0, -EDGE), Rotation.NONE);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        // Steps down to the ground
        for (int i = 1; i < 30; i++) {
            if (holds(level, corner.offset(-i, 1 - i, 16))) break;
            for (int z = 12; z <= 20; z++) for (int y = 1 - i; y > -30 && !holds(level, corner.offset(-i, y, z)); y--) level.setBlock(corner.offset(-i, y, z), y == 1 - i ? steel : concrete, Block.UPDATE_CLIENTS);
        }
        signs(level);
        archive(mc, level);
        glow(level);
        armory(level);
        range(level);
        course(level);
        care(level);
        skies(level);
        roof(level);
        Wing.build(level, corner);
        GameRules rules = level.getGameRules();
        rules.getRule(GameRules.RULE_COMMANDBLOCKOUTPUT).set(false, level.getServer());
        rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0, level.getServer());
        rules.getRule(GameRules.RULE_KEEPINVENTORY).set(false, level.getServer());
        level.setDefaultSpawnPos(corner.offset(1, 2, 16), -90);
        level.setDayTime(11200);
    }

    private static boolean holds(ServerLevel level, BlockPos at) { return level.getBlockState(at).isFaceSturdy(level, at, Direction.UP); }

    // What hangs and stands in it

    private static Vec3 at(double x, double y, double z) { return new Vec3(corner.getX() + x, corner.getY() + y, corner.getZ() + z); }

    private static void add(ServerLevel level, double x, double y, double z, Direction way, String entity) {
        Vec3 at = at(x, y, z);
        try {
            CompoundTag tag = TagParser.parseTag("{" + entity + ",brightness:{sky:12,block:15},Rotation:[" + way.toYRot() + "f,0f]}");
            level.addFreshEntity(EntityType.loadEntityRecursive(tag, level, e -> {
                e.moveTo(at.x, at.y, at.z, way.toYRot(), 0);
                return e;
            }));
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(entity, e);
        }
    }

    private static String scale(double size) { return ",transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[" + size + "f," + size + "f," + size + "f]}"; }

    /** Letters on a wall, which look towards this side. @param wide the blocks that a line may take */
    static void text(ServerLevel level, double x, double y, double z, Direction way, double size, double wide, String color, String words) {
        String text = "{\"text\":\"" + words + "\",\"color\":\"" + color + "\"}";
        add(level, x, y, z, way, "id:\"minecraft:text_display\",text:'" + text.replace("'", "\\'") + "',line_width:" + Math.round(40 * wide / size) + ",background:" + (size > 1 ? "0" : "-1072689136") + scale(size));
    }

    static void label(ServerLevel level, double x, double y, double z, Direction way, double wide, String words) { text(level, x, y, z, way, 0.75, wide, "white", words); }

    /** Something large on a wall, with its name below it. */
    private static void show(ServerLevel level, double x, double y, double z, Direction way, double size, ItemStack stack) { show(level, x, y, z, way, size, stack, ""); }

    /** @param components what is special about it, as in a command */
    static void show(ServerLevel level, double x, double y, double z, Direction way, double size, ItemStack stack, String components) {
        String name = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        add(level, x, y, z, way, "id:\"minecraft:item_display\",item:{id:\"" + name + "\",count:1" + (components.isEmpty() ? "" : ",components:{" + components + "}") + "},item_display:\"fixed\"" + scale(size));
        text(level, x, y - 0.55 * size - 0.2, z, way, 0.5, 2, "gray", stack.getHoverName().getString());
    }

    private static void signs(ServerLevel level) {
        String[] north = {"POWER", "LIGHTS", "GEARS", "MOVING BLOCKS", "COMPUTERS", "MICROCONTROLLERS", "RADIO AND EMP"}, south = {"ARCHIVE", "THEATER", "ARMORY", "SHOOTING RANGE", null, "MOVEMENT COURSE", "BODY AND TOOLS"};
        for (int i = 0; i < north.length; i++) {
            double x = 4 + ROOM * i + 8.5;
            text(level, x, 6.15, 14.03, Direction.SOUTH, 2, 9, "aqua", north[i]);
            if (south[i] != null) text(level, x, 6.15, 18.97, Direction.NORTH, 2, 9, "gold", south[i]);
        }
        Direction n = Direction.SOUTH, s = Direction.NORTH, w = Direction.EAST, e = Direction.WEST;
        text(level, 3.95, 7.6, 16.5, e, 7, 12, "aqua", "SUBVOID");
        text(level, 115.95, 7.2, 16.5, e, 1.2, 6, "white", "Elevator to the roof");
        label(level, 119.5, 14.6, 14.05, n, 3, "Call the elevator");
        // Power
        label(level, 11.5, 6.2, 1.05, n, 9, "Eight colors of wire, a generator and five kinds of batteries");
        label(level, 5.05, 2.3, 8.5, w, 6, "A chip loads this grid until its breaker trips, and then mends it");
        // Lights
        label(level, 28, 2.3, 1.05, n, 9, "Every kind of light, in a rainbow from one chip");
        label(level, 33.4, 6.2, 12.95, s, 5, "Mix red, green and blue");
        // Gears
        label(level, 40.4, 6.2, 1.05, n, 4, "Cogwheels and a chain");
        label(level, 45.2, 6.2, 1.05, n, 4.5, "A gearbox with nine shafts");
        label(level, 49.6, 5.7, 1.05, n, 4, "Gearshift, clutch and brake");
        label(level, 49.5, 5.6, 12.95, s, 4, "Hold right click on the winch");
        // Moving
        label(level, 53.05, 5.2, 4.5, w, 5, "A lift on a rope. Step on");
        label(level, 63.5, 6.2, 1.05, n, 6, "A radar dish on a bearing");
        label(level, 56, 5.2, 12.95, s, 5.5, "Sneak and hold right click on the red wheel");
        // Computers
        label(level, 76, 7.2, 1.05, n, 9, "This rack hears the whole building. Click a screen to use it");
        label(level, 69.05, 5.4, 7.5, w, 7, "Files, radar, drawings, and one to install yourself");
        label(level, 81.95, 2.35, 7, e, 7, "Flash your own chips on the left computer");
        label(level, 81.5, 5.5, 1.05, n, 3, "Two more monitors, each with its own session");
        label(level, 75.4, 5.6, 12.95, s, 4, "A data switch has 54 pins, and each is a file. Hold a meter to see which is which");
        // Microcontrollers
        label(level, 89.5, 7.2, 1.05, n, 8, "Counts the seconds in binary");
        label(level, 90, 5.2, 1.05, n, 7, "Click the switch to throw the die");
        label(level, 85.05, 7.2, 5.5, w, 4, "Traffic light");
        label(level, 99.95, 2.35, 10, e, 7, "What is the code? Ask the first terminal in COMPUTERS");
        // Radio
        label(level, 103.6, 6.2, 1.05, n, 5, "Switch the far lamp and the roof beacon by radio");
        label(level, 108, 5.2, 1.05, n, 5, "This chip blinks the far bar");
        label(level, 110.6, 3.7, 1.05, n, 3, "Radio jammer");
        label(level, 115.95, 4.9, 5.4, e, 4, "Click the EMP charge, and watch this terminal");
        crate(level, 115, 2, 11, List.of(item("emp_charge", 16), item("hdd_disk", 4), Content.installDisk(subvoid.sim.shell.Disk.Kind.FLOPPY)));
        // Theater
        label(level, 28, 2.3, 30.95, s, 9, "Five chips draw on 65 lights, and keep time by the clock");
    }

    /** Light without a lamp, so that the corners of the rooms are not black. The lamps in the ceiling are the ones you see. */
    private static void glow(ServerLevel level) {
        int[] north = {12, 8, 12, 12, 9, 8, 12}, south = {12, 6, 12, 12, 12, 12, 12};
        for (int i = 0; i < 7; i++) {
            int x = 4 + ROOM * i;
            // In the room with moving blocks, only where nothing comes by
            int[][] places = i == 3 ? new int[][] {{7, 2}, {8, 11}, {14, 11}, {1, 8}} : new int[][] {{3, 4}, {8, 4}, {13, 4}, {3, 9}, {8, 9}, {13, 9}};
            for (int[] at : places) glow(level, x + at[0], 5, at[1], north[i]);
            for (int a : new int[] {3, 8, 13}) for (int z : new int[] {23, 29}) glow(level, x + a, i == 5 ? 6 : 5, z, south[i]);
            for (int a : new int[] {2, 8, 14}) glow(level, x + a, 5, 16, 9);
        }
    }

    static void glow(ServerLevel level, int x, int y, int z, int light) {
        BlockPos at = corner.offset(x, y, z);
        if (level.getBlockState(at).isAir()) level.setBlock(at, Blocks.LIGHT.defaultBlockState().setValue(BlockStateProperties.LEVEL, light), Block.UPDATE_ALL);
    }

    static ItemStack item(String name, int count) {
        Item item = BuiltInRegistries.ITEM.get(Subvoid.id(name));
        if (!BuiltInRegistries.ITEM.containsKey(Subvoid.id(name))) throw new IllegalArgumentException(name);
        return new ItemStack(item, Math.min(count, item.getDefaultMaxStackSize()));
    }

    /** Hangs something on a wall, with its name for whoever looks at it. */
    private static void frame(ServerLevel level, int x, int y, int z, Direction way, ItemStack stack) {
        GlowItemFrame frame = new GlowItemFrame(level, corner.offset(x, y, z), way);
        ItemStack shown = stack.copyWithCount(1);
        shown.set(DataComponents.CUSTOM_NAME, Component.empty().append(stack.getHoverName()).withStyle(style -> style.withItalic(false)));
        frame.setItem(shown, false);
        CompoundTag tag = frame.saveWithoutId(new CompoundTag());
        tag.putBoolean("Fixed", true);
        tag.putBoolean("Invisible", true);
        frame.load(tag);
        level.addFreshEntity(frame);
    }

    static void crate(ServerLevel level, int x, int y, int z, List<ItemStack> items) {
        BlockPos at = corner.offset(x, y, z);
        level.setBlock(at, Blocks.LIGHT_GRAY_SHULKER_BOX.defaultBlockState(), Block.UPDATE_ALL);
        Container inside = (Container) level.getBlockEntity(at);
        for (int i = 0; i < items.size() && i < inside.getContainerSize(); i++) inside.setItem(i, items.get(i).copy());
        if (items.size() > inside.getContainerSize()) LOG.error("EXHIBITION {} things do not fit in one crate", items.size());
    }

    private static List<ItemStack> tab(Minecraft mc, ServerLevel level, String name) {
        CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), true, level.registryAccess());
        CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.get(Subvoid.id(name));
        return List.copyOf(tab.getDisplayItems());
    }

    /** Every item on the walls, and crates to take them from. */
    private static void archive(Minecraft mc, ServerLevel level) {
        List<BlockPos> places = new ArrayList<>();
        List<Direction> ways = new ArrayList<>();
        for (int z = 21; z <= 31; z++) for (int y = 7; y >= 2; y--) { places.add(new BlockPos(19, y, z)); ways.add(Direction.WEST); }
        for (int x = 18; x >= 6; x--) for (int y = 7; y >= 2; y--) { places.add(new BlockPos(x, y, 31)); ways.add(Direction.NORTH); }
        for (int z = 30; z >= 21; z--) for (int y = 7; y >= 2; y--) { places.add(new BlockPos(5, y, z)); ways.add(Direction.EAST); }
        for (int side : new int[] {5, 14}) for (int x = side; x <= side + 5; x++) for (int y = 7; y >= 2; y--) { places.add(new BlockPos(x, y, 20)); ways.add(Direction.SOUTH); }
        List<ItemStack> all = new ArrayList<>();
        int x = 8;
        for (String name : List.of("main", "computers", "electricity", "mechanical", "steam", "lights")) {
            List<ItemStack> items = tab(mc, level, name);
            all.addAll(items);
            for (int from = 0; from < items.size(); from += 27) crate(level, x++, 2, 25, items.subList(from, Math.min(from + 27, items.size())));
        }
        LOG.info("EXHIBITION {} items for {} places, crates up to {}", all.size(), places.size(), x);
        for (int i = 0; i < Math.min(all.size(), places.size()); i++) frame(level, places.get(i).getX(), places.get(i).getY(), places.get(i).getZ(), ways.get(i), all.get(i));
        label(level, (8 + x) / 2.0, 3.15, 25.5, Direction.NORTH, 8, "Take anything you like. Look at an item on the wall to read its name");
    }

    static ItemStack loaded(ItemStack gun) {
        var numbers = Guns.gun(gun);
        if (numbers != null) ammo(gun).findFirst().ifPresent(round -> Guns.load(gun, new Loaded(numbers.magazine(), round, 0)));
        return gun;
    }

    private static java.util.stream.Stream<Item> ammo(ItemStack gun) {
        return BuiltInRegistries.ITEM.stream().filter(item -> Guns.ammo(item) != null && Guns.ammo(item).caliber().equals(Guns.gun(gun).caliber()));
    }

    private static void armory(ServerLevel level) {
        List<ItemStack> guns = Arms.GUNS.stream().map(DeferredItem::toStack).toList(), melee = Arms.MELEE.stream().map(DeferredItem::toStack).toList();
        for (int i = 0; i < guns.size(); i++) show(level, 50.5 - i % 7 * 2.1, 6.4 - i / 7 * 1.65, 31.9, Direction.NORTH, 1.5, guns.get(i));
        for (int i = 0; i < melee.size(); i++) show(level, 37.1, 5.6 - i % 2 * 2, 29.5 - i / 2 * 2.2, Direction.EAST, 1.7, melee.get(i));
        for (int set = 0; set < Arms.ARMOR.size() / 4; set++) {
            ArmorStand stand = new ArmorStand(level, corner.getX() + 50.5, corner.getY() + 2, corner.getZ() + 22.2 + 1.15 * set);
            stand.setYRot(90);
            for (var piece : Arms.ARMOR.subList(4 * set, 4 * set + 4)) stand.setItemSlot(piece.get().getEquipmentSlot(), piece.toStack());
            level.addFreshEntity(stand);
        }
        label(level, 51.95, 4.8, 25.5, Direction.WEST, 7, "Four sets of armor for anyone, and four that guards wear");
        String[] parts = {"laser", "sight", "scope", "suppressor", "grip"};
        double[] along = {37.9, 39.9, 41.4, 47.6, 49.6};
        for (int i = 0; i < parts.length; i++) {
            show(level, along[i], 4.6, 20.1, Direction.SOUTH, 1.5, item("cs_cr3", 1), "\"subvoid:mods\":{fitted:[\"" + parts[i] + "\"],laser:65280}");
            text(level, along[i], 5.5, 20.05, Direction.SOUTH, 0.5, 2, "white", parts[i]);
        }
        label(level, 44.5, 6.4, 20.05, Direction.SOUTH, 9, "Parts for rifles, which guards carry");
        List<ItemStack> armor = Arms.ARMOR.stream().map(DeferredItem::toStack).toList();
        crate(level, 40, 2, 25, melee);
        crate(level, 42, 2, 25, armor);
        label(level, 41.5, 3.15, 25.5, Direction.NORTH, 4, "Take what you like. Loaded guns wait at the range next door");
    }

    private static void range(ServerLevel level) {
        List<ItemStack> guns = Arms.GUNS.stream().map(DeferredItem::toStack).filter(gun -> Guns.gun(gun) != null).map(Exhibition::loaded).toList();
        crate(level, 64, 2, 22, guns);
        List<ItemStack> rounds = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) if (Guns.ammo(item) != null) rounds.add(new ItemStack(item, item.getDefaultMaxStackSize()));
        crate(level, 64, 2, 25, rounds);
        crate(level, 64, 2, 28, java.util.stream.IntStream.range(0, 9).mapToObj(i -> subvoid.mod.content.PowerCellItem.full(item("lithium_cell", 1).getItem())).toList());
        label(level, 63.95, 2.4, 22.5, Direction.WEST, 3, "Loaded guns");
        label(level, 63.95, 2.4, 25.5, Direction.WEST, 3, "Ammunition");
        label(level, 63.95, 2.4, 28.5, Direction.WEST, 1.6, "Railgun cells");
        text(level, 81.95, 6.4, 26, Direction.WEST, 1, 10, "white", "Which rounds get through the walls? Which break the lights and screens?");
        // One in the open that walks, two that stand, and one behind each wall
        target(level, 71.5, 23.5, true, null);
        target(level, 69.5, 27, false, null);
        target(level, 79.5, 30.4, false, "composite");
        for (int z : new int[] {22, 25, 28}) target(level, 77.2, z + 0.5, false, null);
    }

    private static void target(ServerLevel level, double x, double z, boolean walks, String armor) {
        Target target = Guns.TARGET.get().create(level);
        Vec3 home = at(x, 2, z);
        target.moveTo(home.x, home.y, home.z, 90, 0);
        target.setYBodyRot(90);
        target.home(home, walks);
        if (armor != null) dress(target, armor);
        level.addFreshEntity(target);
    }

    private static void dress(LivingEntity wearer, String set) { for (var piece : Arms.ARMOR) if (piece.get().set.equals(set)) wearer.setItemSlot(piece.get().getEquipmentSlot(), piece.toStack()); }

    private static void course(ServerLevel level) {
        double z = 24.95;
        label(level, 87, 6.3, z, Direction.NORTH, 3, "Hold forward and jump to pull yourself up");
        label(level, 89.6, 5.4, z, Direction.NORTH, 2, "Up into the vent");
        label(level, 92.5, 3.5, z, Direction.NORTH, 2.5, "Z to lie down, and crawl");
        label(level, 95.4, 6.6, z, Direction.NORTH, 2, "Climb the pipe");
        label(level, 98.5, 6.3, z, Direction.NORTH, 2, "Just a step");
        crate(level, 99, 2, 31, List.of(item("medkit", 2), item("ration", 4), item("painkillers", 4), item("lapotron_crystal", 1)));
        label(level, 92.5, 6.2, 20.05, Direction.SOUTH, 9, "Best in survival mode. The next room has a button for it");
    }

    /** A button on a wall that looks north, with command blocks behind the wall. */
    static void button(ServerLevel level, int x, int y, int z, Direction way, String title, String... commands) {
        BlockPos wall = corner.offset(x, y, z);
        level.setBlock(wall, Content.STEEL_PLATE.get().defaultBlockState(), Block.UPDATE_ALL);
        for (int i = 0; i < commands.length; i++) {
            BlockPos at = wall.relative(way.getOpposite()).above(i);
            level.setBlock(at, (i == 0 ? Blocks.COMMAND_BLOCK : Blocks.CHAIN_COMMAND_BLOCK).defaultBlockState().setValue(CommandBlock.FACING, Direction.UP), Block.UPDATE_ALL);
            CommandBlockEntity block = (CommandBlockEntity) level.getBlockEntity(at);
            block.getCommandBlock().setCommand(commands[i]);
            if (i > 0) block.setAutomatic(true);
        }
        level.setBlock(wall.relative(way), Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING, way), Block.UPDATE_ALL);
        text(level, x + 0.5, y + 0.75, z + (way == Direction.SOUTH ? 1.03 : -0.03), way, 0.6, 1.9, "white", title);
    }

    private static void care(ServerLevel level) {
        int x = 102;
        // A wall in front of the wall, with the command blocks between this and a panel on the outside
        for (BlockPos pos : BlockPos.betweenClosed(corner.offset(101, 2, 31), corner.offset(115, 7, 31))) level.setBlock(pos, (pos.getY() - corner.getY() == 2 || pos.getY() - corner.getY() == 7 ? Content.STEEL_PLATE : Content.CONCRETE).get().defaultBlockState(), Block.UPDATE_ALL);
        for (BlockPos pos : BlockPos.betweenClosed(corner.offset(101, 3, 33), corner.offset(115, 7, 33))) if (level.getBlockState(pos).isAir()) level.setBlock(pos, Content.STEEL_PLATE.get().defaultBlockState(), Block.UPDATE_ALL);
        String near = "execute as @p at @s run ";
        String[][] buttons = {{"Survival mode", "gamemode survival @p"}, {"Creative mode", "gamemode creative @p"}, {"Hurt", near + "subvoid body health 30"}, {"Bleeding", near + "subvoid body bleeding 2"},
                {"Hungry", near + "subvoid body hunger 15"}, {"All well", near + "subvoid body health 100", near + "subvoid body hunger 100", near + "subvoid body bleeding 0"}};
        for (String[] each : buttons) {
            button(level, x, 4, 31, Direction.NORTH, each[0], Arrays.copyOfRange(each, 1, each.length));
            x += 2;
        }
        label(level, 108, 6.1, 30.95, Direction.NORTH, 9, "Health and hunger count in survival mode. Try the medicine on yourself");
        List<ItemStack> supplies = new ArrayList<>(), tools = new ArrayList<>();
        for (var supply : subvoid.mod.body.SupplyItem.Supply.values()) supplies.add(new ItemStack(Content.supply(supply), 8));
        for (String tool : List.of("welder", "meter", "tablet", "data_wire", "usb_cable", "red_wire", "blue_wire", "drive_chain")) tools.add(item(tool, 64));
        for (var pack : Content.BACKPACKS) tools.add(pack.toStack());
        for (var tool : Arms.MELEE) if (subvoid.mod.arms.MeleeItem.wrench(tool.toStack())) tools.add(tool.toStack());
        crate(level, 105, 2, 26, supplies);
        crate(level, 111, 2, 26, tools);
        label(level, 105.5, 3.15, 26.5, Direction.NORTH, 4, "Food and medicine");
        label(level, 111.5, 3.15, 26.5, Direction.NORTH, 4, "Tools and wires");
        for (int i = 0; i < supplies.size(); i++) show(level, 101.1, 5.2 - i % 2 * 1.7, 22 + i * 1.3, Direction.EAST, 1.2, supplies.get(i));
        for (int i = 0; i < tools.size(); i++) show(level, 115.9, 5.2 - i % 2 * 1.7, 22 + i * 0.8, Direction.WEST, 1, tools.get(i));
    }

    /** A wall on the roof with a button for each sky. */
    private static void skies(ServerLevel level) {
        String[][] skies = {{"23700", "sulphur_dawn", "rust_dawn", "cold_blue_dawn", "violet_dawn", "pale_fog"}, {"9000", "overcast_ash", "low_sun", "clear_haze", "toxic_noon", "rain_front"},
                {"12100", "ionic_storm", "dust_strata", "blood_dusk", "green_dusk", "ember_dusk"}, {"18000", "nebula_night", "crimson_veil", "aurora_night", "broken_night", "black_storm_night"}};
        for (BlockPos pos : BlockPos.betweenClosed(corner.offset(28, 11, 2), corner.offset(52, 16, 4))) level.setBlock(pos, Content.CONCRETE.get().defaultBlockState(), Block.UPDATE_ALL);
        for (int part = 0; part < skies.length; part++) for (int i = 1; i <= 5; i++) {
            String name = skies[part][i], title = name.replace('_', ' ');
            button(level, 29 + 2 * (i + 5 * (part % 2)), part < 2 ? 14 : 12, 4, Direction.SOUTH, Character.toUpperCase(title.charAt(0)) + title.substring(1), "time set " + skies[part][0], "subvoid sky " + name);
        }
        button(level, 29, 12, 4, Direction.SOUTH, "By itself", "subvoid sky auto");
        text(level, 40.5, 15.4, 5.03, Direction.SOUTH, 3, 12, "aqua", "TWENTY SKIES");
        Skies.set(level, "");
    }

    private static void roof(ServerLevel level) {
        Direction n = Direction.SOUTH, w = Direction.WEST;
        text(level, 2.98, 4.6, 19.4, w, 1.2, 2.6, "aqua", "New wing to the right");
        text(level, 3.98 - 1, 6.6, 27.5, w, 1.2, 4, "aqua", "STORAGE, BLOCKS, NETWORKS, STEAM AND GUARDS");
        label(level, 56.5, 14.2, 24.5, w, 4, "A chip turns these tables toward the sun");
        label(level, 94.5, 16.2, 25.05, n, 4, "In a storm this chip brakes the rotors");
        label(level, 119.9, 14.6, 18.95, Direction.NORTH, 3, "Sun and wind power are to the left");
    }

    /** Leaves the player at the door with something in the hands, which the world remembers. */
    private static void welcome(ServerPlayer player) {
        Wing.calm(player.serverLevel());
        player.removeAllEffects();
        player.getInventory().clearContent();
        ItemStack tablet = item("tablet", 1);
        tablet.set(Content.CHARGE, 60_000_000);
        List<ItemStack> hands = List.of(tablet, item("meter", 1), item("welder", 1), item("data_wire", 64), item("red_wire", 64), loaded(item("kd_ar14", 1)), item("ammo_5_56mm", 64));
        for (int i = 0; i < hands.size(); i++) player.getInventory().setItem(i, hands.get(i));
        player.getInventory().selected = 0;
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().flying = false;
        player.onUpdateAbilities();
        player.setHealth(player.getMaxHealth());
        player.teleportTo(player.serverLevel(), corner.getX() + 1.5, corner.getY() + 2, corner.getZ() + 16, -90, 0);
        player.serverLevel().setDayTime(11200);
        if (player.server.getWorldData() instanceof PrimaryLevelData data) data.withConfirmedWarning(true);
        Skies.set(player.serverLevel(), "");
    }
}
