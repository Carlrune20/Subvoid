package subvoid.dev;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.PrioritizeChunkUpdates;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import subvoid.api.Frame;
import subvoid.api.PortKey;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Loaded;
import subvoid.mod.body.Backpacks;
import subvoid.mod.body.Body;
import subvoid.mod.body.LootBag;
import subvoid.mod.body.SupplyItem;
import subvoid.mod.client.Switches;
import subvoid.mod.content.Arms;
import subvoid.mod.content.CellBank;
import subvoid.mod.content.CellCaseItem;
import subvoid.mod.content.Content;
import subvoid.mod.content.Glass;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Peripherals;
import subvoid.mod.content.PowerCell;
import subvoid.mod.content.PowerCellItem;
import subvoid.mod.content.Terminal;
import subvoid.mod.content.WireSpoolItem;
import subvoid.mod.sky.Skies;
import subvoid.mod.wiring.SitePlacer;
import subvoid.mod.wiring.Welds;
import subvoid.mod.wiring.WireStorage;
import subvoid.mod.wiring.Wiring;
import subvoid.sim.body.Vitals;
import subvoid.sim.shell.Seat;

/** Builds a room with every test machine, takes pictures of it, and quits. The room is kept, so a second run tests loading. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
public final class Showcase {
    private static final Logger LOG = LogUtils.getLogger();
    static final String SHOTS = System.getProperty("subvoid.shots"), WORLD = "showcase";
    /** Minimum corner of the air inside the room, which spans two chunks. */
    private static final BlockPos ROOM = new BlockPos(8, 100, 2);
    private static final BlockPos COURSE = ROOM.offset(30, 110, 0);
    private static final BlockPos RANGE = ROOM.offset(-40, 110, 0);
    /** The editor's test room, relative to the showcase room. */
    private static final BlockPos SITE = new BlockPos(2, 20, 0);
    /** Free space above the hall, for a player who welds. */
    private static final BlockPos YARD = new BlockPos(4, 60, 4);
    /** Rooms for lights, in the dark. */
    private static final BlockPos LIT = new BlockPos(60, 60, 0);
    /** A data switch in the open. */
    private static final BlockPos PINS = new BlockPos(80, 110, 0);
    /** Where guards stand. */
    private static final BlockPos POST = ROOM.offset(100, 110, 0);
    /** Building blocks, in daylight. */
    private static final BlockPos YARDS = new BlockPos(-60, 60, 40);
    private static final BlockPos PLANTS = ROOM.offset(-60, 60, 80);
    private static final BlockPos POOL = PLANTS.offset(0, 0, 40);
    private static final String TAB = "inventory-tab-";
    private static final int WAIT = 50, FIRST = 160;
    private static final int LENGTH = 15, HEIGHT = 5, WIDTH = 9;

    /** A camera position relative to the room, at eye height. */
    private record View(String name, double x, double y, double z, float yaw, float pitch, int delay, Consumer<ServerLevel> action) {
        View(String name, double x, double y, double z, float yaw, float pitch) { this(name, x, y, z, yaw, pitch, WAIT, level -> {}); }

        /** Does something in the world when the camera arrives, and waits this many ticks before the picture. */
        View after(int ticks, Consumer<ServerLevel> action) { return new View(name, x, y, z, yaw, pitch, ticks, action); }
    }

    /** Every picture, or only those with one of these words in their names. */
    private static final List<View> VIEWS = Stream.concat(Stream.concat(Screens.VIEWS.stream().map(name -> new View(Screens.PREFIX + name, 14, 72.7, 13, 180, 8).after(80, level -> Screens.prepare(level, name))), SoundRooms.NAMES.stream().map(Showcase::sound)), Stream.of(
            new View("room", 13.6, 2.6, 8, 122, 4), new View("lamps", 8.5, 2.4, 7, 158, -4), new View("motor", 7.6, 2.4, 4.6, 58, 22),
            // The same view of the editor's test room as this preview: picture x.png from 9.3 2.7 7.3 to 2.5 2 1.5
            // The Phase 3 hall, from its way in to the elevator
            hall("power", 3.5, 2.8, 6.5, 6, 2.6, 1), hall("colors", 18.6, 3.4, 5.5, 18.3, 3, 1), hall("faults", 15, 2.8, 6.5, 15.5, 2.6, 1), hall("rotation", 9, 3.2, 4.5, 10, 1.6, 9.5),
            hall("door-closed", 30, 3, 8.5, 23, 2.6, 6.5), hall("door-moving", 26.5, 3, 4, 23, 2.6, 7).after(22, level -> {}),
            hall("terminals", 28, 3, 4.6, 28, 2.3, 1),
            hall("terminal", 27.5, 2.8, 4, 27.5, 2.55, 2).after(WAIT, level -> terminal(level).act(Terminal.Action.TYPE, "clear; df; grep EMP /media/tape/notes; ls -l /dev")),
            hall("install", 23.5, 2.8, 4, 23.5, 2.55, 2), hall("installing", 23.5, 2.8, 4, 23.5, 2.55, 2).after(140, level -> { for (String answer : List.of("", "lab", "pass")) install(level, answer); }),
            hall("password", 23.5, 2.8, 4, 23.5, 2.55, 2).after(60, level -> install(level, "reboot")),
            hall("screen", 27.5, 2.8, 4, 27.5, 2.55, 2), system("shell", "clear; ls /; hello() { echo Hello $1.; }; hello Gordon; sleep 90 &"), system("files", "files /media/tape"), system("editor", "nano /usr/bin/patrol"),
            system("top", "sleep 90 & sleep 99 & top"), system("ssh", "ssh desktop"), system("colors", "color green; clear; color; echo; echo \"Reactor: $(color red HOT)\"; echo \"Gate: $(color cyan open)\"; color yellow \"$(ls /)\""), hall("colors-seen", 27.5, 3.0, 3.2, 27.5, 2.75, 1.4), hall("computers", 29, 3.3, 5, 29, 3, 10), hall("desktop", 26.2, 4, 8, 25.4, 3.6, 10.5), hall("rack", 31.4, 3.6, 7.2, 30.3, 3.3, 10.5), hall("rugged", 34.4, 4.2, 8, 33.5, 3.7, 10.5),
            hall("parts", 31.5, 3.2, 8.5, 31.5, 2.6, 10), hall("typing", 25.5, 3.8, 8, 25.5, 3.6, 10), hall("wall", 29.5, 4.2, 7.9, 29.5, 4.4, 10.5),
            hall("chips", 27, 3.6, 4.2, 26.7, 3.4, 1), hall("programmer", 27.2, 4.2, 8.2, 26.4, 2.4, 10.4), hall("hand-tablet", 33, 3.6, 5.5, 28, 2.6, 1),
            tablet("flash", 24.5, 3.5), tablet("ssh", 27.5, 2.5),
            hall("hand-welder", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-meter", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-advanced_board", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-green_wire", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-fuel_can", 33, 3.6, 5.5, 28, 2.6, 1), hall("wire-start", 9, 3.6, 4, 7.5, 2.95, 1.5).after(60, level -> {}), hall("wire-preview", 9, 3.6, 4, 10.5, 4.3, 1.5), hall("wire-bend", 9, 3.6, 4, 9.2, 2, 2.5),
            hall("wire-unbent", 9, 3.6, 4, 9.2, 2, 2.5), hall("wire-cancelled", 9, 3.6, 4, 9.2, 2, 2.5), hall("wire-select", 9, 3.6, 4, 7.93, 2.45, 1.06), hall("wire-removed", 9, 3.6, 4, 7.93, 2.45, 1.06), hall("radio", 32.5, 2.8, 6, 38, 2.4, 1),
            hall("elevator-moving", 41.3, 3.2, 9.6, 44.5, 4, 4).after(35, level -> terminal(level).act(Terminal.Action.TYPE, "echo 2 > /dev/elevator")),
            hall("elevator-battery", 44.5, 3.8, 9.6, 44.5, 3.4, 4).after(22, level -> terminal(level).act(Terminal.Action.TYPE, "echo 2 > /dev/elevator")),
            // Stands on the platform upstairs, and rides it down and up again like any other player.
            hall("ride-down", 44.5, 9.65, 5.5, 44.5, 9, 0).after(120, level -> ride(level, 1)), hall("ride-up", 44.5, 2.65, 5.5, 44.5, 2, 0).after(120, level -> ride(level, 2)),
            hall("gate-closed", 53.5, 3.6, 8.5, 48, 5, 4), hall("gate-moving", 53.5, 3.6, 8.5, 48, 5, 4).after(24, level -> bigDoor(level)),
            hall("chain", 25.4, 10.9, 8.2, 26.6, 10.3, 3.5), hall("chain-case", 27.2, 11.6, 5.6, 28.1, 12.3, 3.8), hall("hand-wrench", 32.2, 9.9, 4, 31.3, 9.74, 2.6), hall("door-drive", 25.8, 4.4, 8, 23.2, 5.2, 5.4), hall("valve", 25.6, 4.2, 9.7, 23.3, 3.5, 10.5), hall("winch", 42.4, 10.7, 10.4, 44.5, 10, 7.6), hall("hand-drive_chain", 26.4, 10.6, 5.6, 28.5, 11.5, 3.5),
            hall("gears", 34, 10.6, 9.4, 31.5, 9.6, 2), hall("gears-heavy", 34.6, 10.4, 5.8, 36.4, 10, 2.8), hall("gears-loose", 24.8, 10.2, 5.6, 25.9, 9.9, 2), hall("gears-case", 32.2, 9.9, 4, 31.55, 9.5, 2.6), hall("gears-shifting", 37.6, 11.1, 6.6, 39.6, 9.7, 3.3),
            hall("gears-pin", 32.2, 9.9, 4, 31.68, 9.5, 2.6), hall("hand-basic_large_gear", 32.2, 9.9, 4, 31.3, 9.74, 2.6), hall("hand-shaft", 32.2, 9.9, 4, 31.5, 9.22, 2.3),
            hall("hand-basic_large_cogwheel", 26.6, 10.4, 5.6, 26.3, 10.75, 2.65), hall("hand-basic_small_cogwheel", 25.4, 10, 5.4, 24.85, 9.2, 2.65),
            hall("gears-corner", 6.9, 4.7, 10.4, 6.45, 2.6, 9.4), hall("gears-ring", 13.9, 4.7, 10.4, 14.45, 2.6, 9.4),
            hall("bearing-dish", 13.4, 9.7, 8.4, 10.4, 9, 5).after(110, level -> {}), hall("bearing-door", 16.6, 10.2, 7.4, 21.6, 9.4, 4.6).after(45, level -> use(level, new BlockPos(21, 10, 8))),
            hall("bearing-ajar", 16.6, 10.2, 7.4, 21.6, 9.4, 4.6).after(140, level -> ajar(level)),
            hall("bearing-barrier", 3, 9.6, 5.9, 4.8, 9.6, 10).after(35, level -> use(level, new BlockPos(4, 10, 10))),
            hall("hand-cs_p04", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-vx_sm2", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-cs_pd9", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-kd_ar14", 33, 3.6, 5.5, 28, 2.6, 1),
            hall("hand-br_sg12", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-kd_sr40", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-br_mg6", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-br_rl2", 33, 3.6, 5.5, 28, 2.6, 1),
            hall("hand-ux_rg9", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-crowbar", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-combat_knife", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-scrap_machete", 33, 3.6, 5.5, 28, 2.6, 1),
            hall("hand-steel_pipe", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-kevlar_helmet", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-scrap_chest", 33, 3.6, 5.5, 28, 2.6, 1),
            new View("workshop", 45.4, 114, 9.6, 155, 14).after(100, Showcase::workshop), new View("workshop-shafts", 42.6, 112.7, 7.4, 160, 14), new View("workshop-shafts-later", 42.6, 112.7, 7.4, 160, 14).after(47, level -> {}),
            new View("lights-green", LIT.getX() + 3.5, LIT.getY() + 1.8, LIT.getZ() + 6.6, 180, 6).after(110, Showcase::lights), new View("lights-mixed", LIT.getX() + 13.5, LIT.getY() + 1.8, LIT.getZ() + 6.6, 180, 6),
            new View("ports-spool", LIT.getX() + 43.5, LIT.getY() + 1.8, LIT.getZ() + 4.2, 180, -13).after(110, Showcase::ports), new View("ports-wrench", LIT.getX() + 43.5, LIT.getY() + 1.8, LIT.getZ() + 4.2, 180, -12).after(60, level -> give(level, "wrench")), new View("ports-moved", LIT.getX() + 43.5, LIT.getY() + 1.8, LIT.getZ() + 4.2, 180, -12),
            new View("lights-white", LIT.getX() + 23.5, LIT.getY() + 1.8, LIT.getZ() + 6.6, 180, 6), new View("lights-all", LIT.getX() + 11.5, LIT.getY() + 4, LIT.getZ() + 26, 180, 2).after(110, Showcase::everyLight), new View("lights-left", LIT.getX() + 5.5, LIT.getY() + 3.4, LIT.getZ() + 20.5, 180, 2),
            new View("lights-right", LIT.getX() + 17.5, LIT.getY() + 3.4, LIT.getZ() + 20.5, 180, 2), new View("lights-floor", LIT.getX() + 11.5, LIT.getY() + 2.4, LIT.getZ() + 20.5, 180, 24), new View("lights-hand", LIT.getX() + 3.5, LIT.getY() + 1.8, LIT.getZ() + 6.6, 180, 6).after(60, level -> give(level, "lapotron_crystal_charged")),
            pins("pin", 3 / 16.0, 7 / 16.0), pins("box", 15 / 16.0, 8 / 16.0), pins("spool", 11 / 16.0, 3 / 16.0), pins("wire", -0.6, 15.6 / 16),
            hall("car", 42.3, 10.9, 9.2, 44.6, 9.6, 5),
            weld("start", 0.5).after(60, Showcase::weldBlocks), weld("preview", 3.5), weld("done", 3.5), weld("selected", 1.5).after(80, level -> {}), weld("removed", 1.5),
            new View("gallery-off", 13, 75.2, 12.5, 180, 4).after(60, level -> gallery(level, false)), new View("gallery-on", 13, 75.2, 12.5, 180, 4).after(60, level -> gallery(level, true)),
            new View("inventory", 14, 72.7, 13, 180, 8).after(60, level -> fillInventory(level, 0)), new View("inventory-disks", 14, 72.7, 13, 180, 8).after(60, Showcase::openCreative), new View("inventory-field", 28, 41.2, 6.5, 170, 4).after(70, Showcase::equip), new View("inventory-crafting", 14, 72.7, 13, 180, 8).after(80, Showcase::equip), new View("inventory-small", 14, 72.7, 13, 180, 8).after(80, Showcase::equip), new View("inventory-large", 14, 72.7, 13, 180, 8).after(80, Showcase::equip), new View("inventory-creative", 14, 72.7, 13, 180, 8).after(60, Showcase::openCreative), tab("building"), tab("computers"), tab("electricity"), tab("mechanical"), tab("lights"), tab("main"), new View("inventory-hd", 14, 72.7, 13, 180, 8).after(80, Showcase::equip), new View("hotbar", 28, 41.2, 6.5, 170, 4).after(40, Showcase::equip), new View("inventory-more", 14, 72.7, 13, 180, 8).after(60, level -> fillInventory(level, 36)),
            new View("cell-blocks", 28.5, 113, 10.6, 180, 14).after(60, Showcase::cells), new View("cell-close", 26.6, 112.3, 8.4, 200, 8), new View("cell-lapotron", 30.4, 112.3, 8.4, 160, 8), new View("cell-inventory", 28.5, 113, 10.6, 180, 14).after(60, Showcase::carryCells),
            new View("cell-case", 28.5, 113, 10.6, 180, 14).after(60, level -> { carryCells(level); ServerPlayer player = level.players().getFirst(); player.getInventory().setItem(1, cellCase(PowerCell.ENERGY, 3)); player.getInventory().selected = 1; player.getMainHandItem().use(level, player, InteractionHand.MAIN_HAND); }),
            new View("cell-rig", 25.8, 112.4, 7.6, 145, 14), new View("cell-menu", 28.5, 113, 10.6, 180, 14).after(60, level -> ((MachineBlockEntity) level.getBlockEntity(ROOM.offset(32, 111, 5))).use(level.players().getFirst())),
            new View("monitors", 28.5, 113.1, 8.3, 180, 3).after(120, Showcase::monitors),
            new View("monitors-own", 28.5, 113.1, 8.3, 180, 3).after(60, level -> { panel(level, 27).type("clear; help; tty"); panel(level, 30).type("sleep 90 & sleep 99 & top"); }),
            new View("monitors-same", 28.5, 113.1, 8.3, 180, 3).after(60, level -> { panel(level, 30).interrupt(); panel(level, 30).type("tty1"); }),
            new View("glass-lights", LIT.getX() + 11.5, LIT.getY() + 4, LIT.getZ() + 26, 180, 2).after(130, Showcase::shotLights), new View("glass-close", LIT.getX() + 9.5, LIT.getY() + 3.6, LIT.getZ() + 20, 180, 0),
            new View("glass-screens", 28.5, 113, 8, 180, 8).after(160, Showcase::shotScreens),
            hall("hand-lithium_cell_case", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-lithium_cell", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-energy_crystal_case", 33, 3.6, 5.5, 28, 2.6, 1), hall("hand-lapotron_crystal", 33, 3.6, 5.5, 28, 2.6, 1),
            new View("inventory-arms", 14, 72.7, 13, 180, 8).after(60, level -> fillInventory(level, BuiltInRegistries.ITEM.stream().filter(item -> BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(Subvoid.ID)).toList().indexOf(Arms.GUNS.getFirst().get()))),
            new View("building-rows", YARDS.getX() + 13, YARDS.getY() + 7, YARDS.getZ() + 16, 180, 2).after(110, level -> Yard.rows(level, ROOM.offset(YARDS))),
            new View("building-outpost", YARDS.getX() + 13, YARDS.getY() + 7, YARDS.getZ() + 18, 180, 20).after(110, level -> Yard.outpost(level, ROOM.offset(YARDS))),
            new View("building-left", YARDS.getX() + 5, YARDS.getY() + 3, YARDS.getZ() + 11, 170, 12), new View("building-middle", YARDS.getX() + 12, YARDS.getY() + 3.4, YARDS.getZ() + 11, 185, 10), new View("building-right", YARDS.getX() + 19, YARDS.getY() + 3.6, YARDS.getZ() + 12, 190, 14),
            new View("building-rooms", YARDS.getX() + 13, YARDS.getY() + 1.6, YARDS.getZ() + 16, 180, 0).after(130, level -> Yard.rooms(level, ROOM.offset(YARDS))),
            mirror("water-off", 7, 2.2, 15, 184, 14).after(110, level -> { Switches.light(false, false); Yard.mirrors(level, ROOM.offset(YARDS), false); }), mirror("water", 7, 2.2, 15, 184, 14).after(40, level -> Switches.light(true, true)),
            mirror("blocks", 18.5, 1.9, 8, 184, 10), mirror("floor", 21, 1.8, 14.5, 160, 12), mirror("glass", 22, 1.7, 11.5, 235, 0), mirror("near-water", 10, 1.6, 12.5, 150, 25), mirror("into-water", 7, -1.6, 11, 184, -14), mirror("low", 12.6, 0.4, 14, 150, 0),
            mirror("night", 7, 2.2, 15, 184, 14).after(110, level -> Yard.mirrors(level, ROOM.offset(YARDS), true)), mirror("night-blocks", 18.5, 1.9, 8, 184, 10), mirror("night-lantern", 15.9, 1.5, 5.2, 172, 26), mirror("night-water", 10, 1.6, 9.5, 150, 25), mirror("night-blocks-off", 18.5, 1.9, 8, 184, 10).after(40, level -> Switches.light(false, false)), mirror("night-again", 18.5, 1.9, 8, 184, 10).after(40, level -> Switches.light(true, true)),
            mirror("glows", 12.5, 3.6, 14, 180, 10).after(110, level -> Yard.glows(level, ROOM.offset(YARDS))), mirror("glows-one", 1.5, 1.8, 7.5, 180, 4), mirror("glows-two", 5.5, 1.8, 7.5, 180, 4), mirror("glows-three", 9.5, 1.8, 7.5, 180, 4), mirror("glows-four", 13.5, 1.8, 7.5, 180, 4), mirror("glows-five", 21.5, 1.8, 7.5, 180, 4), mirror("glows-six", 23.5, 1.8, 7.5, 180, 4),
            new View("building-office", YARDS.getX() + 7, YARDS.getY() + 2.2, YARDS.getZ() + 8.5, 180, 14).after(130, level -> Yard.office(level, ROOM.offset(YARDS))), new View("building-office-near", YARDS.getX() + 4, YARDS.getY() + 1.7, YARDS.getZ() + 5, 180, 20),
            room("lab", 0), room("workshop", 1), room("tunnel", 2), room("corridor", 3),
            lane("one"), lane("two"), lane("two-and-a-half"), lane("three"), lane("vent"), lane("low-vent"), lane("pipe"),
            guards("lineup", 0, 5.2, 180, 6), guards("faces", 0.9, 2.6, 180, 2), guards("back", 0, -4.6, 0, 6), guards("squad", -1.6, 5.4, 172, 4).after(70, level -> Post.build(level, POST, "squad")), guards("leader", 0.5, 2.1, 172, -4).after(70, level -> Post.build(level, POST, "squad")),
            guards("thin", 0, 4.5, 180, 6), guards("thin-side", 5.5, -2.6, 72, 10), guards("kneel", 1.7, 1.7, 135, 25), guards("kneel-side", -2.4, 0.3, 262, 22),
            guards("cover", 5, 3.2, 140, 12).after(60, level -> Post.build(level, POST, "cover")), guards("fight", 0, 9, 180, 6).after(150, level -> Post.build(level, POST, "fight")), guards("fitted", 1.3, -1.2, 155, 14).after(60, level -> Post.build(level, POST, "fitted")),
            range("walking").after(Range.TICKS, level -> Range.build(level, RANGE, "walking")), range("spray").after(Range.TICKS, level -> Range.build(level, RANGE, "spray")),
            range("empty").after(Range.TICKS, level -> Range.build(level, RANGE, "empty")),
            range("melee").after(Range.TICKS, level -> Range.build(level, RANGE, "melee")), range("armored"), range("scrap"), range("lever").after(Range.TICKS, level -> Range.build(level, RANGE, "lever")), range("hip"), range("steel"), range("loading"), range("aim-cs_p04"), range("aim-br_r50"), range("aim-vx_k19"), range("aim-vx_sm2"), range("aim-cs_pd9"), range("aim-br_sg12"), range("aim-cs_sg8"), range("aim-cs_cr3"), range("aim-kd_ar14"), range("aim-cs_ar20"),
            range("aim-kd_br7"), range("aim-kd_dm11"), range("aim-kd_sr40"), range("aim-br_mg6"), range("aim-ux_rg9"),
            range("fit-bare"), range("fit-torch"), range("fit-torch-aim"), range("fit-laser-torch"), range("fit-laser"), range("fit-own-aim-lit"), range("fit-holes-lit"), range("fit-holes-torch"), range("fit-guard"), range("fit-shot"), range("fit-other-guard-shot"), range("fit-pistol-torch"), range("fit-screen-lit"), range("hip-cs_p04"), range("hip-br_sg12"), range("hip-ux_rg9"), range("hip-cs_ar20"), range("hip-ux_pr3"), range("hip-kd_br7"), range("hip-cs_hs50"), range("hip-br_rl2"), range("hip-br_mg6"),
            new View("shoot-side", RANGE.getX() - ROOM.getX() + 9, RANGE.getY() - ROOM.getY() + 3, 10, 120, 10).after(60, level -> Range.build(level, RANGE, "side")),
            new View("lying", COURSE.getX() - ROOM.getX() + 18.2, COURSE.getY() - ROOM.getY() + 2.1, 9.2, 138, 22).after(60, level -> Course.build(level, COURSE)),
            body("fine", player -> Body.set(player, new Vitals(82, 55, 0, 0)), 100), body("bad", player -> Body.set(player, new Vitals(15, 6, 2, 3000)), 19),
            body("supplies", player -> {
                for (int i = 0; i < SupplyItem.Supply.values().length; i++) player.getInventory().setItem(i, new ItemStack(Content.supply(SupplyItem.Supply.values()[i]), 3));
            }, 64),
            new View("body-dead", 13, 92.7, 12.6, 180, 10).after(60, level -> level.players().getFirst().kill()),
            new View("body-bag", 14, 92.4, 14.6, 160, 22).after(110, level -> {}), new View("body-bag-open", 14, 92.4, 14.6, 160, 22).after(60, level -> bag(level).interact(level.players().getFirst(), InteractionHand.MAIN_HAND)),
            new View("arms-front", 13, 92.7, 12.6, 180, 10).after(60, level -> stage(level)), new View("arms-back", 13, 92.7, 5.4, 0, 10), new View("arms-side", 9, 92.7, 12, 215, 10),
            new View("packs-back", 13, 92.7, 12.6, 180, 10).after(60, level -> stage(level)), new View("packs-front", 13, 92.7, 12.6, 180, 10),
            new View("arms-row0", 13, 92.7, 24, 180, 10), new View("arms-row1", 13, 92.7, 34, 180, 10), new View("arms-row2", 13, 92.7, 44, 180, 10), new View("arms-row3", 13, 92.7, 54, 180, 10),
            sky("hills", 6000), new View("sky-shadows", Scenery.LOOKOUT.getX() - ROOM.getX() - 3, Scenery.LOOKOUT.getY() - ROOM.getY() + 4, -12, 210, 28).after(60, level -> { level.setDayTime(8500); Skies.set(level, "clear_haze"); }),
            new View("sky-indoors", Scenery.LOOKOUT.getX() - ROOM.getX() + 24, Scenery.LOOKOUT.getY() - ROOM.getY() - 11, 11, 70, 8).after(60, level -> { level.setDayTime(10300); Skies.set(level, "low_sun"); }), sky("sulphur_dawn", 23700), sky("rust_dawn", 23600), sky("pale_fog", 23900), sky("cold_blue_dawn", 23600), sky("violet_dawn", 23600),
            sky("overcast_ash", 1700), sky("clear_haze", 9000), sky("toxic_noon", 9500), sky("rain_front", 7000), sky("low_sun", 11200),
            sky("ionic_storm", 12050), sky("dust_strata", 12200), sky("blood_dusk", 12100), sky("green_dusk", 12100), sky("ember_dusk", 11900),
            sky("nebula_night", 18000), sky("aurora_night", 17000), sky("crimson_veil", 19000), sky("broken_night", 18600), sky("black_storm_night", 18000),
            sky("hand", 18000).after(Scenery.NEXT, level -> {
                equip(level);
                Scenery.build(level);
                level.setDayTime(18000);
                Skies.set(level, "nebula_night");
            }),
            new View("solar-field", YARDS.getX() + 1, YARDS.getY() + 5, YARDS.getZ() + 17, -145, 18).after(130, level -> PowerYard.solar(level, ROOM.offset(YARDS))), new View("solar-near", YARDS.getX() + 6.5, YARDS.getY() + 2.2, YARDS.getZ() + 11.5, 150, 6), new View("solar-back", YARDS.getX() + 1, YARDS.getY() + 2.2, YARDS.getZ() + 1, -50, 6),
            new View("wind-field", YARDS.getX() + 1, YARDS.getY() + 2.5, YARDS.getZ() - 6, -35, -8).after(200, level -> PowerYard.wind(level, ROOM.offset(YARDS))), new View("wind-near", YARDS.getX() + 1.5, YARDS.getY() + 8, YARDS.getZ() + 1, -40, 5), new View("wind-gears", YARDS.getX() + 2, YARDS.getY() + 2.2, YARDS.getZ() + 12.5, -145, 14),
            container("all", 7.5, 2.3, 7.6, 180, 16).after(130, level -> Yard.containers(level, ROOM.offset(YARDS))),
            container("open", 7.5, 2.3, 7.6, 180, 16).after(30, level -> { for (String name : List.of("rack", "fridge")) Yard.locker(level, ROOM.offset(YARDS), name.equals("rack") ? Yard.RACK : Yard.FRIDGE).receive("data", new Frame("lab", name, Frame.SET, "4821")); }),
            container("crates", 3.7, 1.7, 5, 180, 14), container("locker", 6.5, 1.4, 4.9, 180, 8), container("weapons", 9.3, 1.3, 4.5, 180, 6), container("cage", 8.3, 1.2, 4.3, 178, 8), container("safe", 12, 1.2, 4.6, 180, 16),
            container("keys", 12.5, 1.2, 5, 180, 12).after(30, level -> {
                ServerPlayer player = level.players().getFirst();
                Yard.locker(level, ROOM.offset(YARDS), Yard.SAFE).use(player, Vec3.ZERO);
                for (int number : new int[] {4, 8, 2}) player.containerMenu.clickMenuButton(player, number);
            }),
            steam("well", 21, 3.6, 10, 185, 16).after(1500, level -> Plant.show(level, PLANTS)),
            pool("hall", 7, 8.5, 15, 188, 26).after(1500, level -> Plant.showPool(level, POOL)), pool("fuel", 1.6, 2.7, 7.4, 222, 4), pool("above", 1.5, 8.6, 9.5, 215, 48), pool("loops", 16.5, 4.6, 10.5, 125, 24),
            new View("site", SITE.getX() + 9.3, SITE.getY() + 2.7, SITE.getZ() + 7.3, 130.46f, 4.48f))).filter(v -> Arrays.stream(System.getProperty("subvoid.views", "").split(",")).anyMatch(v.name::contains)).toList();
    private static int ticks, view, due, inventoryAt = -1;
    /** The test hall, relative to the showcase room. */
    private static final BlockPos HALL = new BlockPos(0, 39, 0);

    private static final BlockPos TERMINAL = ROOM.offset(HALL).offset(27, 3, 1);

    private static void install(ServerLevel level, String answer) { ((Terminal) level.getBlockEntity(TERMINAL.west(4))).act(Terminal.Action.TYPE, answer); }

    private static Terminal terminal(ServerLevel level) { return (Terminal) level.getBlockEntity(TERMINAL); }

    /** Every block side by side, with the small devices on a wall. Time stands still, so that nothing switches itself on or off. */
    private static void gallery(ServerLevel level, boolean active) {
        level.getServer().tickRateManager().setFrozen(true);
        level.setDayTime(6000);
        BlockPos at = ROOM.offset(4, 71, 6);
        for (BlockPos floor : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(21, -1, 9))) level.setBlock(floor, Content.CONCRETE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        int i = 0;
        for (var holder : BuiltInRegistries.BLOCK.entrySet()) {
            if (!holder.getKey().location().getNamespace().equals(Subvoid.ID)) continue;
            BlockState state = holder.getValue().defaultBlockState();
            if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
            if (state.hasProperty(BlockStateProperties.ATTACH_FACE)) state = state.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL);
            if (state.hasProperty(MachineBlock.ACTIVE)) state = state.setValue(MachineBlock.ACTIVE, active);
            BlockPos place = at.offset(i % 8 * 2 + 2, i / 8 * 2, 0);
            if (state.hasProperty(BlockStateProperties.ATTACH_FACE)) level.setBlock(place.north(), Content.CONCRETE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(place, state, Block.UPDATE_CLIENTS);
            i++;
        }
    }

    /** An outpost in the hills under one of the skies, looking a little past the sun or the moon. The view called hills comes first and waits until they are there. */
    private static View sky(String name, int time) {
        double part = Mth.frac(time / 24000.0 - 0.25), angle = (part * 2 + 0.5 - Math.cos(part * Math.PI) / 2) / 3 * 2 * Math.PI, side = time > 13500 && time < 22500 ? -1 : 1;
        float yaw = (float) Math.toDegrees(Math.atan2(Math.sin(angle) * side, Math.cos(angle) * 0.62 * side)) + 14;
        BlockPos at = Scenery.LOOKOUT.subtract(ROOM);
        return new View("sky-" + name, at.getX() + 0.5, at.getY() + 1.7, at.getZ() + 0.5, yaw, -9).after(name.equals("hills") ? Scenery.ARRIVES : Scenery.NEXT, level -> {
            Scenery.build(level);
            level.setDayTime(time);
            Skies.set(level, name.equals("hills") ? "" : name);
        });
    }

    /** Someone who tries to get over or through something. See {@link Course}. */
    private static View lane(String name) {
        BlockPos at = COURSE.subtract(ROOM);
        return new View("move-" + name, at.getX() + Course.x(name), at.getY() + 1.62, at.getZ() + Course.startZ(), 180, 0).after(Course.TICKS, level -> Course.build(level, COURSE));
    }

    /** A player who is hurt or hungry. */
    private static View body(String name, Consumer<ServerPlayer> change, float health) {
        return new View("body-" + name, 13, 92.7, 12.6, 180, 10).after(60, level -> {
            stage(level);
            ServerPlayer player = level.players().getFirst();
            level.getServer().tickRateManager().setFrozen(false);
            player.setGameMode(GameType.SURVIVAL);
            player.setHealth(health);
            change.accept(player);
        });
    }

    /** The place of a shooter who looks at a target. */
    private static View range(String name) {
        BlockPos at = RANGE.subtract(ROOM);
        return new View("shoot-" + name, at.getX() + 4.5, at.getY() + 1.62, at.getZ() + 1.5, 0, 0).after(50, level -> Range.build(level, RANGE, name));
    }

    /** Somewhere to listen to shots, see {@link SoundRooms}. */
    private static View sound(String name) {
        Vec3 ear = SoundRooms.ear(name).subtract(Vec3.atLowerCornerOf(ROOM));
        return new View(SoundRooms.PREFIX + name, ear.x, ear.y, ear.z, 0, 0).after(SoundRooms.TIME, level -> SoundRooms.build(level, name));
    }

    /** Guards, seen from somewhere around the middle of {@link Post}. */
    private static View guards(String name, double x, double z, float yaw, float pitch) {
        BlockPos at = POST.subtract(ROOM);
        return new View("guards-" + name, at.getX() + 0.5 + x, at.getY() + 1.62, at.getZ() + 0.5 + z, yaw, pitch).after(60, level -> Post.build(level, POST, name));
    }

    /** One section of the creative menu. */
    /** One of the rooms of {@link Yard}, from its open side. */
    private static View mirror(String name, double x, double y, double z, float yaw, float pitch) { return new View("mirror-" + name, YARDS.getX() + x, YARDS.getY() + y, YARDS.getZ() + z, yaw, pitch); }

    private static View room(String name, int number) { return new View("building-room-" + name, YARDS.getX() + number * 7 + 2.5, YARDS.getY() + 1.9, YARDS.getZ() + 8.6, 180, 6); }

    /** The power plants of {@link Plant}. */
    private static View steam(String name, double x, double y, double z, float yaw, float pitch) {
        BlockPos at = PLANTS.subtract(ROOM);
        return new View("steam-" + name, at.getX() + x, at.getY() + y, at.getZ() + z, yaw, pitch);
    }

    private static View pool(String name, double x, double y, double z, float yaw, float pitch) {
        BlockPos at = POOL.subtract(ROOM);
        return new View("steam-pool-" + name, at.getX() + x, at.getY() + y, at.getZ() + z, yaw, pitch);
    }

    private static View container(String name, double x, double y, double z, float yaw, float pitch) { return new View("containers-" + name, YARDS.getX() + x, YARDS.getY() + y, YARDS.getZ() + z, yaw, pitch); }

    private static View tab(String name) { return new View(TAB + name, 14, 72.7, 13, 180, 8).after(60, Showcase::openCreative); }

    private static LootBag bag(ServerLevel level) { return level.getEntitiesOfClass(LootBag.class, AABB.ofSize(level.players().getFirst().position(), 40, 40, 40)).getFirst(); }

    /** A floor in daylight for people who carry and wear everything in {@link Arms}. */
    private static void stage(ServerLevel level) {
        level.getServer().tickRateManager().setFrozen(true);
        level.setDayTime(6000);
        BlockPos at = ROOM.offset(5, 90, 1);
        for (BlockPos floor : BlockPos.betweenClosed(at, at.offset(16, 0, 56))) level.setBlock(floor, Content.CONCRETE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    /** One person for every set of armor, and behind them one for every weapon. They exist on the client only. */
    private static void people(Minecraft mc) {
        for (int set = 0; set < 4; set++) {
            RemotePlayer person = person(mc, set, 10.4 + 1.7 * set, 9, 20);
            for (Arms.Armor piece : Arms.ARMOR.subList(4 * set, 4 * set + 4).stream().map(DeferredItem::get).toList()) person.setItemSlot(piece.getEquipmentSlot(), new ItemStack(piece));
        }
        List<ItemStack> weapons = Stream.concat(Arms.GUNS.stream(), Arms.MELEE.stream()).map(DeferredItem::toStack).toList();
        for (int i = 0; i < weapons.size(); i++) person(mc, 4 + i, 9 + i % 6 * 1.6, 20 + i / 6 * 10, 50).setItemSlot(EquipmentSlot.MAINHAND, weapons.get(i));
    }

    /** Every backpack, some of them over armor. */
    private static void carriers(Minecraft mc, float turn) {
        for (int i = 0; i < Content.BACKPACKS.size(); i++) {
            RemotePlayer person = person(mc, 900 + i, 10.4 + 1.7 * i, 9, turn);
            if (i % 2 == 1) for (var piece : Arms.ARMOR) if (piece.get().set.equals(i == 1 ? "rifleman" : "comms")) person.setItemSlot(piece.get().getEquipmentSlot(), piece.toStack());
            Backpacks.show(person, Content.BACKPACKS.get(i).get());
        }
    }

    private static RemotePlayer person(Minecraft mc, int number, double x, double z, float turn) {
        RemotePlayer person = new RemotePlayer(mc.level, new GameProfile(new UUID(7, number), "Person" + number));
        person.setId(-1000 - number);
        person.moveTo(ROOM.getX() + x, ROOM.getY() + 91, ROOM.getZ() + z, turn, 0);
        person.yBodyRot = person.yBodyRotO = person.yHeadRot = person.yHeadRotO = turn;
        mc.level.addEntity(person);
        return person;
    }

    /** Someone on their way somewhere, with a bit of everything. */
    static void equip(ServerLevel level) {
        level.getServer().tickRateManager().setFrozen(false);
        ServerPlayer player = level.players().getFirst();
        player.setGameMode(GameType.SURVIVAL);
        player.removeAllEffects();
        player.getInventory().clearContent();
        for (var piece : Arms.ARMOR) if (piece.get().set.equals("composite")) player.setItemSlot(piece.get().getEquipmentSlot(), piece.toStack());
        Body.set(player, new Vitals(84, 70, 1, 2000));
        player.setHealth(96);
        ItemStack gun = item("kd_ar14", 1);
        Guns.load(gun, new Loaded(30, BuiltInRegistries.ITEM.get(Subvoid.id("ammo_5_56mm")), 0));
        List<ItemStack> hotbar = List.of(item("combat_knife", 1), gun, item("welder", 1), item("data_wire", 1), item("meter", 1), item("tablet", 1), new ItemStack(Items.OAK_LOG, 3));
        List<ItemStack> rest = List.of(item("ammo_5_56mm", 64), item("ammo_7_62mm", 30), item("ammo_9mm", 48), item("ammo_buckshot", 16), item("ammo_slug", 8), item("lithium_cell", 2), item("canned_food", 12), item("water", 3), item("ration", 4),
                item("bandage", 16), item("medkit", 2), item("painkillers", 5), item("fuel_can", 4), item("hdd_disk", 1), item("cd_disk", 1), item("bluray_disk", 1), item("red_wire", 24),
                item("ammo_5_56mm_ap", 12), item("ammo_7_62mm_hp", 12), item("ammo_9mm_ap", 36), item("crowbar", 1), item("cs_p04", 1));
        for (int i = 0; i < hotbar.size(); i++) player.getInventory().setItem(i, hotbar.get(i));
        for (int i = 0; i < rest.size(); i++) player.getInventory().setItem(9 + i, rest.get(i));
        Backpacks.pack(player).setItem(0, item("assault_pack", 1));
        List<ItemStack> packed = List.of(item("water", 8), item("canned_food", 8), item("energy_crystal", 1), item("ammo_buckshot", 24), item("kd_sr40", 1), item("medkit", 1), item("fuel_can", 6), item("basic_large_gear", 5), item("scrap_machete", 1));
        for (int i = 0; i < packed.size(); i++) if (!packed.get(i).isEmpty()) Backpacks.pack(player).setItem(1 + i, packed.get(i));
        player.getInventory().selected = 1;
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TORCH, 7)); // Moves to the inventory at once
    }

    private static ItemStack item(String name, int count) {
        if (!BuiltInRegistries.ITEM.containsKey(Subvoid.id(name))) LogUtils.getLogger().error("FIELD no item {}", name);
        return new ItemStack(BuiltInRegistries.ITEM.get(Subvoid.id(name)), count);
    }

    /** Clicks on a slot with the real mouse handling of the open screen. */
    private static void clickSlot(AbstractContainerScreen<?> screen, int slot, int button) {
        var at = screen.getMenu().slots.get(slot);
        click(screen, at.x + 8, at.y + 8, button);
    }

    private static void click(AbstractContainerScreen<?> screen, int x, int y, int button) {
        screen.mouseClicked(screen.getGuiLeft() + x, screen.getGuiTop() + y, button);
        screen.mouseReleased(screen.getGuiLeft() + x, screen.getGuiTop() + y, button);
    }

    /** Opens the tab for crafting, makes planks from a log, and lays them on an empty slot. */
    private static void craft(Minecraft mc, ServerPlayer player, int since) {
        if (!(mc.screen instanceof AbstractContainerScreen<?> screen)) return;
        switch (since) {
            case 2 -> click(screen, 346, 45, 0);
            // Over the numbers for the whole body, to see what they say
            case 22 -> point(mc, screen.getGuiLeft() + 100, screen.getGuiTop() + 120);
            case 5 -> clickSlot(screen, 42, 0);
            case 8 -> clickSlot(screen, 1, 1);
            case 11 -> clickSlot(screen, 42, 0);
            case 20 -> LogUtils.getLogger().info("FIELD {} offers {}, server holds {} logs", screen.getClass().getSimpleName(), screen.getMenu().slots.getFirst().getItem(), player.getInventory().getItem(6).getCount());
            default -> {}
        }
    }

    /** Moves the mouse. */
    private static void point(Minecraft mc, int x, int y) {
        try {
            var move = MouseHandler.class.getDeclaredMethod("onMove", long.class, double.class, double.class);
            move.setAccessible(true);
            move.invoke(mc.mouseHandler, mc.getWindow().getWindow(), x * mc.getWindow().getGuiScale(), y * mc.getWindow().getGuiScale());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Changes the size of everything while the inventory is open. It does not fit on a very small screen. */
    private static void resize(Minecraft mc, String name, int since) {
        if (name.equals("inventory-small") && since == 25 && mc.screen instanceof AbstractContainerScreen<?> screen) LogUtils.getLogger().info("FIELD later at {} wide it is {}, the first slot is at {}", screen.width, screen.getClass().getSimpleName(), screen.getMenu().slots.get(9).x);
        if (!List.of("inventory-small", "inventory-large", "inventory-hd").contains(name) || since != 5 && since != 60) return;
        if (name.equals("inventory-small")) mc.getWindow().setWindowed(since == 5 ? 960 : 1280, 720);
        else if (name.equals("inventory-hd")) mc.getWindow().setWindowed(since == 5 ? 1920 : 1280, since == 5 ? 1080 : 720);
        else {
            mc.options.guiScale().set(since == 5 ? 2 : 0);
            mc.resizeDisplay();
        }
        if (mc.screen instanceof AbstractContainerScreen<?> screen) LogUtils.getLogger().info("FIELD {} at {} wide is {}, the first slot is at {}", name, screen.width, screen.getClass().getSimpleName(), screen.getMenu().slots.get(9).x);
    }

    private static ItemStack cellCase(PowerCell kind, int full) {
        ItemStack stack = Content.cellCase(kind);
        CellCaseItem.cells(stack, Stream.generate(() -> PowerCellItem.full(Content.cell(kind).getItem())).limit(full).toList());
        return stack;
    }

    /** The blocks for cells with none, some and all of theirs, in daylight. */
    private static void cells(ServerLevel level) {
        level.getServer().tickRateManager().setFrozen(false);
        level.setDayTime(6000);
        for (BlockPos floor : BlockPos.betweenClosed(ROOM.offset(20, 110, 2), ROOM.offset(37, 110, 14))) level.setBlock(floor, Content.CONCRETE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int i = 0; i < Content.CELL_BANKS.size(); i++) for (int fill = 0; fill < 3; fill++) {
            BlockPos at = ROOM.offset(24 + 2 * i, 111 + fill / 2 * 2, 5 - fill % 2 * 2 + (fill == 2 ? -2 : 0)).offset(0, fill == 1 ? 1 : 0, 0);
            level.setBlockAndUpdate(at, Content.CELL_BANKS.get(i).get().defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.SOUTH));
            var cells = ((CellBank) level.getBlockEntity(at)).cells();
            PowerCell kind = PowerCell.values()[(i + 1) / 2];
            // The nearest are full, those behind them have fewer, with one that is empty, and the last have none.
            for (int j = 0; fill < 2 && j < cells.getContainerSize() - 2 * fill; j++) cells.setItem(j, fill == 1 && j == 1 ? Content.cell(kind) : PowerCellItem.full(Content.cell(kind).getItem()));
        }
    }

    /** A rack between two monitors, each with something else on it. */
    private static void monitors(ServerLevel level) {
        level.getServer().tickRateManager().setFrozen(false);
        level.setDayTime(6000);
        for (BlockPos at : BlockPos.betweenClosed(ROOM.offset(20, 110, 2), ROOM.offset(37, 114, 14))) level.setBlock(at, (at.getY() == ROOM.getY() + 110 ? Content.CONCRETE.get() : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
        BlockPos generator = put(level, 28, 111, 3, Content.GENERATOR.get(), Direction.SOUTH), rack = put(level, 28, 111, 5, Content.RACK_CASE.get(), Direction.SOUTH);
        level.setBlockAndUpdate(generator, level.getBlockState(generator).setValue(MachineBlock.ACTIVE, true));
        CompoundTag settings = new CompoundTag(), tag = new CompoundTag();
        settings.putString("parts", "advanced_board advanced_supply advanced_processor advanced_memory basic_graphics basic_graphics advanced_cooler");
        settings.putString("name", "rack");
        tag.put("settings", settings);
        ((MachineBlockEntity) level.getBlockEntity(rack)).loadWithComponents(tag, level.registryAccess());
        for (int x : new int[] {26, 27, 29, 30}) for (int y = 112; y < 114; y++) put(level, x, y, 5, Content.SCREEN.get(), Direction.SOUTH);
        put(level, 28, 112, 5, Content.KEYBOARD.get(), Direction.SOUTH);
        wire(level, generator, "power", rack, "power");
    }

    /** What someone at this screen types into. */
    private static Seat panel(ServerLevel level, int x) { return ((Peripherals.Panel) level.getBlockEntity(ROOM.offset(x, 112, 5))).typist(); }

    private static void carryCells(ServerLevel level) {
        ServerPlayer player = level.players().getFirst();
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        int slot = 9;
        for (PowerCell kind : PowerCell.values()) {
            player.getInventory().setItem(slot++, Content.cell(kind));
            player.getInventory().setItem(slot++, PowerCellItem.full(Content.cell(kind).getItem()));
            for (int full = 0; full <= 4; full++) player.getInventory().setItem(slot++, cellCase(kind, full));
        }
        for (var bank : Content.CELL_BANKS) player.getInventory().setItem(slot++, bank.toStack());
    }

    /** The creative menu needs a player in creative mode. */
    private static void openCreative(ServerLevel level) {
        level.getServer().tickRateManager().setFrozen(false);
        level.players().getFirst().setGameMode(GameType.CREATIVE);
    }

    private static void fillInventory(ServerLevel level, int from) {
        level.getServer().tickRateManager().setFrozen(false);
        ServerPlayer player = level.players().getFirst();
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        Backpacks.pack(player).clearContent();
        List<Item> items = BuiltInRegistries.ITEM.stream().filter(item -> BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(Subvoid.ID)).skip(from).limit(36).toList();
        for (int i = 0; i < items.size(); i++) player.getInventory().setItem(i, new ItemStack(items.get(i)));
    }

    /** Looks at a row of blocks in the yard from the front. */
    private static View weld(String name, double x) { return new View("weld-" + name, YARD.getX() + 2, YARD.getY() + 1.8, YARD.getZ() + 4, (float) Math.toDegrees(Math.atan2(2 - x, -3)), (float) Math.toDegrees(Math.atan2(1.3, Math.hypot(2 - x, 3)))); }

    /** A row of four blocks, with one more on top. */
    private static void weldBlocks(ServerLevel level) {
        BlockPos at = ROOM.offset(YARD);
        for (int x = 0; x < 4; x++) level.setBlockAndUpdate(at.offset(x, 0, 0), Content.CONCRETE.get().defaultBlockState());
        level.setBlockAndUpdate(at.offset(1, 1, 0), Content.CONCRETE.get().defaultBlockState());
        level.players().getFirst().getInventory().setItem(0, Content.WELDER.toStack());
        level.players().getFirst().getInventory().setItem(1, ItemStack.EMPTY);
    }

    /** Clicks the way a player would, some time before the picture. */
    private static void clickWelds(Minecraft mc, String name) {
        mc.player.getInventory().selected = name.startsWith("weld-") || name.startsWith("shoot-") ? 0 : 1;
        mc.options.hideGui = !name.equals("lights-hand") && !name.startsWith("ports-") && !name.startsWith("pins-") && !name.startsWith("body-") && !name.startsWith("shoot-") && !name.equals("sky-hand") && !name.startsWith("weld-") && !name.startsWith("hall-hand-") && !name.equals("hall-gears-pin") && !name.startsWith("hall-wire-");
        var key = switch (name) {
            case "ports-moved", "weld-start", "weld-done", "hall-wire-start", "hall-wire-bend", "hall-wire-unbent" -> mc.options.keyUse;
            case "weld-removed", "hall-wire-cancelled", "hall-wire-removed" -> mc.options.keyAttack;
            default -> null;
        };
        if (key != null) net.minecraft.client.KeyMapping.click(key.getKey());
    }

    /** The screen of a terminal up close, after typing this. */
    private static View system(String name, String line) {
        return hall("system-" + name, 27.5, 2.8, 4, 27.5, 2.55, 2).after(60, level -> {
            terminal(level).act(Terminal.Action.INTERRUPT, "");
            terminal(level).act(Terminal.Action.TYPE, line);
        });
    }

    /** Clicks a machine at the wall with a tablet, and looks at what the tablet does then. */
    private static View tablet(String name, double x, double y) {
        return hall("tablet-" + name, x, y, 3.6, x, y, 1).after(120, level -> {
            ItemStack stack = Content.TABLET.toStack();
            stack.set(Content.CHARGE, 60_000_000);
            level.players().getFirst().getInventory().setItem(1, stack);
        });
    }

    /** Presses keys on the open screen, the way a player would. */
    private static void press(Minecraft mc, String name) {
        if (mc.screen == null) return;
        switch (name) {
            case "hall-system-shell" -> {
                "cat /etc/".chars().forEach(c -> mc.screen.charTyped((char) c, 0));
                mc.screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0);
            }
            case "hall-system-files" -> List.of(GLFW.GLFW_KEY_TAB, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_DOWN).forEach(key -> mc.screen.keyPressed(key, 0, 0));
            case "hall-system-editor" -> {
                List.of(GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_END, GLFW.GLFW_KEY_ENTER).forEach(key -> mc.screen.keyPressed(key, 0, 0));
                "# new".chars().forEach(c -> mc.screen.charTyped((char) c, 0));
            }
            case "hall-tablet-flash" -> mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
            case "hall-system-top" -> mc.screen.keyPressed(GLFW.GLFW_KEY_DOWN, 0, 0);
            default -> {}
        }
    }

    private static void bigDoor(ServerLevel level) { use(level, new BlockPos(52, 3, 10)); }

    private static void ride(ServerLevel level, int floor) {
        ServerPlayer player = level.players().getFirst();
        player.setGameMode(GameType.SURVIVAL);
        terminal(level).act(Terminal.Action.TYPE, "sleep 1; echo " + floor + " > /dev/elevator");
    }

    /** Looks from one point of the hall to another. */
    private static void use(ServerLevel level, BlockPos at) { ((MachineBlockEntity) level.getBlockEntity(ROOM.offset(HALL).offset(at))).use(level.players().getFirst()); }

    /** Leaves the swinging door open by a third. */
    private static void ajar(ServerLevel level) { ((MachineBlockEntity) level.getBlockEntity(ROOM.offset(HALL).offset(22, 12, 4))).receive("data", new Frame("test", "swing_door", Frame.SET, "-30")); }

    private static View hall(String name, double x, double y, double z, double toX, double toY, double toZ) {
        double dx = toX - x, dy = toY - y, dz = toZ - z;
        return new View("hall-" + name, x, 40 + y, z, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
    }

    private Showcase() {}

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        if (SHOTS == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) {
            if (mc.screen instanceof TitleScreen && ++ticks == 20) {
                if (Exhibition.asked()) Exhibition.open(mc);
                else if (Landscape.asked()) Landscape.open(mc);
                else open(mc);
            }
            return;
        }
        if (Exhibition.asked()) {
            mc.setScreen(null);
            mc.getSingleplayerServer().getPlayerList().getPlayers().stream().findFirst().ifPresent(player -> Exhibition.tick(mc, player));
            return;
        }
        if (Landscape.asked()) {
            if (!Landscape.reading()) mc.setScreen(null);
            mc.getSingleplayerServer().getPlayerList().getPlayers().stream().findFirst().ifPresent(player -> Landscape.tick(mc, player));
            return;
        }
        if (mc.screen != null && !VIEWS.get(Math.max(view - 1, 0)).name.startsWith(Screens.PREFIX) && !VIEWS.get(Math.max(view - 1, 0)).name.startsWith(TAB) && !VIEWS.get(Math.max(view - 1, 0)).name.startsWith("hall-system-") && !VIEWS.get(Math.max(view - 1, 0)).name.startsWith("hall-tablet-") && !List.of("hall-screen", "hall-install", "hall-installing", "hall-password", "hall-parts", "hall-typing", "inventory", "inventory-more", "inventory-field", "inventory-crafting", "inventory-small", "inventory-large", "inventory-hd", "inventory-creative", "inventory-disks", "inventory-arms", "shoot-fit-screen-lit", "body-dead", "body-bag", "body-bag-open", "cell-inventory", "cell-case", "cell-menu", "containers-keys", "steam-window").contains(VIEWS.get(Math.max(view - 1, 0)).name)) mc.setScreen(null);
        ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        if (player == null) return;
        ticks++;
        if (view > 0 && VIEWS.get(view - 1).name.equals("body-bag") && ticks == due - 100) mc.player.respawn();
        if (view > 0 && VIEWS.get(view - 1).name.equals("body-bag") && ticks == due - 70) player.connection.teleport(ROOM.getX() + 14, ROOM.getY() + 91, ROOM.getZ() + 14.6, 160, 22);
        if (view > 0 && VIEWS.get(view - 1).name.startsWith("move-")) {
            Course.slowDown(mc);
            Course.run(mc, player, VIEWS.get(view - 1).name.substring(5), due - ticks, COURSE);
        }
        if (view > 0 && VIEWS.get(view - 1).name.startsWith("shoot-")) {
            Course.slowDown(mc);
            Range.run(mc, player, VIEWS.get(view - 1).name.substring(6), due - ticks);
        }
        if (view > 0 && VIEWS.get(view - 1).name.startsWith(SoundRooms.PREFIX)) SoundRooms.run(mc, player, VIEWS.get(view - 1).name, due - ticks);
        if (view > 0 && VIEWS.get(view - 1).name.startsWith(Screens.PREFIX)) Screens.run(mc, player, VIEWS.get(view - 1).name.substring(Screens.PREFIX.length()), ticks - due + VIEWS.get(view - 1).delay);
        if (ticks == 40) mc.getSingleplayerServer().execute(() -> prepare(player));
        if (inventoryAt > 0 && view > 0 && VIEWS.get(view - 1).name.equals("inventory-field")) point(mc, 1, 1);
        if (inventoryAt > 0 && view > 0 && VIEWS.get(view - 1).name.equals("inventory-crafting")) craft(mc, player, ticks - inventoryAt);
        if (inventoryAt > 0 && view > 0) resize(mc, VIEWS.get(view - 1).name, ticks - inventoryAt);
        String shown = VIEWS.get(Math.max(view - 1, 0)).name;
        if (ticks == inventoryAt && (shown.startsWith(TAB) || List.of("inventory-disks", "inventory-creative").contains(shown))) {
            // Opening the creative menu fills its search.
            mc.setScreen(new CreativeModeInventoryScreen(mc.player, mc.player.connection.enabledFeatures(), true));
            var menu = (CreativeModeInventoryScreen) mc.screen;
            for (String words : List.of("disk", "disc", "bluray"))
                LogUtils.getLogger().info("SEARCH {}: {}", words, mc.player.connection.searchTrees().creativeNameSearch().search(words).stream().map(stack -> stack.getHoverName().getString()).toList());
            try {
                var select = CreativeModeInventoryScreen.class.getDeclaredMethod("selectTab", CreativeModeTab.class);
                select.setAccessible(true);
                select.invoke(menu, BuiltInRegistries.CREATIVE_MODE_TAB.get(shown.equals("inventory-creative") ? CreativeModeTabs.INVENTORY.location() : Subvoid.id(shown.startsWith(TAB) ? shown.substring(TAB.length()) : "computers")));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            // To the end, where the disks are.
            for (int i = 0; i < 200 && !shown.startsWith(TAB); i++) menu.mouseScrolled(0, 0, 0, -1);
        } else if (ticks == inventoryAt) mc.setScreen(new InventoryScreen(mc.player));
        if (view > 0) mc.options.keyShift.setDown(VIEWS.get(view - 1).name.equals("hall-wire-unbent") && due - ticks < 35);
        if (view > 0 && ticks == due - 25) clickWelds(mc, VIEWS.get(view - 1).name);
        if (view > 0 && ticks == due - 80 && VIEWS.get(view - 1).name.startsWith("hall-tablet-")) {
            mc.player.getInventory().selected = 1;
            net.minecraft.client.KeyMapping.click(mc.options.keyUse.getKey());
        }
        if (view > 0 && ticks == due - 20) press(mc, VIEWS.get(view - 1).name);
        // A computer that hangs for a moment must not lose its player off the elevator.
        if (view > 0 && due - ticks > 30 && (due - ticks) % 12 == 0 && VIEWS.get(view - 1).name.startsWith("hall-ride")) hang();
        // Drawing takes the whole processor here, and the hills need some of it to get ready
        if (view > 0 && due - ticks > 30 && ticks % 10 == 0 && VIEWS.get(view - 1).name.startsWith("sky-")) pause(300);
        if (ticks < FIRST || ticks < due) return;
        if (view > 0) {
            new File(SHOTS).mkdirs();
            Screenshot.grab(new File(SHOTS), VIEWS.get(view - 1).name + ".png", mc.getMainRenderTarget(), message -> {});
            mc.setScreen(null);
            LOG.info("SHOWCASE {} at {} pictures a second: the player stands at {} here and at {} on the server", VIEWS.get(view - 1).name, mc.getFps(), mc.player.getY() - ROOM.getY() - HALL.getY(), player.getY() - ROOM.getY() - HALL.getY());
            if (VIEWS.get(view - 1).name.startsWith("weld-")) LOG.info("SHOWCASE {}: {} welded, welds {}, tool used {}", VIEWS.get(view - 1).name, Welds.welded(player.level(), ROOM.offset(YARD)).blocks().size(),
                    Welds.at(player.level(), Convert.key(ROOM.offset(YARD))), player.getMainHandItem().getDamageValue());
            if (view == VIEWS.size()) {
                mc.stop();
                return;
            }
        }
        View next = VIEWS.get(view++);
        due = ticks + next.delay;
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.connection.teleport(ROOM.getX() + next.x, ROOM.getY() + next.y - player.getEyeHeight(), ROOM.getZ() + next.z, next.yaw, next.pitch);
        mc.getSingleplayerServer().execute(() -> next.action.accept(player.serverLevel()));
        if (next.name.startsWith("inventory") || next.name.equals("cell-inventory")) inventoryAt = ticks + 30;
        if (next.name.equals("hall-screen") || next.name.startsWith("hall-system-")) MachineBlock.OPENER.accept((MachineBlockEntity) mc.level.getBlockEntity(TERMINAL));
        if (List.of("hall-install", "hall-installing", "hall-password").contains(next.name)) MachineBlock.OPENER.accept((MachineBlockEntity) mc.level.getBlockEntity(TERMINAL.west(4)));
        if (next.name.equals("hall-typing")) MachineBlock.OPENER.accept((MachineBlockEntity) mc.level.getBlockEntity(ROOM.offset(HALL).offset(25, 3, 9)));
        if (next.name.equals("hall-parts")) mc.getSingleplayerServer().execute(() -> ((MachineBlockEntity) player.level().getBlockEntity(ROOM.offset(HALL).offset(31, 2, 10))).use(player));
        if (next.name.startsWith("arms-")) people(mc);
        if (next.name.startsWith("packs-")) carriers(mc, next.name.equals("packs-back") ? 205 : 25);
        if (next.name.equals("lying")) for (int i = 0; i < 3; i++) {
            RemotePlayer person = person(mc, 40 + i, COURSE.getX() - ROOM.getX() + (i == 1 ? 13.5 : 17.5), 0, 180);
            person.moveTo(person.getX(), COURSE.getY() + (i == 1 ? 1.5 : 0), COURSE.getZ() + (i == 0 ? 6.5 : 4.4), 180, 0);
            if (i == 2) person.moveTo(person.getX() - 2.3, COURSE.getY(), COURSE.getZ() + 7.2, 200, 0);
            person.setPose(Pose.SWIMMING);
            for (Arms.Armor piece : Arms.ARMOR.subList(4 * i, 4 * i + 4).stream().map(DeferredItem::get).toList()) person.setItemSlot(piece.getEquipmentSlot(), new ItemStack(piece));
            person.setItemSlot(EquipmentSlot.MAINHAND, Arms.GUNS.get(8 + i).toStack());
        }
        String hand = "hall-hand-";
        if (next.name.equals("hall-wire-start")) mc.getSingleplayerServer().execute(() -> player.getInventory().setItem(1, Content.POWER_WIRES.get(3).toStack()));
        if (next.name.startsWith(hand)) mc.getSingleplayerServer().execute(() -> {
            player.getInventory().setItem(1, new ItemStack(BuiltInRegistries.ITEM.get(Subvoid.id(next.name.substring(hand.length())))));
            // An invisible player has invisible hands.
            player.removeAllEffects();
        });
    }

    private static void hang() { pause(1000); }

    private static void pause(int millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void open(Minecraft mc) {
        ticks = 0;
        mc.options.pauseOnLostFocus = false;
        mc.options.hideGui = true;
        mc.options.renderDistance().set(System.getProperty("subvoid.views", "").contains("sky-") ? 9 : 5);
        mc.options.cloudStatus().set(CloudStatus.OFF);
        mc.options.prioritizeChunkUpdates().set(PrioritizeChunkUpdates.NEARBY);
        // The placeholder lights are weak, and these pictures are for checking shapes.
        mc.options.gamma().set(1.0);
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
                SitePlacer.place(level, SiteTests.site("test-hall"), ROOM.offset(HALL), Rotation.NONE);
            } catch (IOException e) {
                LOG.error("The site did not load", e);
            }
        }
        level.getServer().tell(new TickTask(level.getServer().getTickCount() + 60, () -> report(level)));
    }

    private static void report(ServerLevel level) {
        for (BlockPos pos : BlockPos.betweenClosed(ROOM, ROOM.offset(HALL).offset(56, 15, 12)))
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
        BlockPos generator = put(level, 1, 0, 0, Content.GENERATOR.get(), Direction.SOUTH), battery = put(level, 3, 0, 0, Content.POWER_RIG.get(), Direction.SOUTH);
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

    /** One of each machine that turns, on a row of shafts, under wires that hang in the air. */
    private static void workshop(ServerLevel level) {
        level.setDayTime(6000);
        for (BlockPos floor : BlockPos.betweenClosed(ROOM.offset(35, 110, 0), ROOM.offset(50, 110, 10))) level.setBlockAndUpdate(floor, Content.CONCRETE.get().defaultBlockState());
        BlockPos generator = put(level, 48, 111, 7, Content.GENERATOR.get(), Direction.SOUTH), motor = put(level, 47, 111, 3, Content.MOTOR.get(), Direction.WEST);
        ((MachineBlockEntity) level.getBlockEntity(generator)).use();
        int x = 46;
        for (Block block : List.of(Content.CLUTCH.get(), Content.GEARSHIFT.get(), Content.BRAKE.get())) {
            BlockPos at = put(level, x--, 111, 3, block, Direction.WEST);
            if (block == Content.CLUTCH.get()) ((MachineBlockEntity) level.getBlockEntity(at)).use();
        }
        level.setBlockAndUpdate(ROOM.offset(x--, 111, 3), Content.SHAFT.get().defaultBlockState().setValue(MachineBlock.Shaft.AXIS, Direction.Axis.X));
        put(level, x--, 111, 3, Content.ROPE_PULLEY.get(), Direction.SOUTH);
        level.setBlockAndUpdate(ROOM.offset(x--, 111, 3), Content.COVERED_SHAFT.get().defaultBlockState().setValue(MachineBlock.Shaft.AXIS, Direction.Axis.X));
        put(level, x--, 111, 3, Content.DOOR_DRIVE.get(), Direction.WEST);
        BlockPos[] posts = {ROOM.offset(37, 111, 1), ROOM.offset(48, 111, 1), ROOM.offset(37, 111, 8)};
        for (BlockPos post : posts) {
            for (int y = 0; y < 3; y++) level.setBlockAndUpdate(post.above(y), Content.STEEL_PLATE.get().defaultBlockState());
            level.setBlockAndUpdate(post.above(3), Content.JUNCTION.get().defaultBlockState());
        }
        hang(level, posts[0], "right", posts[1], "left", 1);
        hang(level, posts[2], "front", posts[0], "back", 3);
        hang(level, posts[1], "back", generator, "power", 0);
        hang(level, generator, "power", motor, "power", 0);
    }

    /** Someone with a meter in front of a data switch, who looks at a place on its front. */
    private static View pins(String name, double x, double y) {
        double way = Math.toDegrees(Math.atan2(-(x - 0.5), -2.2)), down = Math.toDegrees(Math.atan2(1.62 - (1 - y), 2.2));
        return new View("pins-" + name, PINS.getX() + 0.5, PINS.getY() + 1.62, PINS.getZ() + 3.2, (float) way, (float) down).after(80, level -> dataSwitch(level, name.equals("spool") ? Content.DATA_WIRE.toStack() : Content.METER.toStack()));
    }

    /** Lamps on a data switch, one of which is switched off by its pin. */
    private static void dataSwitch(ServerLevel level, ItemStack tool) {
        level.setDayTime(6000);
        level.players().getFirst().getInventory().setItem(1, tool);
        BlockPos at = ROOM.offset(PINS);
        if (level.getBlockEntity(at) instanceof MachineBlockEntity) return;
        for (BlockPos floor : BlockPos.betweenClosed(at.offset(-6, -1, -4), at.offset(6, -1, 6))) level.setBlockAndUpdate(floor, Content.CONCRETE.get().defaultBlockState());
        put(level, at, Content.DATA_SWITCH.get(), Direction.SOUTH);
        BlockPos generator = put(level, at.offset(0, 0, -3), Content.GENERATOR.get(), Direction.SOUTH);
        ((MachineBlockEntity) level.getBlockEntity(generator)).use();
        String[] pins = {"1.4", "1.6", "1.9", "2.5", "4.5", "5.5"};
        for (int i = 0; i < pins.length; i++) {
            // The ports of a lamp are underneath, so it hangs on a wall
            BlockPos lamp = at.offset(i < 3 ? -4 + i : i - 1, 1, -2);
            for (int y = 0; y < 2; y++) level.setBlockAndUpdate(lamp.offset(0, -y, -1), Content.CONCRETE.get().defaultBlockState());
            put(level, lamp, Content.LAMP.get(), Direction.SOUTH);
            wire(level, generator, "power", lamp, "power");
            Wiring.connect(level, new PortKey(Convert.key(at), pins[i]), new PortKey(Convert.key(lamp), "data"), List.of(), "subvoid:data_wire", 256);
        }
        MachineBlockEntity box = (MachineBlockEntity) level.getBlockEntity(at);
        box.receive("1.1", new Frame("test", box.address(), Frame.SET, "1.4 0"));
    }

    /** White rooms with lights of one or more colors. */
    private static void lights(ServerLevel level) {
        level.getServer().tickRateManager().setFrozen(false);
        level.setDayTime(18000);
        BlockPos at = ROOM.offset(LIT);
        String[][] rooms = {{"green", "green"}, {"red", "blue"}, {"white", "white"}};
        for (int i = 0; i < rooms.length; i++) {
            BlockPos room = at.offset(10 * i, 0, 0);
            for (BlockPos pos : BlockPos.betweenClosed(room.offset(-1, -1, -1), room.offset(7, 4, 7))) {
                BlockPos in = pos.subtract(room);
                boolean wall = in.getX() < 0 || in.getY() < 0 || in.getZ() < 0 || in.getX() > 6 || in.getY() > 3 || in.getZ() > 6;
                level.setBlockAndUpdate(pos, wall ? Blocks.WHITE_CONCRETE.defaultBlockState() : Blocks.AIR.defaultBlockState());
            }
            level.setBlockAndUpdate(room.offset(3, 0, 1), Blocks.WHITE_CONCRETE.defaultBlockState());
            BlockPos generator = put(level, room.offset(6, 0, 6), Content.GENERATOR.get(), Direction.WEST);
            ((MachineBlockEntity) level.getBlockEntity(generator)).use();
            for (int j = 0; j < 2; j++) lamp(level, room.offset(1 + 4 * j, 3, 2), Content.STRIP_FIXTURE.get(), AttachFace.CEILING, rooms[i][j], generator);
        }
    }

    /** Lights that the player has just put on a wall and on the floor, with both wires. */
    private static void ports(ServerLevel level) {
        level.getServer().tickRateManager().setFrozen(false);
        level.setDayTime(18000);
        BlockPos at = ROOM.offset(LIT).offset(40, 0, 0);
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, -1, 0), at.offset(8, 5, 6)))
            level.setBlockAndUpdate(pos, (pos.getY() < at.getY() || pos.getZ() == at.getZ() ? Content.CONCRETE.get() : Blocks.AIR).defaultBlockState());
        BlockPos generator = put(level, at.offset(0, 0, 1), Content.GENERATOR.get(), Direction.SOUTH), button = put(level, at.offset(5, 0, 1), Content.SWITCH.get(), Direction.SOUTH);
        level.getBlockState(button).getBlock().setPlacedBy(level, button, level.getBlockState(button), level.players().getFirst(), ItemStack.EMPTY);
        for (BlockPos source : List.of(generator, button)) ((MachineBlockEntity) level.getBlockEntity(source)).use();
        List<Block> blocks = List.of(Content.CAGE_LIGHT.get(), Content.STANDARD_ROD.get(), Content.BULKHEAD_LAMP.get(), Content.LAMP.get());
        for (int i = 0; i < blocks.size(); i++) {
            boolean floor = i == 3;
            BlockPos light = floor ? at.offset(3, 0, 1) : at.offset(1 + 2 * i, 2, 1);
            lamp(level, light, blocks.get(i), AttachFace.WALL, "white", null);
            blocks.get(i).setPlacedBy(level, light, level.getBlockState(light), level.players().getFirst(), ItemStack.EMPTY);
            wire(level, generator, "power", light, "power");
            wire(level, button, "data", light, "data");
        }
        // Small devices, each with a wire
        List<Block> devices = List.of(Content.SENSOR.get(), Content.ANTENNA.get(), Content.CALL_PANEL.get(), ((BlockItem) item("industrial_microcontroller", 1).getItem()).getBlock());
        for (int i = 0; i < devices.size(); i++) {
            BlockPos device = put(level, at.offset(2 * i, 3, 1), devices.get(i), Direction.SOUTH);
            devices.get(i).setPlacedBy(level, device, level.getBlockState(device), level.players().getFirst(), ItemStack.EMPTY);
            wire(level, button, "data", device, "data");
        }
        give(level, "data_wire");
    }

    /** A wall with every kind of light. */
    private static void everyLight(ServerLevel level) {
        level.getServer().tickRateManager().setFrozen(false);
        level.setDayTime(18000);
        BlockPos at = ROOM.offset(LIT);
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-2, -1, 14), at.offset(25, 7, 28))) {
            BlockPos in = pos.subtract(at);
            boolean wall = in.getX() < -1 || in.getX() > 24 || in.getY() < 0 || in.getY() > 6 || in.getZ() == 14 || in.getZ() == 28;
            level.setBlockAndUpdate(pos, wall ? Blocks.WHITE_CONCRETE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        List<String> colors = List.of("white", "red", "green", "blue", "amber", "cyan", "purple", "warm", "magenta", "yellow", "orange", "blue", "amber", "red", "cyan");
        // From one light to the next
        BlockPos[] before = {put(level, at.offset(4, 0, 18), Content.GENERATOR.get(), Direction.SOUTH), put(level, at.offset(-1, 0, 18), Content.GENERATOR.get(), Direction.SOUTH)};
        for (BlockPos generator : before) ((MachineBlockEntity) level.getBlockEntity(generator)).use();
        for (int i = 0; i < Content.LIGHTS.size(); i++) {
            Block block = Content.LIGHTS.get(i).get();
            boolean floor = List.of(Content.WORK_LANTERN.get(), Content.FLOODLIGHT.get(), Content.GROUND_MARKER.get(), Content.HAZARD_BEACON.get()).contains(block);
            BlockPos place = at.offset(i % 8 * 3 + 1, floor ? 0 : i < 8 ? 4 : 2, floor ? 16 : 15);
            lamp(level, place, block, floor ? AttachFace.FLOOR : AttachFace.WALL, colors.get(i), null);
            // The emergency light only shines without power
            if (block == Content.EMERGENCY_LIGHT.get()) continue;
            if (!wire(level, before[i / 8], "power", place, "power")) hang(level, before[i / 8], "power", place, "power", 0);
            before[i / 8] = place;
        }
    }

    /** The same wall after a fight: of each three lights one is whole, one is cracked and one is broken. */
    private static void shotLights(ServerLevel level) {
        everyLight(level);
        int i = 0;
        for (BlockPos at : BlockPos.betweenClosed(ROOM.offset(LIT).offset(-1, 0, 15), ROOM.offset(LIT).offset(24, 6, 16))) {
            BlockState state = level.getBlockState(at);
            if (state.hasProperty(Glass.STATE)) level.setBlockAndUpdate(at, state.setValue(Glass.STATE, Glass.State.values()[i++ % 3]));
        }
    }

    /** Two displays that work, one with a broken corner and one of armored screens with a crack, and a broken terminal below. */
    private static void shotScreens(ServerLevel level) {
        monitors(level);
        for (int x : new int[] {29, 30}) for (int y = 112; y < 114; y++) put(level, x, y, 5, Content.ARMORED_SCREEN.get(), Direction.SOUTH);
        for (int x : new int[] {26, 30}) {
            BlockPos at = ROOM.offset(x, 112, 5);
            level.setBlockAndUpdate(at, level.getBlockState(at).setValue(Glass.STATE, x == 26 ? Glass.State.BROKEN : Glass.State.CRACKED));
        }
        BlockPos terminal = put(level, 27, 111, 6, Content.TERMINAL.get(), Direction.SOUTH);
        level.setBlockAndUpdate(terminal, level.getBlockState(terminal).setValue(Glass.STATE, Glass.State.BROKEN));
    }

    private static void lamp(ServerLevel level, BlockPos at, Block block, AttachFace face, String color, BlockPos generator) {
        BlockState state = block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
        level.setBlockAndUpdate(at, state.hasProperty(BlockStateProperties.ATTACH_FACE) ? state.setValue(BlockStateProperties.ATTACH_FACE, face) : state);
        ((MachineBlockEntity) level.getBlockEntity(at)).receive("data", new Frame("test", "light", Frame.SET, color));
        if (generator != null) hang(level, generator, "power", at, "power", 0);
    }

    private static void give(ServerLevel level, String name) {
        ServerPlayer player = level.players().getFirst();
        player.removeAllEffects();
        player.getInventory().setItem(1, name.endsWith("_charged") ? PowerCellItem.full(Content.cell(PowerCell.LAPOTRON).getItem()) : item(name, 1));
    }

    private static void hang(ServerLevel level, BlockPos a, String portA, BlockPos b, String portB, int color) {
        WireSpoolItem wire = Content.POWER_WIRES.get(color).get();
        LOG.info("SHOWCASE hanging wire {} to {}: {}", portA, portB, Wiring.connect(level, new PortKey(Convert.key(level.getBlockState(a).is(Content.STEEL_PLATE.get()) ? a.above(3) : a), portA),
                new PortKey(Convert.key(level.getBlockState(b).is(Content.STEEL_PLATE.get()) ? b.above(3) : b), portB), List.of(), true, BuiltInRegistries.ITEM.getKey(wire).toString(), wire.capacity));
    }

    private static BlockPos put(ServerLevel level, int x, int y, int z, Block block, Direction facing) { return put(level, ROOM.offset(x, y, z), block, facing); }

    private static BlockPos put(ServerLevel level, BlockPos pos, Block block, Direction facing) {
        level.setBlockAndUpdate(pos, block.defaultBlockState().setValue(MachineBlock.Facing.FACING, facing));
        return pos;
    }

    private static boolean wire(ServerLevel level, BlockPos a, String portA, BlockPos b, String portB) {
        long start = System.nanoTime();
        WireSpoolItem wire = (portA.equals("data") ? Content.DATA_WIRE : Content.POWER_WIRES.getFirst()).get();
        var outcome = Wiring.connect(level, new PortKey(Convert.key(a), portA), new PortKey(Convert.key(b), portB), List.of(), BuiltInRegistries.ITEM.getKey(wire).toString(), wire.capacity);
        LOG.info("SHOWCASE wire {} to {}: {} in {} ms", portA, portB, outcome, (System.nanoTime() - start) / 1_000_000);
        return outcome == Wiring.Outcome.CONNECTED;
    }
}
