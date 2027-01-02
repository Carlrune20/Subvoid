package subvoid.mod.content;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;

/** What walls, floors, fences and containers are made of. How they stand is in {@link Structures}. */
public final class Building {
    private static final List<DeferredBlock<?>> ALL = new ArrayList<>();

    // Concrete

    public static final DeferredBlock<Block> RAW_CONCRETE = cube("raw_cast_concrete", Building::stone), REINFORCED_CONCRETE = cube("reinforced_concrete", Building::stone), FORMWORK = cube("concrete_formwork", Building::stone),
            HAZARD_CONCRETE = cube("hazard_base_concrete", Building::stone), CINDERBLOCK = cube("cinderblock_wall", Building::stone), BUNKER_WALL = cube("heavy_bunker_wall", Building::armor);
    /** People can look and shoot through its slit. */
    public static final DeferredBlock<Structures.Along> EMBRASURE = block("bunker_embrasure", () -> new Structures.Along(armor().noOcclusion(), Direction.Axis.Z,
            Shapes.or(box(0, 0, 0, 16, 5.5, 16), box(1, 5.5, 1, 15, 7.5, 15), box(1, 7.5, 1, 4, 10, 15), box(12, 7.5, 1, 15, 10, 15), box(1, 10, 1, 15, 10.5, 15), box(0, 10.5, 0, 16, 16, 16))));
    /** These have their foot only at the bottom and their head only at the top of a stack. */
    public static final DeferredBlock<Structures.Stack> CONCRETE_PILLAR = block("concrete_pillar", () -> new Structures.Stack(stone().noOcclusion(), box(2.4, 0, 2.4, 13.6, 16, 13.6), box(0, 0, 0, 16, 3.6, 16), box(0, 11.6, 0, 16, 16, 16)));
    public static final DeferredBlock<Structures.AlongStack> RETAINING_WALL = block("retaining_wall", () -> new Structures.AlongStack(stone().noOcclusion(), Direction.Axis.X, box(0, 0, 4.4, 16, 16, 11.6), box(0, 0, 1.5, 16, 4, 14.5), Shapes.empty()));
    public static final DeferredBlock<Structures.Along> FOOTING = block("foundation_footing", () -> new Structures.Along(stone().noOcclusion(), Direction.Axis.Z, Shapes.or(box(0, 0, 0, 16, 8, 16), box(3, 8, 3, 13, 9, 13), box(4.2, 9, 4, 11.8, 16, 12))));

    // Metal

    public static final DeferredBlock<Block> BOLTED_PLATE = cube("bolted_steel_plate", Building::metal), RIVETED_ARMOR = cube("heavy_riveted_armor", Building::armor), DIAMOND_PLATE = cube("diamond_plate", Building::metal);
    /** The ribs run the way that the block was put down. */
    public static final DeferredBlock<RotatedPillarBlock> CORRUGATED_STEEL = pillar("corrugated_steel"), OLIVE_SIDING = pillar("olive_siding"), OCHRE_SIDING = pillar("ochre_siding"), SLATE_SIDING = pillar("slate_siding");
    public static final DeferredBlock<Structures.Beam> I_BEAM = block("steel_i_beam", () -> new Structures.Beam(gaps(),
            Shapes.or(box(0, 0, 0, 2.5, 16, 16), box(13.5, 0, 0, 16, 16, 16), box(2.5, 0, 5, 13.5, 16, 11)), Shapes.or(box(0, 0, 0, 16, 2.5, 16), box(0, 13.5, 0, 16, 16, 16), box(5, 2.5, 0, 11, 13.5, 16))));
    public static final DeferredBlock<RotatedPillarBlock> H_COLUMN = block("steel_h_column", () -> new RotatedPillarBlock(gaps()));
    public static final DeferredBlock<Structures.Stack> LATTICE_TRUSS = block("lattice_truss", () -> new Structures.Stack(gaps(), Shapes.block(), Shapes.empty(), Shapes.empty()));
    public static final DeferredBlock<Block> CROSS_BRACE = cube("lattice_cross_brace", Building::gaps), GUSSET_FRAME = cube("gusset_frame", Building::gaps);

    // Floors

    public static final DeferredBlock<Block> INDUSTRIAL_FLOOR = cube("industrial_floor", Building::stone), RAISED_FLOOR = cube("raised_access_floor", Building::metal), RUBBER = cube("anti_slip_rubber", () -> BlockBehaviour.Properties.of().strength(2, 4).sound(SoundType.WOOL)),
            GRATING = cube("steel_grating", Building::gaps);
    public static final DeferredBlock<SlabBlock> GRATING_SLAB = block("steel_grating_slab", () -> new SlabBlock(gaps()));

    // Glass

    public static final DeferredBlock<TransparentBlock> REINFORCED_GLASS = glass("reinforced_glass"), WIRE_GLASS = glass("wire_mesh_glass"), TINTED_GLASS = glass("tinted_glass"), CONTAINMENT_GLASS = glass("containment_glass");
    public static final DeferredBlock<Structures.Along> VIEWPORT = block("armored_viewport", () -> new Structures.Along(armor().noOcclusion(), Direction.Axis.Z, Shapes.block()));

    // Ways up and down

    /** A shaft with a lid. */
    public static final DeferredBlock<Structures.Hatch> FLOOR_HATCH = block("floor_access_hatch", () -> new Structures.Hatch(gaps()));
    public static final DeferredBlock<Structures.Ladder> LADDER = block("steel_ladder", () -> new Structures.Ladder(gaps(), box(2, 0, 13.6, 14, 16, 16)));
    /** People climb inside the cage. */
    public static final DeferredBlock<Structures.Ladder> CAGED_LADDER = block("caged_ladder", () -> new Structures.Ladder(gaps(),
            Shapes.or(box(2, 0, 13.6, 14, 16, 16), box(0, 0, 0, 16, 16, 1), box(0, 0, 1, 1, 16, 15), box(15, 0, 1, 16, 16, 15))));
    /** They go up the way that people look who put them down. */
    public static final DeferredBlock<Structures.Turned> GRATE_STAIRS = block("grate_stairs", () -> new Structures.Turned(gaps(), false,
            Shapes.or(box(0, 2.6, 12, 16, 4, 16.0), box(0, 6.6, 8, 16, 8, 12.4), box(0, 10.6, 4, 16, 12, 8.4), box(0, 14.6, 0, 16, 16, 4.4))));

    // Containers

    public static final DeferredBlock<Structures.TurnedStack> OLIVE_CONTAINER = block("olive_container_wall", Building::container), SLATE_CONTAINER = block("slate_container_wall", Building::container);
    public static final DeferredBlock<Structures.ContainerDoor> CONTAINER_DOOR = block("container_door", () -> new Structures.ContainerDoor(gaps()));
    public static final DeferredBlock<Block> CONTAINER_POST = cube("container_corner_post", Building::gaps);
    /** Without a lock. The crates hold 27 stacks and the cases 18. */
    public static final DeferredBlock<StorageCrate.CrateBlock> STORAGE_CRATE = crate("steel_storage_crate"), OLIVE_CRATE = crate("olive_cargo_crate"), RUSTY_CRATE = crate("rusty_cargo_crate"),
            AMMO_CASE = block("ammo_case", () -> new StorageCrate.CrateBlock(gaps(), 2, box(1, 0, 3, 15, 12, 13))), MEDICAL_CASE = block("medical_case", () -> new StorageCrate.CrateBlock(gaps(), 2, box(1, 0, 2, 15, 12, 14)));
    /** For offices, like everything further down. */
    public static final DeferredBlock<StorageCrate.CrateBlock> DESK_DRAWERS = block("office_desk_drawers", () -> new StorageCrate.CrateBlock(gaps(), 2, Shapes.block())), FILING_CABINET = block("filing_cabinet", () -> new StorageCrate.CrateBlock(gaps(), 3, box(1, 0, 1, 15, 16, 16))),
            OFFICE_LOCKER = block("office_locker", () -> new StorageCrate.CrateBlock(gaps(), 3, box(0, 0, 1, 16, 16, 16)));
    public static final List<DeferredBlock<StorageCrate.CrateBlock>> CRATES = List.of(STORAGE_CRATE, OLIVE_CRATE, RUSTY_CRATE, AMMO_CASE, MEDICAL_CASE, DESK_DRAWERS, FILING_CABINET, OFFICE_LOCKER);

    // Pipes and tanks

    /** A quarter of a round tank that is two blocks wide. */
    public static final DeferredBlock<Structures.Quarter> SILO = block("heavy_silo_segment", () -> new Structures.Quarter(gaps()));
    /** Its blades always turn, and need no power. */
    public static final DeferredBlock<Structures.Turned> EXHAUST_FAN = block("industrial_exhaust_fan", () -> new Structures.Turned(metal(), true, Shapes.block()));
    public static final DeferredBlock<Conduit> VENT_DUCT = block("vent_duct", () -> new Conduit(gaps(), 2, 1)), HEAVY_PIPE = block("heavy_pipe", () -> new Conduit(gaps(), 2.4, 0.4));
    /** A plate with an opening that wires fit through, for walls and over doors. */
    public static final DeferredBlock<Structures.Along> CABLE_PORT = block("cable_port", () -> new Structures.Along(gaps(), Direction.Axis.Z, Shapes.or(box(0, 0, 0, 16, 5, 16), box(0, 11, 0, 16, 16, 16), box(0, 5, 0, 4, 11, 16), box(12, 5, 0, 16, 11, 16))));
    public static final DeferredBlock<Structures.Along> CABLE_TRAY = block("cable_tray", () -> new Structures.Along(gaps(), Direction.Axis.Z, Shapes.or(box(0, 0, 0, 16, 2.7, 16), box(0, 2.7, 0, 1.4, 7.4, 16), box(14.6, 2.7, 0, 16, 7.4, 16))));

    // Laboratories, workshops and tunnels. Most are plain cubes, which nothing else needs to know by name

    static {
        for (String name : List.of("lab_tile", "lab_tile_small", "lab_panel_bolted", "lab_panel_clamped", "lab_panel_raised", "lab_tile_grip", "lab_tile_hazard", "lab_tile_vent")) cube(name, Building::stone);
        cube("lab_service_wall", Building::gaps);
        for (String name : List.of("alloy_tile", "alloy_deck")) cube(name, Building::armor);
        for (String name : List.of("blue_steel_plates", "blue_steel_floor", "blue_steel_hazard", "blue_steel_ribbed")) cube(name, Building::metal);
        cube("blue_framed_concrete", Building::stone);
        cube("braced_bulkhead", Building::armor);
        cube("tie_hole_concrete", Building::stone);
        cube("teal_panel", Building::metal);
        for (String name : List.of("cream_tile", "cream_tile_skirting", "quarry_tile")) cube(name, Building::stone);
        cube("orange_blast_panel", Building::armor);
        // Their lines run the way that people look who put them down
        for (String name : List.of("lane_concrete", "drain_concrete")) block(name, () -> new Structures.Along(stone(), Direction.Axis.Z, Shapes.block()));
        block("cable_channel_floor", () -> new Structures.Along(metal(), Direction.Axis.Z, Shapes.block()));
        cube("keep_clear_tile", Building::stone);
    }
    public static final DeferredBlock<Structures.Along> LOUVERED_VENT = block("louvered_vent", () -> new Structures.Along(gaps(), Direction.Axis.Z, Shapes.block())),
            FRAMED_WINDOW = block("framed_window", () -> new Structures.Along(gaps(), Direction.Axis.Z, box(0, 0, 2, 16, 16, 14)));

    // Tents

    public static final DeferredBlock<Structures.Turned> TENT_WALL = block("tent_wall", () -> new Structures.Turned(canvas(), false, box(0, 0, 0, 16, 16, Tents.THICK))), TENT_ROOF = block("tent_roof", () -> new Structures.Turned(canvas(), false, Tents.slope()));
    public static final DeferredBlock<Structures.Along> TENT_RIDGE = block("tent_ridge", () -> new Structures.Along(canvas(), Direction.Axis.Z, Tents.ridge()));
    public static final DeferredBlock<Tents.Gable> TENT_GABLE = block("tent_gable", () -> new Tents.Gable(canvas()));
    public static final DeferredBlock<Tents.Rope> GUY_ROPE = block("guy_rope", () -> new Tents.Rope(canvas()));

    // Offices, after CJizzy's concept art. Those that it does not show are plain until there is some: the partition, whiteboard, printer, cooler, plant and coffee machine

    public static final DeferredBlock<Structures.Desk> DESK = block("office_desk", () -> new Structures.Desk(furniture()));
    public static final DeferredBlock<Structures.Turned> CHAIR = office("office_chair", Shapes.or(box(2.5, 0, 2.5, 13.5, 9, 13), box(3, 9, 12, 13, 25, 14))), SHELF = office("book_shelf", box(0, 0, 5, 16, 16, 16)),
            DESK_PAPERS = office("desk_papers", box(1, 0, 1, 15, 4, 15)), DESK_PHONE = office("desk_phone", box(1.5, 0, 4.5, 13.5, 4, 12.5)), WASTE_BIN = office("waste_bin", box(4, 0, 4, 12, 10, 12)), NOTICE_BOARD = office("notice_board", box(0, 2, 15, 16, 15, 16)),
            WHITEBOARD = office("whiteboard", box(0, 2, 15, 16, 15, 16)), PRINTER = office("office_printer", box(1, 0, 3, 15, 9, 15)), WATER_COOLER = office("water_cooler", box(3, 0, 4, 13, 22, 14)), PLANT = office("office_plant", box(4, 0, 4, 12, 14, 12)),
            COFFEE_MACHINE = office("coffee_machine", box(4, 0, 4, 12, 12.6, 14));
    /** Walls between desks, which join like panes. */
    public static final DeferredBlock<IronBarsBlock> PARTITION = block("cubicle_partition", () -> new IronBarsBlock(furniture()));
    /** Large panes in thin frames, which join into one window. */
    public static final DeferredBlock<IronBarsBlock> OFFICE_WINDOW = block("office_window", () -> new IronBarsBlock(furniture().sound(SoundType.GLASS).strength(0.5f)));
    public static final DeferredBlock<Block> CHECKERED_TILE = cube("checkered_tile", Building::stone), GRAY_CHECKERED_TILE = cube("checkered_tile_gray", Building::stone), CARPET = cube("office_carpet", Building::carpet), OFFICE_CEILING = cube("office_ceiling", Building::carpet);
    public static final List<DeferredBlock<Block>> FABRIC = Stream.of("sand", "gray", "blue").map(color -> cube("fabric_panel_" + color, Building::carpet)).toList();

    private Building() {}

    /** All of them, in the order of the creative menu. */
    public static List<DeferredBlock<?>> all() { return List.copyOf(ALL); }

    /** Makes sure that they are there. */
    static void register() {}

    private static VoxelShape box(double x0, double y0, double z0, double x1, double y1, double z1) { return Block.box(x0, y0, z0, x1, y1, z1); }

    private static Structures.TurnedStack container() { return new Structures.TurnedStack(gaps(), box(0, 0, 0.5, 16, 16, 3), box(0, 0, 0, 16, 2.6, 3.6), box(0, 13.6, 0, 16, 16, 3.6)); }

    private static BlockBehaviour.Properties stone() { return BlockBehaviour.Properties.of().strength(3, 9).sound(SoundType.STONE); }

    private static BlockBehaviour.Properties metal() { return BlockBehaviour.Properties.of().strength(4, 12).sound(SoundType.METAL); }

    private static BlockBehaviour.Properties armor() { return BlockBehaviour.Properties.of().strength(8, 40).sound(SoundType.NETHERITE_BLOCK); }

    private static BlockBehaviour.Properties canvas() { return BlockBehaviour.Properties.of().strength(0.8f).sound(SoundType.WOOL).noOcclusion().isViewBlocking((state, level, pos) -> false).isSuffocating((state, level, pos) -> false); }

    /** Metal that people can see past. */
    private static BlockBehaviour.Properties gaps() { return metal().noOcclusion().isViewBlocking((state, level, pos) -> false).isSuffocating((state, level, pos) -> false); }

    private static BlockBehaviour.Properties furniture() { return BlockBehaviour.Properties.of().strength(1.5f, 3).sound(SoundType.WOOD).noOcclusion().isViewBlocking((state, level, pos) -> false).isSuffocating((state, level, pos) -> false); }

    private static BlockBehaviour.Properties carpet() { return BlockBehaviour.Properties.of().strength(1.5f, 4).sound(SoundType.WOOL); }

    private static DeferredBlock<Structures.Turned> office(String name, VoxelShape shape) { return block(name, () -> new Structures.Turned(furniture(), true, shape)); }

    private static <T extends Block> DeferredBlock<T> block(String name, Supplier<T> maker) {
        DeferredBlock<T> block = Content.block(name, maker);
        ALL.add(block);
        return block;
    }

    private static DeferredBlock<StorageCrate.CrateBlock> crate(String name) { return block(name, () -> new StorageCrate.CrateBlock(metal(), 3, Shapes.block())); }

    private static DeferredBlock<Block> cube(String name, Supplier<BlockBehaviour.Properties> properties) { return block(name, () -> new Block(properties.get())); }

    private static DeferredBlock<RotatedPillarBlock> pillar(String name) { return block(name, () -> new RotatedPillarBlock(metal())); }

    private static DeferredBlock<TransparentBlock> glass(String name) {
        return block(name, () -> new TransparentBlock(BlockBehaviour.Properties.of().strength(2, 6).sound(SoundType.GLASS).noOcclusion()
                .isViewBlocking((state, level, pos) -> false).isSuffocating((state, level, pos) -> false).isRedstoneConductor((state, level, pos) -> false).isValidSpawn((state, level, pos, type) -> false)));
    }
}
