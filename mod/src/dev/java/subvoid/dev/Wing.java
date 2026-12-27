package subvoid.dev;

import com.mojang.datafixers.util.Pair;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Guns;
import subvoid.mod.content.Arms;
import subvoid.mod.content.Building;
import subvoid.mod.content.Content;
import subvoid.mod.wiring.SitePlacer;

/**
 * The second building of the {@link Exhibition}, across a courtyard from the first: the site {@code sites/showcase-wing.site.json}, with doors that the
 * places of the world have too, power plants, things in the containers, and buttons. Its floor is at 5.
 */
final class Wing {
    private static final Logger LOG = LoggerFactory.getLogger(Wing.class);
    /** Where it begins, seen from the first building, and how large it is. */
    static final BlockPos AT = new BlockPos(0, -4, 35);
    static final int WIDTH = 124, HEIGHT = 21, LENGTH = 38;
    private static final int FLOOR = 5, FRONT = 16, WELL = 60;
    /** How far away the closest place of each kind may be, in steps of the grid that they are on. */
    private static final int REACH = 12;
    private static final String AWAY = "execute as @e[type=subvoid:guard,tag=show] run tp @s ~ -400 ~";
    private static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;

    private final ServerLevel level;
    private final BlockPos at;

    private Wing(ServerLevel level, BlockPos at) {
        this.level = level;
        this.at = at;
    }

    static void build(ServerLevel level, BlockPos corner) {
        Wing wing = new Wing(level, corner.offset(AT));
        try {
            SitePlacer.place(level, SiteTests.site("showcase-wing"), wing.at, Rotation.NONE);
            wing.piece("door_steel_left", 10, FLOOR + 1, FRONT);
            wing.piece("door_shutter_right", 30, FLOOR + 1, FRONT);
            wing.piece("door_glass_left", 46, FLOOR + 1, FRONT);
            wing.piece("door_armor_right", 104, FLOOR + 1, FRONT);
            wing.piece("gate_steel", 74, FLOOR, FRONT + 1);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        wing.stores();
        wing.blocks();
        wing.networks();
        wing.steam();
        wing.guards();
        wing.glow();
        LOG.info("WING looks for places");
        wing.places();
        LOG.info("WING stands");
    }

    /** A part of the levels under a power plant. */
    private void piece(String name, int x, int y, int z) throws IOException {
        try (InputStream in = Subvoid.class.getResourceAsStream("/data/subvoid/sites/plant_deep/" + name + ".nbt")) {
            if (in == null) throw new IOException("There is no piece called " + name);
            SitePlacer.place(level, NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap()), at.offset(x, y, z), Rotation.NONE);
        }
    }

    // Letters and things, by their place in this building

    private void title(double x, String words) { Exhibition.text(level, x, AT.getY() + 10.1, AT.getZ() + FRONT - 0.03, N, 2, 14, "aqua", words); }

    private void label(double x, double y, double z, Direction way, double wide, String words) { Exhibition.label(level, x, y + AT.getY(), z + AT.getZ(), way, wide, words); }

    /** Letters for people far away, on the north wall of the hall. */
    private void sign(double x, double y, String words) { Exhibition.text(level, x, y + AT.getY(), AT.getZ() + FRONT + 1.05, S, 1, 13, "white", words); }

    private void show(double x, double y, double z, Direction way, double size, ItemStack stack) { Exhibition.show(level, x, y + AT.getY(), z + AT.getZ(), way, size, stack, ""); }

    private void button(int x, int y, int z, String title, String... commands) { Exhibition.button(level, x, y + AT.getY(), z + AT.getZ(), S, title, commands); }

    private void put(int x, int y, int z, List<ItemStack> items) {
        Container inside = (Container) level.getBlockEntity(at.offset(x, y, z));
        for (int i = 0; i < items.size() && i < inside.getContainerSize(); i++) inside.setItem(i, items.get(i).copy());
    }

    private static ItemStack item(String name, int count) { return Exhibition.item(name, count); }

    // Rooms

    /** Light without a lamp, as in the first building. */
    private void glow() {
        for (int x : new int[] {8, 15, 24, 30, 36, 45, 51, 104, 110, 117}) for (int z : new int[] {19, 25, 31}) Exhibition.glow(level, x, 8 + AT.getY(), z + AT.getZ(), 11);
        for (int x = 60; x < 100; x += 6) for (int y : new int[] {8, 14}) for (int z : new int[] {17, 24, 32}) Exhibition.glow(level, x, y + AT.getY(), z + AT.getZ(), 11);
    }

    private void stores() {
        title(12, "STORAGE AND LOCKS");
        List<ItemStack> guns = Arms.GUNS.stream().map(gun -> gun.toStack()).filter(gun -> Guns.gun(gun) != null).map(Exhibition::loaded).toList();
        put(6, 6, 32, List.of(item("lithium_cell", 4), item("red_wire", 64)));
        put(6, 7, 32, List.of(item("canned_food", 4), item("water", 4)));
        put(8, 6, 32, List.of(item("medkit", 1), item("ammo_5_56mm", 64), item("crowbar", 1), item("hdd_disk", 1), item("ration", 4), item("bandage", 8)));
        put(8, 7, 32, List.of(item("canned_food", 4), item("fuel_can", 1), item("painkillers", 4), item("data_wire", 64)));
        put(10, 6, 32, guns.subList(0, 5));
        put(10, 7, 32, guns.subList(5, Math.min(10, guns.size())));
        put(13, 6, 32, java.util.Collections.nCopies(12, item("water", 1)));
        put(16, 6, 32, List.of(item("lapotron_crystal", 1), item("energy_crystal", 2), Content.BACKPACKS.getLast().toStack()));
        put(6, 6, 21, List.of(item("steel_plate", 64), item("concrete", 64)));
        put(6, 7, 21, List.of(item("lab_tile", 64), item("corrugated_steel", 64)));
        put(6, 6, 25, List.of(item("shaft", 64), item("motor", 8), item("gearshift", 8)));
        put(6, 6, 26, List.of(item("ammo_5_56mm", 64), item("ammo_5_56mm", 64)));
        put(6, 7, 25, List.of(item("medkit", 2), item("bandage", 16)));
        Exhibition.crate(level, 17, 6 + AT.getY(), 22 + AT.getZ(), List.of(item("crowbar", 1), item("welder", 1), item("tablet", 1), item("programmer", 1), item("industrial_microcontroller", 4), item("emp_charge", 8), item("meter", 1), Arms.MELEE.stream().map(tool -> tool.toStack()).filter(subvoid.mod.arms.MeleeItem::wrench).findFirst().orElseThrow()));
        label(17.5, 7.2, 22.5, W, 3, "Tools to get in");
        label(12, 8.75, 31.95, N, 13, "Amber is locked and green is open. A code, the network, a crowbar, a welding tool or a pulse gets you in");
        label(18.95, 9.2, 28.5, W, 5, "Hints are on this terminal");
        for (int i = 0; i < Content.BACKPACKS.size(); i++) show(5.08, 9.6, 21 + 2.4 * i, E, 1.5, Content.BACKPACKS.get(i).toStack());
        label(5.05, 11.1, 24.6, E, 8, "Backpacks. Right click with one in hand to wear it");
    }

    private void blocks() {
        title(30.5, "BUILDING BLOCKS");
        List<BlockPos> places = new ArrayList<>();
        List<Direction> ways = new ArrayList<>();
        for (int y : new int[] {11, 9, 7}) {
            for (int z = 19; z <= 33; z += 2) { places.add(new BlockPos(20, y, z)); ways.add(E); }
            if (y > 7) for (int x = 21; x <= 39; x += 2) { places.add(new BlockPos(x, y, 34)); ways.add(N); }
            for (int z = 33; z >= 19; z -= 2) { places.add(new BlockPos(40, y, z)); ways.add(W); }
        }
        for (int y : new int[] {11, 9, 7}) for (int x = 35; x <= 39; x += 2) { places.add(new BlockPos(x, y, FRONT + 1)); ways.add(S); }
        List<Block> all = new ArrayList<>();
        // Those that hold things are next door
        for (var block : Building.all()) if (!block.getId().getPath().matches(".*(crate|case|locker|rack|fridge|safe)")) all.add(block.get());
        LOG.info("WING {} blocks for {} places", all.size(), places.size());
        for (int i = 0; i < Math.min(all.size(), places.size()); i++) {
            BlockState state = all.get(i).defaultBlockState();
            Direction way = ways.get(i);
            BlockPos pos = places.get(i);
            if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, way);
            level.setBlock(at.offset(pos), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            name(pos, way, all.get(i));
        }
        for (int i = 0; i < Content.LIT_BLOCKS.size(); i++) name(new BlockPos(39 - 2 * i, 7, 34), N, Content.LIT_BLOCKS.get(i).get());
        label(27.5, 8.9, 17.05, S, 5, "Each switch adds a lamp of 5,500 lumens. They add up");
        List<ItemStack> stacks = all.stream().map(block -> new ItemStack(block, 64)).toList();
        for (int from = 0; from < stacks.size(); from += 27) Exhibition.crate(level, 29 + from / 27, 6 + AT.getY(), 26 + AT.getZ(), stacks.subList(from, Math.min(from + 27, stacks.size())));
        label(30.5, 7.2, 26.5, N, 4, "Take what you like");
    }

    private void name(BlockPos pos, Direction way, Block block) {
        Exhibition.text(level, pos.getX() + 0.5 + way.getStepX() * 0.52, pos.getY() + AT.getY() - 0.3, pos.getZ() + AT.getZ() + 0.5 + way.getStepZ() * 0.52, way, 0.42, 1.9, "gray", block.getName().getString());
    }

    private void networks() {
        title(48.5, "NETWORKS");
        label(42.05, 9.6, 24, E, 6, "The office, 10.1.1.0/24");
        label(54.95, 9.6, 24, W, 6, "The laboratory, 10.1.2.0/24");
        label(48.5, 8.4, 30.95, N, 3, "The router joins them");
        label(52.5, 10.3, 34.95, N, 3.5, "For tablets: wifi join GUESTS welcome");
    }

    private void steam() {
        title(78, "STEAM AND NUCLEAR POWER");
        label(78, 9.6, 16.95, N, 6, "Use the switch to lift the blast door");
        BlockPos pool = at.offset(57, FLOOR, 18), core = at.offset(83, FLOOR, 18);
        Plant.pool(level, pool, 3, Plant.POOL_SCRIPT);
        Plant.reactor(level, core, Plant.SCRIPT);
        sign(64, 13.6, "A reactor that people build themselves. Fuel stands in the water, and a chip hangs control rods between it. Go up to look inside");
        sign(91, 13.6, "The simple reactor. Its layout would melt without the chip, which pulls the rods only as far as is safe");
        // Outside
        Plant.well(level, at.offset(84, FLOOR, 2), WELL);
        for (int x = 0; x < 10; x++) for (int y = 1; y <= 4; y++) level.setBlock(at.offset(85 + x, FLOOR + y, 1), (y == 4 ? Content.STEEL_PLATE : Content.CONCRETE).get().defaultBlockState(), Block.UPDATE_ALL);
        label(90, 9.4, 2.05, S, 9, "A geothermal tap on a well of " + WELL + " blocks. Hot rock boils the water");
    }

    private void guards() {
        title(110, "GUARDS");
        for (int x = 109; x <= 115; x++) for (int y = 6; y <= 11; y++) for (int z : new int[] {FRONT - 1, FRONT + 1}) level.setBlock(at.offset(x, y, z), Content.STEEL_PLATE.get().defaultBlockState(), Block.UPDATE_ALL);
        // People should see well through it
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(102, 7, 21), at.offset(115, 9, 21))) level.setBlock(pos, Blocks.GLASS.defaultBlockState(), Block.UPDATE_ALL);
        for (int i = 0; i < 4; i++) {
            mark(103.5 + i, 32.5 - i % 2 * 2, i == 0 ? "red_leader" : "red_guard");
            mark(119.5 - i, 23.5 + i % 2 * 2, i == 0 ? "blue_leader" : "blue_guard");
        }
        String[] red = squad("red"), blue = squad("blue");
        button(110, 8, FRONT + 1, "Two squads that fight", red[0], red[1], blue[0], blue[1]);
        button(112, 8, FRONT + 1, "One squad, for you", red[0], red[1]);
        button(114, 8, FRONT + 1, "Send them away", AWAY, "execute positioned " + place(111, 6, 28) + " run kill @e[type=item,distance=..16]");
        label(109, 10.4, 20.95, N, 12, "Guards leave people in creative mode alone. In survival mode they do not, and glass does not stop every round");
        label(118.5, 9.4, 20.95, N, 4, "The way in: 2468");
        label(110.5, 10.6, 34.95, N, 12, "Bullets break lights and screens. Mend them with a wrench");
    }

    private void mark(double x, double z, String name) {
        Marker marker = EntityType.MARKER.create(level);
        marker.moveTo(at.getX() + x, at.getY() + 6, at.getZ() + z, 0, 0);
        marker.addTag(name);
        level.addFreshEntity(marker);
    }

    private static String[] squad(String side) {
        String summon = " run summon subvoid:guard ~ ~ ~ {Faction:\"" + side + "\",Tags:[\"show\"],Leader:";
        return new String[] {"execute at @e[type=marker,tag=" + side + "_leader]" + summon + "1b}", "execute at @e[type=marker,tag=" + side + "_guard]" + summon + "0b}"};
    }

    /** For pictures. */
    static void fight(ServerLevel level) { for (String side : List.of("red", "blue")) for (String command : squad(side)) run(level, command); }

    static void calm(ServerLevel level) { run(level, AWAY); }

    private static void run(ServerLevel level, String command) { level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withSuppressedOutput(), command); }

    private String place(int x, int y, int z) {
        BlockPos pos = at.offset(x, y, z);
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    /** A wall with a button for the closest place of each kind, and a post with a button for the way back at each. */
    private void places() {
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(5, 6, 1), at.offset(21, 10, 3))) level.setBlock(pos, (pos.getY() - at.getY() == 6 || pos.getY() - at.getY() == 10 ? Content.STEEL_PLATE : Content.CONCRETE).get().defaultBlockState(), Block.UPDATE_ALL);
        Exhibition.text(level, 13.5, AT.getY() + 9.6, AT.getZ() + 4.03, S, 2, 16, "gold", "PLACES IN THE WORLD");
        label(13.5, 6.2, 4.03, S, 12, "Each button takes you to the closest one. A button there brings you back");
        int x = 7;
        for (var each : List.of(Map.entry("outpost", "Outpost"), Map.entry("warehouse", "Warehouse"), Map.entry("station", "Freight station"), Map.entry("plant", "Power plant"), Map.entry("airfield", "Airfield"), Map.entry("base", "Military base"), Map.entry("lab", "Research complex"))) {
            BlockPos there = closest(each.getKey());
            if (there == null) LOG.error("WING no {} close enough", each.getKey());
            else button(x, 8, 3, each.getValue(), "tp @p " + there.getX() + ".5 " + there.getY() + " " + there.getZ() + ".5 0 0");
            x += 2;
        }
    }

    /** Beside the closest one, on the ground. */
    private BlockPos closest(String name) {
        Holder<Structure> structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, Subvoid.id(name)));
        Pair<BlockPos, Holder<Structure>> found = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(structure), at, REACH, false);
        if (found == null) return null;
        BlockPos middle = found.getFirst();
        var start = level.getChunk(middle.getX() >> 4, middle.getZ() >> 4, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure.value());
        BoundingBox box = start == null || !start.isValid() ? new BoundingBox(middle) : start.getBoundingBox();
        int x = (box.minX() + box.maxX()) / 2, z = box.minZ() - 8;
        level.getChunk(x >> 4, z >> 4);
        BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
        LOG.info("WING {} at {}, {} blocks away", name, ground, (int) Math.sqrt(ground.distSqr(at)));
        // The post for the way back, behind whoever arrives and looks south
        BlockPos post = ground.offset(0, 0, -3), home = at.offset(13, 6, 7);
        for (int y = -3; y <= 2; y++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 0; dz++) level.setBlock(post.offset(dx, y, dz), Content.STEEL_PLATE.get().defaultBlockState(), Block.UPDATE_ALL);
        BlockPos from = post.subtract(at.subtract(AT));
        Exhibition.button(level, from.getX(), from.getY() + 1, from.getZ(), S, "Back", "tp @p " + home.getX() + ".5 " + home.getY() + " " + home.getZ() + ".5 180 0");
        return ground;
    }
}
