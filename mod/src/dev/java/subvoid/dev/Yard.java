package subvoid.dev;

import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.DeferredBlock;
import subvoid.api.Frame;
import subvoid.api.PortKey;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Arms;
import subvoid.mod.content.Building;
import subvoid.mod.content.Content;
import subvoid.mod.content.Locker;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.sky.Skies;
import subvoid.mod.wiring.Wiring;

/** Building blocks for pictures: all of them in rows, and a small outpost that uses them. */
final class Yard {
    static final int LONG = 26;
    private final ServerLevel level;
    private final BlockPos at;

    private Yard(ServerLevel level, BlockPos at) {
        this.level = level;
        this.at = at;
    }

    private void set(int x, int y, int z, BlockState state) { level.setBlockAndUpdate(at.offset(x, y, z), state); }

    private void set(int x, int y, int z, DeferredBlock<?> block) { set(x, y, z, block.get().defaultBlockState()); }

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, Block block) { for (BlockPos pos : BlockPos.betweenClosed(at.offset(x0, y0, z0), at.offset(x1, y1, z1))) level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS); }

    private static BlockState facing(DeferredBlock<?> block, Direction facing) { return block.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing); }

    private static <T extends Comparable<T>> BlockState with(DeferredBlock<?> block, Property<T> property, T value) { return block.get().defaultBlockState().setValue(property, value); }

    private void clear(int deep) {
        level.getServer().tickRateManager().setFrozen(false);
        level.setDayTime(1700);
        Skies.set(level, "overcast_ash");
        fill(-2, 0, -2, LONG + 1, 14, deep, Blocks.AIR);
        fill(-2, -1, -2, LONG + 1, -1, deep, Content.CONCRETE.get());
    }

    /** Every block by itself, toward the south. */
    static void rows(ServerLevel level, BlockPos at) {
        Yard yard = new Yard(level, at);
        yard.clear(16);
        int i = 0;
        for (var block : Stream.concat(Building.all().stream(), Content.LIT_BLOCKS.stream()).toList()) {
            BlockState state = block.get().defaultBlockState();
            if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
            yard.set(i % 12 * 2 + 1, 2 * (6 - i / 12), 0, state);
            i++;
        }
    }

    private void conduit(DeferredBlock<?> block, int x, int y, int z, Direction... sides) {
        BlockState state = block.get().defaultBlockState().setValue(PipeBlock.NORTH, false).setValue(PipeBlock.SOUTH, false);
        for (Direction side : sides) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), true);
        level.setBlock(at.offset(x, y, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    static void outpost(ServerLevel level, BlockPos at) {
        Yard yard = new Yard(level, at);
        yard.clear(16);
        yard.build();
    }

    private void build() {
        fill(0, -1, 4, 25, -1, 12, Building.INDUSTRIAL_FLOOR.get());
        fill(8, -1, 3, 13, -1, 8, Building.RAISED_FLOOR.get());
        fill(14, -1, 5, 16, -1, 12, Building.DIAMOND_PLATE.get());
        // A bunker with a slit, a window and a hazard stripe
        fill(0, 0, 2, 6, 3, 2, Building.RAW_CONCRETE.get());
        for (int x = 0; x < 7; x++) {
            set(x, 0, 2, Building.HAZARD_CONCRETE);
            set(x, 3, 2, Building.REINFORCED_CONCRETE);
        }
        for (int x : new int[] {2, 3}) set(x, 1, 2, Building.EMBRASURE);
        set(5, 1, 2, Building.VIEWPORT);
        for (int y = 0; y < 4; y++) for (int x : new int[] {-1, 7}) set(x, y, 3, Building.CONCRETE_PILLAR);
        // A control room behind glass
        for (int x = 8; x < 13; x++) {
            set(x, 0, 2, Building.BUNKER_WALL);
            for (int y = 1; y < 3; y++) set(x, y, 2, x < 10 ? Building.REINFORCED_GLASS : x < 11 ? Building.TINTED_GLASS : x < 12 ? Building.CONTAINMENT_GLASS : Building.WIRE_GLASS);
            set(x, 3, 2, Building.RIVETED_ARMOR);
        }
        for (int x = 7; x < 14; x++) set(x, 4, 3, with(Building.I_BEAM, RotatedPillarBlock.AXIS, Direction.Axis.X));
        for (int y = 0; y < 4; y++) set(13, y, 3, Building.H_COLUMN);
        // A container with its doors open, and a closed one
        for (int c = 0; c < 2; c++) {
            int x = 19 + c * 3, z = 4;
            DeferredBlock<?> wall = c == 0 ? Building.OLIVE_CONTAINER : Building.SLATE_CONTAINER;
            for (int y = 0; y < 2; y++) {
                for (int d = 0; d < 3; d++) {
                    set(x, y, z - d, facing(wall, Direction.WEST));
                    set(x + 1, y, z - d, facing(wall, Direction.EAST));
                }
                for (int side = 0; side < 2; side++)
                    set(x + side, y, z + 1, facing(Building.CONTAINER_DOOR, Direction.SOUTH).setValue(BlockStateProperties.DOOR_HINGE, side == 0 ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT).setValue(BlockStateProperties.OPEN, c == 0));
            }
        }
        // A tank, and pipes from it
        for (int y = 0; y < 3; y++) {
            set(2, y, 6, facing(Building.SILO, Direction.NORTH));
            set(3, y, 6, facing(Building.SILO, Direction.EAST));
            set(3, y, 7, facing(Building.SILO, Direction.SOUTH));
            set(2, y, 7, facing(Building.SILO, Direction.WEST));
        }
        conduit(Building.HEAVY_PIPE, 4, 0, 7, Direction.WEST, Direction.EAST);
        conduit(Building.HEAVY_PIPE, 5, 0, 7, Direction.WEST, Direction.EAST, Direction.UP);
        conduit(Building.HEAVY_PIPE, 6, 0, 7, Direction.WEST, Direction.SOUTH);
        conduit(Building.HEAVY_PIPE, 6, 0, 8, Direction.NORTH, Direction.SOUTH);
        conduit(Building.HEAVY_PIPE, 5, 1, 7, Direction.DOWN, Direction.UP);
        conduit(Building.VENT_DUCT, 8, 5, 3, Direction.EAST, Direction.SOUTH);
        for (int x = 9; x < 13; x++) conduit(Building.VENT_DUCT, x, 5, 3, Direction.WEST, Direction.EAST);
        conduit(Building.VENT_DUCT, 13, 5, 3, Direction.WEST, Direction.UP);
        // A walkway with stairs and ladders
        for (int x = 14; x < 18; x++) set(x, 2, 2, x < 16 ? Building.GRATING : Building.CROSS_BRACE);
        for (int y = 0; y < 2; y++) {
            set(15, y, 2 + 2 - y, facing(Building.GRATE_STAIRS, Direction.NORTH));
            set(17, y, 3, facing(y == 0 ? Building.LADDER : Building.CAGED_LADDER, Direction.SOUTH));
            set(17, y, 2, Building.LATTICE_TRUSS);
            set(14, y, 2, Building.LATTICE_TRUSS);
        }
        set(15, 0, 3, Building.GUSSET_FRAME);
        // Loose things
        set(9, 0, 6, facing(Building.STORAGE_CRATE, Direction.SOUTH));
        set(10, 0, 6, facing(Building.STORAGE_CRATE, Direction.SOUTH));
        set(12, 0, 6, facing(Building.EXHAUST_FAN, Direction.SOUTH));
        set(17, 0, 8, Building.FLOOR_HATCH);
        set(18, 0, 8, with(Building.FLOOR_HATCH, BlockStateProperties.OPEN, true).setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
        for (int x = 20; x < 24; x++) for (int y = 0; y < 2; y++) set(x, y, 8, Building.RETAINING_WALL);
        set(24, 0, 9, Building.FOOTING);
        set(25, 0, 6, Building.CONTAINER_POST);
        for (int x = 8; x < 12; x++) set(x, 4, 5, with(Building.CABLE_TRAY, BlockStateProperties.HORIZONTAL_AXIS, Direction.Axis.X));
        for (int x = 0; x < 26; x++) for (int y = 0; y < 7; y++) set(x, y, -1, x < 4 ? Building.CINDERBLOCK : x < 8 ? Building.CORRUGATED_STEEL : x < 12 ? Building.OLIVE_SIDING : x < 16 ? Building.FORMWORK : x < 20 ? Building.OCHRE_SIDING : x < 23 ? Building.SLATE_SIDING : Building.BOLTED_PLATE);
    }

    private static BlockState named(String name) { return BuiltInRegistries.BLOCK.get(Subvoid.id(name)).defaultBlockState(); }

    /** A light in one of the colors, with its wire out of sight: behind it, on the roof or below the floor. */
    private void lit(int x, int y, int z, String name, Direction facing, String color, Direction hidden) {
        set(x, y, z, named(name).setValue(BlockStateProperties.HORIZONTAL_FACING, facing));
        BlockPos pos = at.offset(x, y, z);
        MachineBlockEntity light = (MachineBlockEntity) level.getBlockEntity(pos);
        light.receive("data", new Frame("test", "light", Frame.SET, color));
        // As if a wrench had moved its ports there
        CompoundTag saved = light.saveWithFullMetadata(level.registryAccess());
        saved.putString("wires", hidden == Direction.UP ? "up" : hidden == Direction.DOWN ? "down" : "south");
        light.loadWithComponents(saved, level.registryAccess());
        var wire = Content.POWER_WIRES.getFirst();
        List<BlockPos> places = hidden == Direction.UP ? List.of(pos.offset(1, 1, 0)) : hidden == Direction.DOWN ? List.of(pos.offset(0, -3, 0), pos.offset(1, -3, 0), pos.offset(1, -4, 1))
                : List.of(pos.offset(0, 0, -2), pos.offset(0, -1, -2), pos.offset(0, -2, -2), pos.offset(1, -2, -3));
        for (BlockPos generator : places) {
            if (!level.getBlockState(generator).isAir()) continue;
            level.setBlockAndUpdate(generator, Content.GENERATOR.get().defaultBlockState());
            ((MachineBlockEntity) level.getBlockEntity(generator)).use();
            PortKey from = new PortKey(Convert.key(generator), "power"), to = new PortKey(Convert.key(pos), "power");
            for (boolean hang : new boolean[] {false, true})
                if (Wiring.connect(level, from, to, List.of(), hang, wire.getId().toString(), wire.get().capacity) == Wiring.Outcome.CONNECTED) return;
            level.removeBlock(generator, false);
        }
        LogUtils.getLogger().warn("No wire to {} at {}", name, pos);
    }

    /** Lamps behind every kind of glass, in the air above and under water below. */
    static void glows(ServerLevel level, BlockPos at) {
        Yard yard = new Yard(level, at);
        yard.clear(16);
        List<BlockState> panes = List.of(Blocks.AIR.defaultBlockState(), named("reinforced_glass"), named("tinted_glass"), named("containment_glass"), named("wire_mesh_glass"), named("framed_window"), named("armored_viewport"),
                Blocks.GLASS.defaultBlockState(), Blocks.RED_STAINED_GLASS.defaultBlockState(), Blocks.LIME_STAINED_GLASS.defaultBlockState(), Blocks.TINTED_GLASS.defaultBlockState(), Blocks.BLUE_STAINED_GLASS.defaultBlockState());
        for (int x = 0; x < 26; x++) for (int y = 0; y < 7; y++) for (int z = 1; z < 4; z++) {
            boolean pillar = x % 2 == 0 || x > 23, floor = y == 0 || y == 3 || y == 6;
            BlockState pane = panes.get(Math.min(x / 2, panes.size() - 1));
            yard.set(x, y, z, z == 1 || pillar || floor ? named("concrete") : z < 3 ? (y < 3 ? Blocks.WATER : Blocks.AIR).defaultBlockState() : y < 3 && pane.isAir() ? Blocks.GLASS.defaultBlockState() : pane);
        }
        String[] colors = {"white", "cyan", "white", "green", "white", "red", "white", "amber", "white", "white", "white", "blue"};
        for (int i = 0; i < panes.size(); i++) for (int y : new int[] {1, 4}) yard.lit(2 * i + 1, y, 1, "frosted_industrial_cube", Direction.SOUTH, colors[i], Direction.NORTH);
        level.setDayTime(18000);
        Skies.set(level, "nebula_night");
        level.getServer().tickRateManager().setFrozen(false);
    }

    /** Water, glass and one of everything that shines, with a row of lamps. */
    static void mirrors(ServerLevel level, BlockPos at, boolean night) {
        Yard yard = new Yard(level, at);
        yard.clear(16);
        for (int x = 0; x < 26; x++) for (int z = 0; z < 16; z++) {
            boolean pool = x > 1 && x < 13 && z > 3 && z < 13;
            for (int y = -3; y < 0; y++) yard.set(x, y, z, pool && y > -3 ? Blocks.WATER.defaultBlockState() : y == -1 && x > 13 ? named(z < 6 ? "steel_plate" : z < 11 ? "lab_tile" : "diamond_plate") : named("concrete"));
        }
        Block[] shown = {Blocks.IRON_BLOCK, Blocks.GOLD_BLOCK, Blocks.COPPER_BLOCK, Blocks.POLISHED_BLACKSTONE, Blocks.STONE_BRICKS, Blocks.OAK_PLANKS, Blocks.DEEPSLATE_TILES, Blocks.OBSIDIAN, Blocks.DIAMOND_BLOCK, Blocks.COBBLESTONE};
        for (int i = 0; i < shown.length; i++) for (int y = 0; y < 3; y++) yard.set(14 + i, y, 1, shown[i].defaultBlockState());
        String[] walls = {"corrugated_steel", "olive_siding", "blue_steel_plates", "tie_hole_concrete", "heavy_riveted_armor", "orange_blast_panel"};
        for (int x = 1; x < 13; x++) for (int y = 0; y < 5; y++) yard.set(x, y, 1, named(walls[(x - 1) / 2]));
        for (int i = 0; i < 3; i++) yard.lit(3 + 4 * i, 3, 2, "bulkhead_wall_lamp", Direction.SOUTH, List.of("cyan", "white", "red").get(i), Direction.NORTH);
        yard.lit(17, 2, 2, "bulkhead_wall_lamp", Direction.SOUTH, "warm", Direction.NORTH);
        yard.lit(21, 2, 2, "bulkhead_wall_lamp", Direction.SOUTH, "white", Direction.NORTH);
        for (int z = 6; z < 12; z++) for (int y = 0; y < 3; y++) yard.set(25, y, z, z < 8 ? named("reinforced_glass") : z < 10 ? named("tinted_glass") : Blocks.GLASS.defaultBlockState());
        yard.set(11, 3, 8, Blocks.WATER.defaultBlockState());
        for (int x : new int[] {15, 19, 23}) yard.set(x, 0, 3, Blocks.LANTERN.defaultBlockState());
        level.setDayTime(night ? 18000 : 10600);
        Skies.set(level, night ? "nebula_night" : "low_sun");
        level.getServer().tickRateManager().setFrozen(false);
    }

    /** Four rooms side by side: a laboratory, a workshop, a tunnel and an old corridor, all lit only by the lights in their walls and floors. */
    static void rooms(ServerLevel level, BlockPos at) {
        Yard yard = new Yard(level, at);
        yard.clear(16);
        String[][] rooms = {
            {"lab_tile", "lab_panel_raised", "lab_tile_grip", "lab_tile_hazard", "lab_skirting_light", "lab_pinlight_wall", "cyan", "keep_clear_tile"},
            {"blue_steel_plates", "blue_steel_ribbed", "blue_steel_floor", "blue_steel_hazard", "blue_steel_slot_light", "status_light_wall", "amber", "cable_channel_floor"},
            {"tie_hole_concrete", "blue_framed_concrete", "quarry_tile", "orange_blast_panel", "concrete_step_light", "status_light_wall", "red", "drain_concrete"},
            {"cream_tile", "teal_panel", "alloy_deck", "cream_tile_skirting", "concrete_step_light", "status_light_wall", "green", "lane_concrete"}};
        for (int r = 0; r < rooms.length; r++) {
            String[] room = rooms[r];
            int x0 = r * 7;
            for (int x = 0; x < 7; x++) for (int z = 1; z < 8; z++) for (int y = -1; y < 5; y++) {
                boolean side = x == 0 || x == 6, back = z == 1;
                if (y == -1) yard.set(x0 + x - 1, y, z, named(x == 3 ? room[7] : room[2]));
                else if (y == 4) yard.set(x0 + x - 1, y, z, named(room[0]));
                else if (side || back) yard.set(x0 + x - 1, y, z, named(y == 0 ? room[3] : y == 3 ? room[1] : room[0]));
            }
            for (int x : new int[] {2, 4}) yard.lit(x0 + x - 1, 0, 1, room[4], Direction.SOUTH, "white", Direction.NORTH);
            yard.lit(x0 + 2, 2, 1, room[5], Direction.SOUTH, room[6], Direction.NORTH);
            for (int z : new int[] {3, 6}) yard.lit(x0 + 2, 4, z, "lab_ceiling_panel", Direction.SOUTH, "warm 60%", Direction.UP);
            for (int z : new int[] {4, 6}) yard.lit(x0 + 1, -1, z, r % 2 == 0 ? "alloy_stud_floor" : "edge_light_floor", Direction.EAST, room[6], Direction.DOWN);
        }
        yard.set(1, 1, 1, named("louvered_vent"));
        yard.set(8, 1, 1, named("louvered_vent"));
        yard.set(15, 1, 1, named("braced_bulkhead"));
        yard.set(24, 1, 1, named("framed_window"));
        level.setDayTime(18000);
        level.getServer().tickRateManager().setFrozen(false);
    }

    /** An office with everything that there is for one, and computers of each kind. */
    static void office(ServerLevel level, BlockPos at) {
        Yard yard = new Yard(level, at);
        yard.clear(16);
        for (int x = 0; x < 14; x++) for (int z = 0; z < 9; z++) for (int y = -1; y < 4; y++) {
            if (y == -1) yard.set(x, y, z, named(x > 6 ? "office_carpet" : "checkered_tile"));
            else if (x == 0 || x == 13 || z == 0) yard.set(x, y, z, named(x == 0 ? "fabric_panel_blue" : x < 7 ? "fabric_panel_sand" : "fabric_panel_gray"));
        }
        for (int x = 0; x < 14; x++) for (int z = 0; z < 7; z++) if (x % 4 == 2 && z % 3 == 1) yard.lit(x, 4, z, "office_ceiling_light", Direction.SOUTH, "white", Direction.UP); else yard.set(x, 4, z, named("office_ceiling"));
        for (int z = 5; z < 9; z++) for (int y = 0; y < 3; y++) yard.set(13, y, z, named("office_window"));
        String[] desks = {"office_desk", "office_desk_drawers", "office_desk", "office_desk"};
        for (int x = 0; x < desks.length; x++) yard.set(2 + x, 0, 2, facing(desks[x], Direction.SOUTH));
        yard.set(2, 1, 2, facing("laptop", Direction.SOUTH));
        yard.set(4, 1, 2, facing("desk_computer", Direction.SOUTH));
        yard.set(3, 1, 2, facing("desk_phone", Direction.SOUTH));
        yard.set(5, 1, 2, facing("desk_papers", Direction.SOUTH));
        for (int x : new int[] {2, 4}) yard.set(x, 0, 3, facing("office_chair", Direction.NORTH));
        for (int z = 1; z < 4; z++) yard.set(6, 0, z, named("cubicle_partition"));
        String[] wall = {"filing_cabinet", "office_locker", "water_cooler", "office_plant", "waste_bin"};
        for (int x = 0; x < wall.length; x++) yard.set(7 + x, 0, 1, facing(wall[x], Direction.SOUTH));
        yard.set(7, 1, 1, facing("office_printer", Direction.SOUTH));
        yard.set(8, 1, 1, facing("office_locker", Direction.SOUTH));
        yard.set(12, 0, 1, facing("office_desk", Direction.SOUTH));
        yard.set(12, 1, 1, facing("coffee_machine", Direction.SOUTH));
        yard.set(3, 2, 1, facing("whiteboard", Direction.SOUTH));
        yard.set(10, 2, 1, facing("notice_board", Direction.SOUTH));
        yard.set(12, 0, 3, facing("book_shelf", Direction.WEST));
        yard.set(9, 0, 4, facing("office_desk", Direction.SOUTH));
        yard.set(10, 0, 4, facing("office_desk", Direction.SOUTH));
        yard.set(9, 1, 4, facing("laptop", Direction.SOUTH).setValue(BlockStateProperties.OPEN, false));
        level.updateNeighborsAt(at, Blocks.AIR);
        level.setDayTime(6000);
        level.getServer().tickRateManager().setFrozen(false);
    }

    private static BlockState facing(String name, Direction facing) { return named(name).setValue(BlockStateProperties.HORIZONTAL_FACING, facing); }

    /** What is in the containers of {@link #containers}, by their places in the row. */
    static final int CRATES = 2, LOCKER = 6, CAGE = 8, RACK = 9, FRIDGE = 11, SAFE = 12;

    /** A storeroom with every container. The generators for the locks are below the floor. */
    static void containers(ServerLevel level, BlockPos at) {
        Yard yard = new Yard(level, at);
        yard.clear(16);
        // From the last time
        level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(LONG)).forEach(ItemEntity::discard);
        yard.fill(-1, -1, 0, 14, -1, 9, Building.INDUSTRIAL_FLOOR.get());
        for (int x = -1; x < 15; x++) for (int y = 0; y < 4; y++) yard.set(x, y, 0, named(y == 0 ? "blue_steel_hazard" : y == 3 ? "blue_steel_ribbed" : "blue_steel_plates"));
        for (int x : new int[] {2, 7, 12}) yard.lit(x, 3, 0, "blue_steel_slot_light", Direction.SOUTH, "warm", Direction.NORTH);
        level.setDayTime(5000);
        yard.set(CRATES, 0, 2, facing(Building.STORAGE_CRATE, Direction.SOUTH));
        yard.set(CRATES, 1, 2, facing(Building.OLIVE_CRATE, Direction.SOUTH));
        yard.set(CRATES + 1, 0, 2, facing(Building.RUSTY_CRATE, Direction.SOUTH));
        yard.set(CRATES + 1, 1, 2, facing(Building.MEDICAL_CASE, Direction.SOUTH));
        yard.set(CRATES + 2, 0, 2, facing(Building.AMMO_CASE, Direction.SOUTH));
        yard.locker(LOCKER, 0, Content.BOLTED_LOCKER, List.of(), "locked", "true");
        yard.locker(LOCKER, 1, Content.BOLTED_LOCKER, List.of());
        yard.locker(CAGE, 0, Content.CAGE_LOCKER, List.of("medkit", "ammo_5_56mm", "crowbar", "lithium_cell", "water", "hdd_disk"), "code", "4821");
        yard.locker(CAGE, 1, Content.CAGE_LOCKER, List.of("canned_food", "fuel_can", "bandage", "ration"));
        yard.locker(RACK, 0, Content.WEAPON_RACK, Arms.GUNS.stream().limit(4).map(gun -> gun.getId().getPath()).toList(), "code", "4821", "name", "rack");
        yard.locker(RACK, 1, Content.WEAPON_RACK, java.util.stream.Stream.concat(Arms.GUNS.stream().skip(4).limit(3), Arms.MELEE.stream().limit(2)).map(gun -> gun.getId().getPath()).toList(), "code", "4821");
        yard.locker(FRIDGE, 0, Content.LAB_FRIDGE, java.util.Collections.nCopies(14, "water"), "code", "4821", "name", "fridge");
        yard.locker(SAFE, 0, Content.ARMORY_SAFE, List.of("lapotron_crystal"), "code", "4821");
    }

    private void locker(int x, int y, DeferredBlock<?> block, List<String> items, String... settings) {
        set(x, y, 2, facing(block, Direction.SOUTH));
        Locker locker = (Locker) level.getBlockEntity(at.offset(x, y, 2));
        for (int i = 0; i < settings.length; i += 2) locker.configure(settings[i], settings[i + 1]);
        for (int i = 0; i < items.size(); i++) locker.setItem(i, new ItemStack(BuiltInRegistries.ITEM.get(Subvoid.id(items.get(i)))));
        if (block == Content.BOLTED_LOCKER) return;
        var wire = Content.POWER_WIRES.getFirst();
        BlockPos generator = at.offset(x, -3, 1);
        set(x, -1, 1, Blocks.AIR.defaultBlockState());
        if (y == 0) {
            set(x, -3, 1, Blocks.AIR.defaultBlockState());
            set(x, -3, 1, Content.GENERATOR.get().defaultBlockState());
            ((MachineBlockEntity) level.getBlockEntity(generator)).use();
        }
        var outcome = Wiring.connect(level, new PortKey(Convert.key(generator), "power"), new PortKey(Convert.key(locker.getBlockPos()), "power"), List.of(), false, wire.getId().toString(), wire.get().capacity);
        if (outcome != Wiring.Outcome.CONNECTED) LogUtils.getLogger().warn("No wire to {}: {}", block.getId(), outcome);
    }

    static Locker locker(ServerLevel level, BlockPos at, int x) { return (Locker) level.getBlockEntity(at.offset(x, 0, 2)); }
}
