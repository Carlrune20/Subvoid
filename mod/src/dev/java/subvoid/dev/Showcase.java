package subvoid.dev;

import com.mojang.logging.LogUtils;
import java.io.File;
import java.io.IOException;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;
import subvoid.api.PortKey;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.wiring.SitePlacer;
import subvoid.mod.wiring.WireStorage;
import subvoid.mod.wiring.Wiring;

/** Builds a room with every test machine, takes pictures of it, and quits. The room is kept, so a second run tests loading. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
public final class Showcase {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String SHOTS = System.getProperty("subvoid.shots"), WORLD = "showcase";
    /** Minimum corner of the air inside the room, which spans two chunks. */
    private static final BlockPos ROOM = new BlockPos(8, 100, 2);
    /** The editor's test room, relative to the showcase room. */
    private static final BlockPos SITE = new BlockPos(2, 20, 0);
    private static final int LENGTH = 15, HEIGHT = 5, WIDTH = 9;

    /** A camera position relative to the room, at eye height. */
    private record View(String name, double x, double y, double z, float yaw, float pitch) {}

    private static final List<View> VIEWS = List.of(
            new View("room", 13.6, 2.6, 8, 122, 4), new View("lamps", 8.5, 2.4, 7, 158, -4), new View("motor", 7.6, 2.4, 4.6, 58, 22),
            // The same view of the editor's test room as this preview: picture x.png from 9.3 2.7 7.3 to 2.5 2 1.5
            new View("site", SITE.getX() + 9.3, SITE.getY() + 2.7, SITE.getZ() + 7.3, 130.46f, 4.48f));
    private static int ticks, view;

    private Showcase() {}

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        if (SHOTS == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) {
            if (mc.screen instanceof TitleScreen && ++ticks == 20) open(mc);
            return;
        }
        if (mc.screen != null) mc.setScreen(null);
        ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (player == null) return;
        ticks++;
        if (ticks == 40) mc.getSingleplayerServer().execute(() -> prepare(player));
        if (ticks < 160 || (ticks - 160) % 30 != 0) return;
        if (ticks > 160) {
            new File(SHOTS).mkdirs();
            Screenshot.grab(new File(SHOTS), VIEWS.get(view - 1).name + ".png", mc.getMainRenderTarget(), message -> {});
            if (view == VIEWS.size()) {
                mc.stop();
                return;
            }
        }
        View next = VIEWS.get(view++);
        player.connection.teleport(ROOM.getX() + next.x, ROOM.getY() + next.y - player.getEyeHeight(), ROOM.getZ() + next.z, next.yaw, next.pitch);
    }

    private static void open(Minecraft mc) {
        ticks = 0;
        mc.options.pauseOnLostFocus = false;
        mc.options.hideGui = true;
        mc.options.renderDistance().set(4);
        if (mc.getLevelSource().levelExists(WORLD)) {
            mc.createWorldOpenFlows().openWorld(WORLD, () -> LOG.error("The showcase world did not open"));
            return;
        }
        var settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(1, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
    }

    private static void prepare(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, -1, 0, false, false));
        level.setDayTime(18000);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        if (level.getBlockState(ROOM.below()).is(Content.CONCRETE.get())) LOG.info("SHOWCASE loaded from disk");
        else {
            build(level);
            try {
                SitePlacer.place(level, SiteTests.room(), ROOM.offset(SITE), Rotation.NONE);
            } catch (IOException e) {
                LOG.error("The site did not load", e);
            }
        }
        level.getServer().tell(new TickTask(level.getServer().getTickCount() + 60, () -> report(level)));
    }

    private static void report(ServerLevel level) {
        for (BlockPos pos : BlockPos.betweenClosed(ROOM, ROOM.offset(LENGTH, HEIGHT, WIDTH)))
            if (level.getBlockEntity(pos) instanceof MachineBlockEntity machine)
                LOG.info("SHOWCASE {}: {}", machine.getBlockState().getBlock().getDescriptionId(), machine.reading());
        LOG.info("SHOWCASE wires: {} and {}", level.getChunk(0, 0).getData(WireStorage.WIRES).size(), level.getChunk(1, 0).getData(WireStorage.WIRES).size());
    }

    private static void build(ServerLevel level) {
        for (int x = -1; x <= LENGTH; x++)
            for (int y = -1; y <= HEIGHT; y++)
                for (int z = -1; z <= WIDTH; z++) {
                    boolean floor = y < 0, wall = x < 0 || z < 0 || x == LENGTH || z == WIDTH || y == HEIGHT;
                    BlockState state = (floor || wall && y > 0 ? Content.CONCRETE.get() : wall ? Content.STEEL_PLATE.get() : Blocks.AIR).defaultBlockState();
                    level.setBlock(ROOM.offset(x, y, z), state, Block.UPDATE_CLIENTS);
                }
        BlockPos generator = put(level, 1, 0, 0, Content.GENERATOR.get(), Direction.SOUTH), battery = put(level, 3, 0, 0, Content.BATTERY.get(), Direction.SOUTH);
        BlockPos junction = put(level, 2, 3, 0, Content.JUNCTION.get(), Direction.SOUTH);
        BlockPos lampA = put(level, 5, 3, 0, Content.LAMP.get(), Direction.SOUTH), lampB = put(level, 11, 3, 0, Content.LAMP.get(), Direction.SOUTH);
        BlockPos button = put(level, 8, 1, 0, Content.SWITCH.get(), Direction.SOUTH);
        BlockPos motor = put(level, 1, 0, 7, Content.MOTOR.get(), Direction.EAST);
        level.setBlockAndUpdate(motor.east(1), Content.SHAFT.get().defaultBlockState().setValue(MachineBlock.Shaft.AXIS, Direction.Axis.X));
        level.setBlockAndUpdate(motor.east(2), Content.SHAFT.get().defaultBlockState().setValue(MachineBlock.Shaft.AXIS, Direction.Axis.X));
        put(level, 4, 0, 7, Content.GEARBOX.get(), Direction.EAST);
        put(level, 5, 0, 7, Content.FAN.get(), Direction.EAST);
        wire(level, generator, "power", junction, "down");
        wire(level, battery, "power", junction, "down");
        wire(level, junction, "left", lampA, "power");
        wire(level, lampA, "power", lampB, "power");
        wire(level, junction, "right", motor, "power");
        wire(level, button, "data", lampA, "data");
        wire(level, button, "data", lampB, "data");
        for (BlockPos pos : List.of(generator, button)) ((MachineBlockEntity) level.getBlockEntity(pos)).use();
    }

    private static BlockPos put(ServerLevel level, int x, int y, int z, Block block, Direction facing) {
        BlockPos pos = ROOM.offset(x, y, z);
        level.setBlockAndUpdate(pos, block.defaultBlockState().setValue(MachineBlock.Facing.FACING, facing));
        return pos;
    }

    private static void wire(ServerLevel level, BlockPos a, String portA, BlockPos b, String portB) {
        long start = System.nanoTime();
        long capacity = portA.equals("data") ? Content.DATA_WIRE.get().capacity : Content.POWER_WIRE.get().capacity;
        var outcome = Wiring.connect(level, new PortKey(Convert.key(a), portA), new PortKey(Convert.key(b), portB), List.of(), capacity);
        LOG.info("SHOWCASE wire {} to {}: {} in {} ms", portA, portB, outcome, (System.nanoTime() - start) / 1_000_000);
    }
}
