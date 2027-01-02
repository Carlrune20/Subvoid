package subvoid.mod.content;

import com.mojang.serialization.Codec;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.items.wrapper.SidedInvWrapper;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Bus;
import subvoid.api.Flow;
import subvoid.api.Gear;
import subvoid.api.Port;
import subvoid.api.Side;
import subvoid.mod.Subvoid;
import subvoid.mod.body.BackpackItem;
import subvoid.mod.body.LootBag;
import subvoid.mod.body.SupplyItem;
import subvoid.sim.hardware.Chip;
import subvoid.sim.hardware.Housing;
import subvoid.sim.hardware.Part;
import subvoid.sim.shell.Disk;
import subvoid.sim.shell.Firmware;
import subvoid.sim.shell.Software;

/** Every block and item. */
public final class Content {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Subvoid.ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Subvoid.ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Subvoid.ID);
    private static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, Subvoid.ID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Subvoid.ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, Subvoid.ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Subvoid.ID);

    /** Voltage class of all machines so far. */
    private static final int LOW_VOLTAGE = 1;
    private static final AABB FULL = new AABB(0, 0, 0, 16, 16, 16);
    /** Where the wires of most lights end unless someone chooses a side, at the wall behind them. */
    private static final Port LEFT_POWER = power("power", Flow.IN, Side.WEST, 7, 3), RIGHT_DATA = data(Flow.IN, Side.EAST, 7, 3);

    public static final DeferredBlock<Block> CONCRETE = block("concrete", stone());
    public static final DeferredBlock<Block> STEEL_PLATE = block("steel_plate", metal());
    /** A grating on a frame, for elevators and walkways. */
    public static final DeferredBlock<Block> PLATFORM = block("platform", machinery());

    /** People can climb it when it is upright. */
    public static final DeferredBlock<Pipe> PIPE = block("pipe", () -> new Pipe(metal().noOcclusion()));

    public static final DeferredBlock<MachineBlock> GENERATOR = facing("generator", machinery(), Machines.Generator::new, power("power", Flow.OUT, Side.UP), data(Flow.IN, Side.UP, 6, 6));
    public static final DeferredBlock<MachineBlock> POWER_RIG = bank("lithium_power_rig", PowerCell.LITHIUM, 4);
    /** Batteries made of the cells that people put in them. */
    public static final List<DeferredBlock<MachineBlock>> CELL_BANKS = Stream.concat(Stream.of(POWER_RIG),
            Stream.of(PowerCell.ENERGY, PowerCell.LAPOTRON).flatMap(kind -> Stream.of(bank(kind.id + "_accumulator", kind, 4), bank(kind.id + "_array", kind, 9)))).toList();
    static {
        // What there was before batteries came apart.
        for (DeferredRegister<?> register : List.of(BLOCKS, ITEMS)) register.addAlias(Subvoid.id("battery"), POWER_RIG.getId());
        ITEMS.addAlias(Subvoid.id("battery_cell"), Subvoid.id(PowerCell.LITHIUM.id));
    }
    /** Turns a table of solar panels, which people put on it. */
    public static final DeferredBlock<MachineBlock> SOLAR_ARRAY = machine("solar_array", () -> new Solar.ArrayBlock(machinery(), power("power", Flow.OUT, Side.SOUTH, 3, 0), data(Flow.BOTH, Side.SOUTH, 4, 0)).leads(Outlets.STANDING, "power", "data"));
    static final DeferredBlock<Solar.Table> SOLAR_TABLE = BLOCKS.register("solar_table", () -> new Solar.Table(metal()));
    public static final DeferredItem<Item> SOLAR_PANEL = ITEMS.registerSimpleItem("solar_panel", new Item.Properties().stacksTo(16));
    public static final DeferredBlock<MachineBlock> SUN_SENSOR = machine("sun_sensor", () -> new MachineBlock.Facing(machinery(), Solar.Sensor::new, new AABB(4, 0, 4, 12, 12, 12), data(Flow.OUT, Side.SOUTH, 3, 0)).leads(Outlets.STANDING, "data"));
    /** Rotors turn the shaft below them in the wind, once people have put blades on. One has them in front of its tower, and the other around a mast. */
    public static final DeferredBlock<MachineBlock> WIND_TURBINE = turbine("wind_turbine", WindPower.Kind.LONG), UPRIGHT_WIND_TURBINE = turbine("upright_wind_turbine", WindPower.Kind.UPRIGHT);
    public static final DeferredItem<Item> ROTOR_BLADE = ITEMS.registerSimpleItem("rotor_blade", new Item.Properties().stacksTo(16));
    public static final DeferredBlock<MachineBlock> WIND_GAUGE = machine("wind_gauge", () -> new MachineBlock.Facing(machinery(), WindPower.Gauge::new, new AABB(4, 0, 4, 12, 14, 12), data(Flow.OUT, Side.SOUTH, 3, 0)).leads(Outlets.STANDING, "data"));
    public static final DeferredBlock<MachineBlock> JUNCTION = facing("junction", machinery(), Machines.Junction::new,
            power("up", Flow.BOTH, Side.UP), power("down", Flow.BOTH, Side.DOWN), power("front", Flow.BOTH, Side.NORTH),
            power("back", Flow.BOTH, Side.SOUTH), power("left", Flow.BOTH, Side.WEST), power("right", Flow.BOTH, Side.EAST));
    /** Connects data wires, and can send to one of them alone. */
    public static final DeferredBlock<MachineBlock> DATA_SWITCH = facing("data_switch", machinery(), DataSwitch::new, DataSwitch.pins());
    public static final DeferredBlock<MachineBlock> BREAKER = machine("breaker", () -> new MachineBlock.Facing(machinery(), Machines.Breaker::new, FULL,
            power("in", Flow.BOTH, Side.WEST), power("out", Flow.BOTH, Side.EAST), data(Flow.IN, Side.DOWN, 3, 6)).leads(Outlets.CUBE, "data"));

    // Electric lights. Every one can have any color. The ports given here are for those that no one put down by hand. See Outlets

    public static final DeferredBlock<MachineBlock> LAMP = standing("lamp", Lights.Light::new, new Lights.Kind(60_000, 6_000, 14, "white"), FULL, power("power", Flow.IN, Side.DOWN, 1, 6), data(Flow.IN, Side.DOWN, 6, 6));
    public static final DeferredBlock<MachineBlock> CEILING_LIGHT = light("ceiling_light", 25_000, 4_000, 13, plate(1, 6, 15, 10, 2));
    public static final DeferredBlock<MachineBlock> EMERGENCY_LIGHT = light("emergency_light", Lights.Emergency::new, new Lights.Kind(10_000, 1_000, 9, "red"), plate(3, 5, 13, 11, 4),
            power("power", Flow.IN, Side.DOWN, 3, 7), data(Flow.IN, Side.DOWN, 6, 7));
    public static final DeferredBlock<MachineBlock> FROSTED_CUBE = light("frosted_industrial_cube", 60_000, 6_000, 14, FULL), CAGE_LIGHT = guarded("reinforced_cage_light_block", 60_000, 5_400, 14, FULL);
    public static final DeferredBlock<MachineBlock> THIN_ROD = light("thin_light_rod", 15_000, 1_500, 9, plate(0, 6, 16, 10, 5)), STANDARD_ROD = light("standard_light_rod", 30_000, 3_000, 12, plate(0, 5, 16, 11, 7));
    public static final DeferredBlock<MachineBlock> STRIP_FIXTURE = light("ceiling_strip_fixture", 30_000, 5_500, 14, plate(0, 5, 16, 11, 6)), BULKHEAD_LAMP = guarded("bulkhead_wall_lamp", 40_000, 2_800, 12, plate(2, 3, 14, 13, 8));
    public static final DeferredBlock<MachineBlock> SIGNAL_BAR = light("indicator_signal_bar", 10_000, 350, 6, plate(1, 5, 15, 11, 6)), GROUND_MARKER = guarded("flush_ground_marker", 15_000, 900, 8, plate(1, 1, 15, 15, 3));
    /** Its light comes out sideways, toward whoever puts it on the floor, and down when it hangs on a wall. */
    public static final DeferredBlock<MachineBlock> FLOODLIGHT = guarded("industrial_floodlight", 150_000, 18_000, 14, plate(1, 3, 15, 13, 16));
    public static final DeferredBlock<MachineBlock> HAZARD_BEACON = light("rotating_hazard_beacon", Lights.Light::new, new Lights.Kind(40_000, 1_800, 11, "white"), plate(3, 3, 13, 13, 13), LEFT_POWER, RIGHT_DATA);
    public static final DeferredBlock<MachineBlock> PENDANT = guarded("caged_hanging_pendant", 50_000, 4_000, 13, plate(4, 4, 12, 12, 16));
    public static final DeferredBlock<MachineBlock> WORK_LANTERN = standing("portable_work_lantern", Lights.Lantern::new, new Lights.Kind(60_000, 4_500, 13, "white").guarded(), new AABB(4, 0, 4, 12, 16, 12),
            power("power", Flow.IN, Side.SOUTH, 2, 0), data(Flow.IN, Side.SOUTH, 5, 0));
    /** All of them. */
    public static final List<DeferredBlock<MachineBlock>> LIGHTS = List.of(LAMP, CEILING_LIGHT, STRIP_FIXTURE, THIN_ROD, STANDARD_ROD, FROSTED_CUBE, CAGE_LIGHT, FLOODLIGHT, BULKHEAD_LAMP, PENDANT, GROUND_MARKER, SIGNAL_BAR,
            HAZARD_BEACON, EMERGENCY_LIGHT, WORK_LANTERN);
    /** Walls, floors and a ceiling with small lights in them. They stand like any wall, with the lights toward whoever puts them down, or on top, or below. */
    public static final List<DeferredBlock<MachineBlock>> LIT_BLOCKS = List.of(litBlock("lab_pinlight_wall", 6_000, 500, 7, Direction.NORTH), litBlock("blue_steel_slot_light", 10_000, 1_000, 9, Direction.NORTH), litBlock("lab_skirting_light", 12_000, 1_200, 9, Direction.NORTH), litBlock("concrete_step_light", 10_000, 1_000, 9, Direction.NORTH),
            litBlock("status_light_wall", 3_000, 200, 5, Direction.NORTH), litBlock("alloy_stud_floor", 6_000, 500, 7, Direction.UP), litBlock("edge_light_floor", 6_000, 500, 7, Direction.UP), litBlock("lab_ceiling_panel", 28_000, 4_500, 13, Direction.DOWN), litBlock("office_ceiling_light", 32_000, 5_000, 14, Direction.DOWN));

    public static final DeferredBlock<MachineBlock> SWITCH = machine("switch", () -> new MachineBlock.Facing(machinery(), Machines.Switch::new, FULL, data(Flow.OUT, Side.DOWN, 3, 6)).leads(Outlets.CUBE, "data"));
    public static final DeferredBlock<MachineBlock> SENSOR = machine("sensor", () -> new MachineBlock.Mounted(machinery(), Devices.Sensor::new, plate(5, 5, 11, 11, 4),
            power("power", Flow.IN, Side.DOWN, 2, 7), data(Flow.BOTH, Side.DOWN, 5, 7)).leads(Outlets.WALL, "power", "data"));
    public static final DeferredBlock<MachineBlock> ANTENNA = machine("antenna", () -> new MachineBlock.Mounted(machinery(), Devices.Antenna::new, plate(5, 2, 11, 14, 4),
            power("power", Flow.IN, Side.DOWN, 2, 7), data(Flow.BOTH, Side.DOWN, 5, 7)).leads(Outlets.WALL, "power", "data"));
    /** Joins data networks. Each of its four ports is a network of its own. */
    public static final DeferredBlock<MachineBlock> ROUTER = machine("router", () -> new MachineBlock.Facing(machinery(), Router::new, new AABB(1, 0, 3, 15, 5, 16),
            power("power", Flow.IN, Side.WEST, 3, 0), data("1", 1), data("2", 3), data("3", 5), data("4", 7)));
    public static final DeferredBlock<MachineBlock> ACCESS_POINT = machine("access_point", () -> new MachineBlock.Mounted(machinery(), AccessPoint::new, plate(3, 3, 13, 13, 3),
            power("power", Flow.IN, Side.DOWN, 2, 7), data(Flow.BOTH, Side.DOWN, 5, 7)).leads(Outlets.WALL, "power", "data"));
    /** Links networks that are far apart. */
    public static final DeferredBlock<MachineBlock> DISH = facing("dish", machinery(), Dish::new, power("power", Flow.IN, Side.SOUTH, 2, 0), data(Flow.BOTH, Side.SOUTH, 5, 0));
    public static final DeferredBlock<MachineBlock> JAMMER = facing("jammer", machinery(), Devices.Jammer::new, power("power", Flow.IN, Side.UP), data(Flow.IN, Side.UP, 6, 6));
    public static final DeferredBlock<MachineBlock> EMP_CHARGE = facing("emp_charge", machinery(), Devices.EmpCharge::new, data(Flow.IN, Side.UP, 6, 6));
    private static final Map<Chip, DeferredBlock<MachineBlock>> MICROCONTROLLERS = new EnumMap<>(Chip.class);
    static {
        for (Housing housing : Housing.values()) if (housing.chip != null) MICROCONTROLLERS.put(housing.chip, microcontroller(housing));
        // There was only one kind before.
        for (DeferredRegister<?> register : List.of(BLOCKS, ITEMS)) register.addAlias(Subvoid.id("microcontroller"), Subvoid.id("industrial_microcontroller"));
    }
    /** Holds a microcontroller while a computer flashes it. */
    public static final DeferredBlock<MachineBlock> PROGRAMMER = machine("programmer", () -> new MachineBlock.Facing(machinery(), ChipSocket::new, new AABB(3, 0, 3, 13, 5, 13), usb(Side.SOUTH)));
    public static final DeferredBlock<MachineBlock> TERMINAL = machine("terminal", () -> new Terminal.TerminalBlock(light(machinery(), 5), Terminal::new, FULL,
            power("power", Flow.IN, Side.WEST, 6, 0), data(Flow.BOTH, Side.EAST, 6, 0), usb(Side.EAST)));

    /** A terminal in an older case, for offices. */
    public static final DeferredBlock<MachineBlock> DESK_COMPUTER = machine("desk_computer", () -> new Terminal.TerminalBlock(light(machinery(), 5), Terminal::new, new AABB(1, 0, 1, 15, 14, 16),
            power("power", Flow.IN, Side.WEST, 6, 0), data(Flow.BOTH, Side.EAST, 6, 0), usb(Side.EAST)));
    /** Unlike all others, a new one comes with a disk and its system. */
    public static final DeferredBlock<MachineBlock> LAPTOP = laptop();

    /** Computer cases. They come empty. */
    public static final DeferredBlock<MachineBlock> DESKTOP_CASE = computer("desktop_case", Housing.DESKTOP, new AABB(1, 0, 1, 15, 6, 16)),
            RACK_CASE = computer("rack_case", Housing.RACK, FULL), RUGGED_CASE = computer("rugged_case", Housing.RUGGED, new AABB(1, 0, 2, 15, 11, 16));
    /** Drives for disks that people carry around, outside the computer. */
    public static final List<DeferredBlock<MachineBlock>> EXTERNAL_DRIVES = Stream.of(Part.FLOPPY_DRIVE, Part.CD_DRIVE, Part.BLURAY_DRIVE, Part.TAPE_DRIVE).map(Content::drive).toList();
    public static final DeferredBlock<MachineBlock> SCREEN = machine("screen", () -> screen(Glass.THIN, 0));
    /** Only bullets that get through steel do anything to it, and it takes a few of them. */
    public static final DeferredBlock<MachineBlock> ARMORED_SCREEN = machine("armored_screen", () -> screen(150, 4));
    public static final DeferredBlock<MachineBlock> KEYBOARD = machine("keyboard", () -> new MachineBlock.Facing(machinery(), Peripherals.Keyboard::new,
            new AABB(1, 0, 5, 15, 2, 12), data(Flow.BOTH, Side.SOUTH, 3, 0)));

    public static final DeferredBlock<MachineBlock> MOTOR = facing("motor", machinery(), Machines.Motor::new,
            power("power", Flow.IN, Side.UP), data(Flow.IN, Side.UP, 6, 6), shaft("shaft", Flow.OUT, Side.NORTH));
    /** Turns rotation into power. */
    public static final DeferredBlock<MachineBlock> DYNAMO = facing("dynamo", machinery(), Dynamo::new,
            power("power", Flow.OUT, Side.UP), data(Flow.BOTH, Side.UP, 6, 6), shaft("front", Flow.BOTH, Side.NORTH), shaft("back", Flow.BOTH, Side.SOUTH));
    // Water and steam

    public static final DeferredBlock<MachineBlock> WATER_PIPE = machine("water_pipe", () -> new Plumbing.PipelineBlock(machinery(), Bus.WATER)), STEAM_PIPE = machine("steam_pipe", () -> new Plumbing.PipelineBlock(machinery(), Bus.STEAM));
    public static final DeferredBlock<MachineBlock> WATER_VALVE = valve("water_valve", Bus.WATER), STEAM_VALVE = valve("steam_valve", Bus.STEAM);
    public static final DeferredBlock<MachineBlock> STEAM_VENT = mounted("steam_vent", machinery(), Plumbing.Vent::new, FULL, pipe("steam", Bus.STEAM, Flow.IN, Side.SOUTH), data(Flow.BOTH, Side.UP, 6, 6));
    /** Water comes in at the back and goes out in front. */
    public static final DeferredBlock<MachineBlock> WATER_PUMP = mounted("water_pump", machinery(), Plumbing.Pump::new, FULL, pipe("in", Bus.WATER, Flow.IN, Side.SOUTH), pipe("out", Bus.WATER, Flow.OUT, Side.NORTH), power("power", Flow.IN, Side.UP), data(Flow.BOTH, Side.UP, 6, 6));
    public static final DeferredBlock<MachineBlock> WATER_TANK = machine("water_tank", () -> new Plumbing.TankBlock(machinery(), with(Plumbing.ports(Bus.WATER, Side.values()), data(Flow.OUT, Side.UP, 6, 6))));
    /** Up to four in a line are one turbine. */
    public static final DeferredBlock<MachineBlock> STEAM_TURBINE = facing("steam_turbine", machinery(), Turbines.Turbine::new,
            shaft("back", Flow.BOTH, Side.SOUTH), shaft("front", Flow.BOTH, Side.NORTH), pipe("steam", Bus.STEAM, Flow.IN, Side.UP), data(Flow.BOTH, Side.UP, 6, 6));
    public static final DeferredBlock<MachineBlock> CONDENSER = facing("condenser", machinery(), Turbines.Condenser::new, Plumbing.ports(Bus.WATER, Side.values()));
    public static final DeferredBlock<MachineBlock> GEOTHERMAL_TAP = facing("geothermal_tap", machinery(), Geothermal::new,
            with(Plumbing.ports(Bus.WATER, Side.NORTH, Side.SOUTH, Side.WEST, Side.EAST), pipe("steam", Bus.STEAM, Flow.OUT, Side.UP), data(Flow.OUT, Side.UP, 6, 6)));
    public static final DeferredBlock<MachineBlock> REACTOR_CORE = facing("reactor_core", machinery().strength(6, 30), Reactor::new,
            with(Plumbing.ports(Bus.WATER, Side.NORTH, Side.SOUTH, Side.WEST, Side.EAST, Side.DOWN), pipe("steam", Bus.STEAM, Flow.OUT, Side.UP), data(Flow.BOTH, Side.NORTH, 6, 1)));
    public static final DeferredBlock<MachineBlock> REACTOR_CHAMBER = facing("reactor_chamber", machinery().strength(6, 30), Reactor.Chamber::new,
            with(Plumbing.ports(Bus.WATER, Side.NORTH, Side.SOUTH, Side.WEST, Side.EAST, Side.DOWN), pipe("steam", Bus.STEAM, Flow.OUT, Side.UP)));
    /** A reactor that people build in a pool. */
    public static final DeferredBlock<MachineBlock> FUEL_ASSEMBLY = machine("fuel_assembly", () -> new Vessel.AssemblyBlock(machinery().lightLevel(state -> state.getValue(MachineBlock.ACTIVE) ? 9 : 0)));
    public static final DeferredBlock<Vessel.RodBlock> CONTROL_ROD = block("control_rod", () -> new Vessel.RodBlock(machinery(), Block.box(5, 0, 5, 11, 16, 11))), ROD_FRAME = block("rod_frame", () -> new Vessel.RodBlock(machinery(), Block.box(0, 13, 0, 16, 16, 16)));
    public static final DeferredBlock<MachineBlock> ROD_DRIVE = facing("rod_drive", machinery(), Pulleys.RodDrive::new,
            shaft("left", Flow.IN, Side.EAST), shaft("right", Flow.IN, Side.WEST), power("power", Flow.IN, Side.UP), data(Flow.BOTH, Side.NORTH, 6, 6));
    public static final DeferredBlock<MachineBlock> VESSEL_INLET = facing("vessel_inlet", machinery().strength(6, 30), Vessel.Inlet::new, pipe("water", Bus.WATER, Flow.IN, Side.NORTH)),
            VESSEL_OUTLET = facing("vessel_outlet", machinery().strength(6, 30), Vessel.Outlet::new, pipe("hot", Bus.HOT_WATER, Flow.OUT, Side.NORTH), data(Flow.OUT, Side.NORTH, 6, 1));
    public static final DeferredBlock<MachineBlock> HOT_WATER_PIPE = machine("hot_water_pipe", () -> new Plumbing.PipelineBlock(machinery(), Bus.HOT_WATER));
    /** Hot water comes in on its right, seen from the front, and leaves on its left. */
    public static final DeferredBlock<MachineBlock> STEAM_GENERATOR = facing("steam_generator", machinery(), Vessel.SteamGenerator::new, pipe("hot", Bus.HOT_WATER, Flow.IN, Side.WEST), pipe("cooled", Bus.WATER, Flow.OUT, Side.EAST),
            pipe("water", Bus.WATER, Flow.IN, Side.SOUTH), pipe("steam", Bus.STEAM, Flow.OUT, Side.UP), data(Flow.OUT, Side.NORTH, 6, 1));
    /** Everything in a steam plant. */
    static final List<DeferredBlock<? extends Block>> STEAM = List.of(GEOTHERMAL_TAP, REACTOR_CORE, REACTOR_CHAMBER, FUEL_ASSEMBLY, CONTROL_ROD, ROD_FRAME, ROD_DRIVE, VESSEL_INLET, VESSEL_OUTLET, STEAM_GENERATOR, HOT_WATER_PIPE, STEAM_TURBINE, CONDENSER, WATER_PUMP, WATER_TANK, WATER_PIPE, STEAM_PIPE, WATER_VALVE, STEAM_VALVE, STEAM_VENT);

    /** What goes into the grid of a reactor. */
    public static final DeferredItem<Item> FUEL_ROD = ITEMS.registerSimpleItem("fuel_rod", new Item.Properties().durability(1000)), SPENT_FUEL_ROD = ITEMS.registerSimpleItem("spent_fuel_rod", new Item.Properties().stacksTo(1)),
            WATER_CHANNEL = ITEMS.registerSimpleItem("water_channel"), HEAT_SPREADER = ITEMS.registerSimpleItem("heat_spreader"), NEUTRON_REFLECTOR = ITEMS.registerSimpleItem("neutron_reflector");

    public static final DeferredBlock<MachineBlock> GEARBOX = facing("gearbox", machinery(), Machines.Gears::gearbox,
            shaft("back", Flow.BOTH, Side.SOUTH), shaft("front", Flow.BOTH, Side.NORTH));
    /** Open at the front and back. Its left and right are as seen from the front. */
    public static final DeferredBlock<MachineBlock> CORNER_GEARBOX = machine("corner_gearbox", () -> new MachineBlock.Aimed(machinery(), CornerGearbox::new,
            shaft("up", Flow.BOTH, Side.UP), shaft("right", Flow.BOTH, Side.WEST), shaft("down", Flow.BOTH, Side.DOWN), shaft("left", Flow.BOTH, Side.EAST)));
    public static final DeferredBlock<MachineBlock> FAN = facing("fan", machinery(), Machines.Fan::new, shaft("shaft", Flow.IN, Side.SOUTH));
    public static final DeferredBlock<MachineBlock> SHAFT = machine("shaft", () -> new MachineBlock.Shaft(machinery(), GearedShaft::new, false));
    public static final DeferredBlock<MachineBlock> COVERED_SHAFT = machine("covered_shaft", () -> new MachineBlock.Shaft(machinery(), Machines.Gears::shaft, true));
    /** A shaft inside of a lattice, for the towers of wind turbines. */
    public static final DeferredBlock<MachineBlock> TOWER_SHAFT = machine("tower_shaft", () -> new MachineBlock.Shaft(machinery(), Machines.Gears::shaft, true));

    /** People turn these. One person turns the valve wheel, and two can turn the winch together. */
    public static final DeferredBlock<MachineBlock> VALVE_WHEEL = mounted("valve_wheel", machinery(), Crank::valve, plate(2, 2, 14, 14, 9), shaft("shaft", Flow.OUT, Side.SOUTH)),
            HAND_WINCH = mounted("hand_winch", machinery(), Crank::winch, plate(1, 1, 15, 15, 12), shaft("shaft", Flow.OUT, Side.SOUTH));

    /** The nine-shaft gearbox. */
    public static final DeferredBlock<MachineBlock> GEAR_CASE = machine("gear_case", () -> new MachineBlock.Aimed(machinery(), GearCase::new,
            shaft("back", Flow.BOTH, Side.SOUTH), shaft("front", Flow.BOTH, Side.NORTH), data(Flow.BOTH, Side.UP, 6, 6)));
    public static final DeferredBlock<MachineBlock> CLUTCH = facing("clutch", machinery(), Shifting.Clutch::new,
            shaft("back", Flow.BOTH, Side.SOUTH), shaft("front", Flow.BOTH, Side.NORTH), data(Flow.IN, Side.UP, 6, 6));
    public static final DeferredBlock<MachineBlock> GEARSHIFT = machine("gearshift", () -> new Shifting.GearshiftBlock(machinery(), Shifting.Gearshift::new, FULL,
            shaft("back", Flow.BOTH, Side.SOUTH), shaft("front", Flow.BOTH, Side.NORTH), data(Flow.IN, Side.UP, 6, 6)));
    public static final DeferredBlock<MachineBlock> BRAKE = facing("brake", machinery(), Shifting.Brake::new,
            shaft("back", Flow.BOTH, Side.SOUTH), shaft("front", Flow.BOTH, Side.NORTH), data(Flow.IN, Side.UP, 6, 6));

    public static final DeferredBlock<Doors.Panel> DOOR_PANEL = block("door_panel", () -> new Doors.Panel(metal().noOcclusion()));
    public static final DeferredBlock<MachineBlock> DOOR_DRIVE = facing("door_drive", machinery(), Doors.Drive::new,
            data(Flow.OUT, Side.NORTH, 6, 6), shaft("shaft", Flow.IN, Side.SOUTH));
    public static final DeferredBlock<MachineBlock> ROPE_PULLEY = facing("rope_pulley", machinery(), Pulleys.Rope::new, shaft("left", Flow.IN, Side.EAST), shaft("right", Flow.IN, Side.WEST));
    public static final DeferredBlock<MachineBlock> ELEVATOR_PULLEY = facing("elevator_pulley", machinery(), Pulleys.Elevator::new,
            shaft("left", Flow.IN, Side.EAST), shaft("right", Flow.IN, Side.WEST), data(Flow.IN, Side.NORTH, 6, 6));
    public static final DeferredBlock<MachineBlock> BEARING = mounted("bearing", machinery(), Bearing::new, FULL,
            shaft("shaft", Flow.IN, Side.SOUTH), data(Flow.OUT, Side.UP, 6, 6));
    public static final DeferredBlock<MachineBlock> CALL_PANEL = machine("call_panel", () -> new MachineBlock.Mounted(machinery(), Devices.CallPanel::new, plate(5, 4, 11, 12, 2), data(Flow.BOTH, Side.DOWN, 3, 7)).leads(Outlets.WALL, "data"));

    /** Containers that people can lock. */
    public static final DeferredBlock<MachineBlock> BOLTED_LOCKER = machine("bolted_locker", () -> new LockedBlock(machinery(), Locker.Kind.BOLTED)), CAGE_LOCKER = locker("cage_locker", Locker.Kind.CAGE), WEAPON_RACK = locker("weapon_rack", Locker.Kind.RACK),
            LAB_FRIDGE = machine("lab_fridge", () -> new LockedBlock.Fridge(machinery(), power("power", Flow.IN, Side.SOUTH, 3, 0), data(Flow.BOTH, Side.SOUTH, 4, 0)).dimmed(Locker.BRIGHTNESS).leads(Outlets.CUBE, "power", "data")),
            DOOR_LOCK = locker("door_lock", machinery().strength(8, 40), Locker.Kind.DOOR),
            ARMORY_SAFE = locker("armory_safe", machinery().strength(8, 40), Locker.Kind.SAFE);
    public static final List<DeferredBlock<MachineBlock>> LOCKERS = List.of(BOLTED_LOCKER, CAGE_LOCKER, WEAPON_RACK, LAB_FRIDGE, ARMORY_SAFE, DOOR_LOCK);

    /** Power wires differ only in color. The first is the one the block editor uses unless told otherwise. */
    public static final List<DeferredItem<WireSpoolItem>> POWER_WIRES = Stream.of("red", "orange", "yellow", "green", "blue", "purple", "white", "black")
            .map(color -> ITEMS.registerItem(color + "_wire", p -> new WireSpoolItem(p, Bus.POWER, 2_000_000))).toList();
    public static final DeferredItem<WireSpoolItem> DATA_WIRE = ITEMS.registerItem("data_wire", p -> new WireSpoolItem(p, Bus.DATA, 256));
    public static final DeferredItem<WireSpoolItem> USB_CABLE = ITEMS.registerItem("usb_cable", p -> new WireSpoolItem(p, Bus.USB, 1));
    public static final DeferredItem<NoteItem> NOTE = ITEMS.registerItem("note", NoteItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<WelderItem> WELDER = ITEMS.registerItem("welder", WelderItem::new, new Item.Properties().stacksTo(1).durability(99));
    public static final DeferredItem<MeterItem> METER = ITEMS.registerItem("meter", MeterItem::new, new Item.Properties().stacksTo(1));

    public static final DeferredItem<TabletItem> TABLET = ITEMS.registerItem("tablet", TabletItem::new);

    private static final Map<Gear, DeferredItem<? extends Item>> GEARS = new LinkedHashMap<>();
    static {
        for (Gear.Grade grade : Gear.Grade.values()) for (Gear.Size size : Gear.Size.values()) {
            Gear gear = new Gear(grade, size);
            GEARS.put(gear, size.cogwheel ? ITEMS.registerItem(gear.id(), p -> new CogwheelItem(SHAFT.get(), p, gear)) : ITEMS.registerItem(gear.id() + "_gear", p -> new GearItem(p, gear)));
        }
    }

    /** Ties two shafts together. */
    public static final DeferredItem<ChainItem> CHAIN = ITEMS.registerItem("drive_chain", ChainItem::new);

    public static final DeferredItem<Item> FUEL_CAN = ITEMS.registerSimpleItem("fuel_can", new Item.Properties().stacksTo(8));
    private static final Map<PowerCell, DeferredItem<PowerCellItem>> CELLS = new EnumMap<>(PowerCell.class);
    private static final Map<PowerCell, DeferredItem<CellCaseItem>> CELL_CASES = new EnumMap<>(PowerCell.class);
    static {
        for (PowerCell kind : PowerCell.values()) CELLS.put(kind, ITEMS.registerItem(kind.id, p -> new PowerCellItem(p, kind)));
        for (PowerCell kind : PowerCell.values()) CELL_CASES.put(kind, ITEMS.registerItem(kind.id + "_case", p -> new CellCaseItem(p, kind)));
    }
    private static final Map<Disk.Kind, DeferredItem<DiskItem>> DISKS = new EnumMap<>(Disk.Kind.class);
    static {
        for (Disk.Kind kind : Disk.Kind.values()) DISKS.put(kind, ITEMS.registerItem(kind.name().toLowerCase(Locale.ROOT) + "_disk", p -> new DiskItem(p, kind)));
    }

    private static final Map<Part, DeferredItem<PartItem>> PARTS = new EnumMap<>(Part.class);
    static {
        for (Part part : Part.values()) PARTS.put(part, ITEMS.registerItem(part.id(), p -> new PartItem(p, part)));
    }

    private static final Map<SupplyItem.Supply, DeferredItem<SupplyItem>> SUPPLIES = new EnumMap<>(SupplyItem.Supply.class);
    static {
        for (SupplyItem.Supply supply : SupplyItem.Supply.values()) SUPPLIES.put(supply, ITEMS.registerItem(supply.id(), p -> new SupplyItem(p, supply)));
    }

    /** Backpacks, from small to large. */
    public static final List<DeferredItem<BackpackItem>> BACKPACKS = List.of(backpack("patrol_pack", 9, 1), backpack("recon_pack", 15, 1.5), backpack("assault_pack", 21, 2), backpack("heavy_rucksack", 27, 3));

    public static final Supplier<MenuType<PartsMenu>> PARTS_MENU = MENUS.register("parts", () -> IMenuTypeExtension.create(PartsMenu::new));
    public static final Supplier<MenuType<CellMenu>> CELL_MENU = MENUS.register("cells", () -> IMenuTypeExtension.create(CellMenu::new));
    public static final Supplier<MenuType<ReactorMenu>> REACTOR_MENU = MENUS.register("reactor", () -> IMenuTypeExtension.create(ReactorMenu::new));
    public static final Supplier<MenuType<LockMenu>> LOCK_MENU = MENUS.register("lock", () -> IMenuTypeExtension.create(LockMenu::new));

    /** Which stored disk an item stands for. */
    public static final Supplier<DataComponentType<Integer>> DISK_ID = COMPONENTS.registerComponentType("disk", b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** What is written on it, so that people who carry it can read that. */
    public static final Supplier<DataComponentType<String>> DISK_LABEL = COMPONENTS.registerComponentType("disk_label", b -> b.persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));
    /** Its tab protects it from changes. */
    public static final Supplier<DataComponentType<Boolean>> DISK_LOCKED = COMPONENTS.registerComponentType("disk_locked", b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));
    /** A new disk that will install the system. */
    public static final Supplier<DataComponentType<Boolean>> INSTALL_DISK = COMPONENTS.registerComponentType("install_disk", b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));

    /** What is written on a piece of paper. */
    public static final Supplier<DataComponentType<String>> WRITTEN = COMPONENTS.registerComponentType("written", b -> b.persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));
    /** A new disk with the software of this name. */
    public static final Supplier<DataComponentType<String>> SOFTWARE = COMPONENTS.registerComponentType("software", b -> b.persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));

    /** What a microcontroller was flashed with. */
    public static final Supplier<DataComponentType<Firmware>> FIRMWARE = COMPONENTS.registerComponentType("firmware", b -> b.persistent(MicrocontrollerItem.CODEC).networkSynchronized(MicrocontrollerItem.STREAM_CODEC));

    /** What is left in the battery of a tablet. A new one is full. */
    public static final Supplier<DataComponentType<Integer>> CHARGE = COMPONENTS.registerComponentType("charge", b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    /** A safe that lost its lock, or whose lock fell out when it broke. New ones come with one. */
    public static final Supplier<DataComponentType<Boolean>> NO_LOCK = COMPONENTS.registerComponentType("no_lock", b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));
    /** What a cell holds, in millijoules. Empty ones do not have it. */
    public static final Supplier<DataComponentType<Long>> ENERGY = COMPONENTS.registerComponentType("energy", b -> b.persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG));
    /** Whether a tablet is on. */
    public static final Supplier<DataComponentType<Boolean>> SWITCHED_ON = COMPONENTS.registerComponentType("switched_on", b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));

    public static final Supplier<EntityType<Moving>> MOVING = ENTITY_TYPES.register("moving_blocks",
            () -> EntityType.Builder.<Moving>of(Moving::new, MobCategory.MISC).sized(1, 1).clientTrackingRange(10).updateInterval(2).fireImmune().build("moving_blocks"));

    public static final Supplier<EntityType<Swinging>> SWINGING = ENTITY_TYPES.register("turning_blocks",
            () -> EntityType.Builder.<Swinging>of(Swinging::new, MobCategory.MISC).sized(1, 1).clientTrackingRange(10).updateInterval(2).fireImmune().build("turning_blocks"));

    public static final Supplier<EntityType<LootBag>> LOOT_BAG = ENTITY_TYPES.register("loot_bag",
            () -> EntityType.Builder.<LootBag>of(LootBag::new, MobCategory.MISC).sized(0.8f, 0.45f).clientTrackingRange(8).updateInterval(5).fireImmune().build("loot_bag"));

    public static final Supplier<BlockEntityType<MachineBlockEntity>> MACHINE = ENTITIES.register("machine", () -> {
        Block[] machines = BLOCKS.getEntries().stream().map(Supplier::get).filter(MachineBlock.class::isInstance).toArray(Block[]::new);
        return BlockEntityType.Builder.<MachineBlockEntity>of(
                (pos, state) -> (MachineBlockEntity) ((MachineBlock) state.getBlock()).newBlockEntity(pos, state), machines).build(null);
    });

    public static final Supplier<BlockEntityType<StorageCrate>> CRATE = ENTITIES.register("storage_crate", () -> BlockEntityType.Builder.of(StorageCrate::new, Building.CRATES.stream().map(Supplier::get).toArray(Block[]::new)).build(null));

    static { Tabs.register(TABS); }

    private Content() {}

    /** All items of this class, in the order they were made in. */
    static Stream<Item> items() { return ITEMS.getEntries().stream().map(Supplier::get); }

    private static DeferredItem<BackpackItem> backpack(String name, int slots, double weight) { return ITEMS.registerItem(name, p -> new BackpackItem(p, slots, weight)); }

    public static SupplyItem supply(SupplyItem.Supply supply) { return SUPPLIES.get(supply).get(); }

    public static void register(IEventBus bus) {
        Building.register();
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        ENTITY_TYPES.register(bus);
        COMPONENTS.register(bus);
        MENUS.register(bus);
        TABS.register(bus);
    }

    private static BlockBehaviour.Properties stone() { return BlockBehaviour.Properties.of().strength(3, 9).sound(SoundType.STONE); }

    /** For models with gaps, so that the blocks behind them are drawn. */
    private static BlockBehaviour.Properties machinery() { return metal().noOcclusion(); }

    private static BlockBehaviour.Properties metal() { return BlockBehaviour.Properties.of().strength(4, 12).sound(SoundType.METAL); }

    private static BlockBehaviour.Properties light(BlockBehaviour.Properties properties, int level) {
        return properties.lightLevel(state -> state.getValue(MachineBlock.ACTIVE) && Glass.works(state) ? level : 0);
    }

    /** A flat box on the wall behind it, in pixels. */
    private static AABB plate(int x0, int y0, int x1, int y1, int depth) { return new AABB(x0, y0, 16 - depth, x1, y1, 16); }

    private static Port power(String name, Flow flow, Side side) { return power(name, flow, side, 3, 3); }

    private static Port power(String name, Flow flow, Side side, int u, int v) { return new Port(name, Bus.POWER, flow, side, u, v, LOW_VOLTAGE); }

    private static Port data(Flow flow, Side side, int u, int v) { return new Port("data", Bus.DATA, flow, side, u, v, 0); }

    /** One of several data ports at the back. */
    private static Port data(String name, int u) { return new Port(name, Bus.DATA, Flow.BOTH, Side.SOUTH, u, 0, 0); }

    private static Port shaft(String name, Flow flow, Side side) { return new Port(name, Bus.ROTATION, flow, side, 3, 3, 0); }

    /** Where a pipe goes on. */
    private static Port pipe(String name, Bus bus, Flow flow, Side side) { return new Port(name, bus, flow, side, 3, 3, 0); }

    private static Port[] with(Port[] ports, Port... more) { return Stream.of(ports, more).flatMap(Arrays::stream).toArray(Port[]::new); }

    private static DeferredBlock<MachineBlock> valve(String name, Bus bus) {
        return mounted(name, machinery(), (pos, state) -> new Plumbing.Valve(pos, state, bus), FULL, pipe("back", bus, Flow.BOTH, Side.SOUTH), pipe("front", bus, Flow.BOTH, Side.NORTH), data(Flow.BOTH, Side.UP, 6, 6));
    }

    private static DeferredBlock<Block> block(String name, BlockBehaviour.Properties properties) {
        DeferredBlock<Block> block = BLOCKS.registerSimpleBlock(name, properties);
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    /** A new disk of the kind with this name. */
    static ItemStack disk(String kind) { return disk(Disk.Kind.valueOf(kind.toUpperCase(Locale.ROOT))); }

    public static ItemStack disk(Disk.Kind kind) { return DISKS.get(kind).toStack(); }

    /** A disk that installs the system on a computer. */
    public static ItemStack installDisk(Disk.Kind kind) {
        ItemStack stack = disk(kind);
        stack.set(INSTALL_DISK, true);
        stack.set(DISK_LABEL, Disks.INSTALL_LABEL);
        return stack;
    }

    /** A disk with software to install. */
    public static ItemStack softwareDisk(Disk.Kind kind, Software software) {
        ItemStack stack = disk(kind);
        stack.set(SOFTWARE, software.id());
        stack.set(DISK_LABEL, software.id());
        return stack;
    }

    /** The software that a new disk will have, or null. */
    static @Nullable Software software(ItemStack stack) {
        String id = stack.get(SOFTWARE);
        return Arrays.stream(Software.values()).filter(software -> software.id().equals(id)).findFirst().orElse(null);
    }

    /** An empty one. */
    public static ItemStack cell(PowerCell kind) { return CELLS.get(kind).toStack(); }

    /** A field case without cells. */
    public static ItemStack cellCase(PowerCell kind) { return CELL_CASES.get(kind).toStack(); }

    public static List<DeferredItem<PowerCellItem>> cells() { return List.copyOf(CELLS.values()); }

    public static List<DeferredItem<CellCaseItem>> cellCases() { return List.copyOf(CELL_CASES.values()); }

    public static ItemStack gear(Gear gear) { return GEARS.get(gear).toStack(); }

    /** A new part with this name. */
    static ItemStack part(String id) { return part(Part.valueOf(id.toUpperCase(Locale.ROOT))); }

    public static ItemStack part(Part part) { return PARTS.get(part).toStack(); }

    private static DeferredBlock<MachineBlock> computer(String name, Housing housing, AABB shape) {
        return machine(name, () -> new MachineBlock.Facing(machinery(), (pos, state) -> new Peripherals.Case(pos, state, housing), shape,
                power("power", Flow.IN, Side.WEST, 6, 0), data(Flow.BOTH, Side.EAST, 6, 0), usb(Side.EAST)));
    }

    private static DeferredBlock<MachineBlock> laptop() {
        DeferredBlock<MachineBlock> block = BLOCKS.register("laptop", () -> new Laptop.LaptopBlock(light(machinery(), 3), Laptop::new,
                power("power", Flow.IN, Side.WEST, 6, 0), data(Flow.BOTH, Side.EAST, 6, 0), usb(Side.EAST)));
        ITEMS.registerItem("laptop", properties -> new Laptop.LaptopItem(block.get(), properties));
        return block;
    }

    private static MachineBlock screen(double strength, int tier) {
        return new Peripherals.PanelBlock(light(machinery(), 6), (pos, state) -> new Peripherals.Panel(pos, state, strength, tier), new AABB(0, 0, 12, 16, 16, 16), data(Flow.BOTH, Side.DOWN, 3, 7));
    }

    private static DeferredBlock<MachineBlock> bank(String name, PowerCell kind, int places) {
        return machine(name, () -> new MachineBlock.Facing(machinery(), (pos, state) -> new CellBank(pos, state, kind, places), FULL, power("power", Flow.BOTH, Side.UP)).dimmed(CellBank.BRIGHTEST));
    }

    private static DeferredBlock<MachineBlock> microcontroller(Housing housing) {
        DeferredBlock<MachineBlock> block = BLOCKS.register(housing.chip.id() + "_microcontroller", () -> new MachineBlock.Mounted(machinery(), (pos, state) -> new Microcontroller(pos, state, housing), plate(4, 5, 12, 11, 3),
                power("power", Flow.IN, Side.DOWN, 2, 7), data(Flow.BOTH, Side.DOWN, 5, 7)).leads(Outlets.WALL, "power", "data"));
        ITEMS.registerItem(block.getId().getPath(), p -> new MicrocontrollerItem(block.get(), p, housing.chip));
        return block;
    }

    /** A blank microcontroller. */
    public static ItemStack microcontroller(Chip chip) { return MICROCONTROLLERS.get(chip).toStack(); }

    private static DeferredBlock<MachineBlock> drive(Part part) {
        return machine("external_" + part.id(), () -> new MachineBlock.Facing(machinery(), (pos, state) -> new ExternalDrive(pos, state, part), new AABB(1, 0, 3, 15, 5, 16), usb(Side.WEST)));
    }

    private static Port usb(Side side) { return new Port("usb", Bus.USB, Flow.BOTH, side, 3, 0, 0); }

    private interface LightMaker {
        Lights.Light create(BlockPos pos, BlockState state, Lights.Kind kind);
    }

    /** A light on a wall, a floor or a ceiling. */
    private static DeferredBlock<MachineBlock> light(String name, long demand, int lumens, int reach, AABB shape) { return light(name, Lights.Light::new, new Lights.Kind(demand, lumens, reach, "white"), shape, LEFT_POWER, RIGHT_DATA); }

    /** The same with bars in front of its glass, which take the first bullets. */
    private static DeferredBlock<MachineBlock> guarded(String name, long demand, int lumens, int reach, AABB shape) { return light(name, Lights.Light::new, new Lights.Kind(demand, lumens, reach, "white").guarded(), shape, LEFT_POWER, RIGHT_DATA); }

    private static DeferredBlock<MachineBlock> light(String name, LightMaker maker, Lights.Kind kind, AABB shape, Port... ports) {
        return machine(name, () -> new Lights.Hanging(machinery(), (pos, state) -> maker.create(pos, state, kind), kind, shape, ports).leads(shape == FULL ? Outlets.WALL_CUBE : Outlets.WALL, "power", "data"));
    }

    /** A full block with lights in it. @param side where they are when it faces north */
    private static DeferredBlock<MachineBlock> litBlock(String name, long demand, int lumens, int reach, Direction side) {
        return standing(name, Lights.Light::new, new Lights.Kind(demand, lumens, reach, "white", Glass.THIN, side), FULL, power("power", Flow.IN, Side.DOWN, 1, 6), data(Flow.IN, Side.DOWN, 6, 6));
    }

    /** All lights and all blocks with lights in them. */
    public static Stream<DeferredBlock<MachineBlock>> everyLight() { return Stream.concat(LIGHTS.stream(), LIT_BLOCKS.stream()); }

    /** A light that stands on the floor. */
    private static DeferredBlock<MachineBlock> standing(String name, LightMaker maker, Lights.Kind kind, AABB shape, Port... ports) {
        return machine(name, () -> new Lights.Standing(machinery(), (pos, state) -> maker.create(pos, state, kind), kind, shape, ports).leads(shape == FULL ? Outlets.CUBE : Outlets.STANDING, "power", "data"));
    }

    private static DeferredBlock<MachineBlock> turbine(String name, WindPower.Kind kind) { return facing(name, machinery(), (pos, state) -> new WindPower.Turbine(pos, state, kind), shaft("down", Flow.OUT, Side.DOWN)); }

    private static DeferredBlock<MachineBlock> facing(String name, BlockBehaviour.Properties properties, MachineBlock.Factory factory, Port... ports) {
        return machine(name, () -> new MachineBlock.Facing(properties, factory, FULL, ports));
    }

    private static DeferredBlock<MachineBlock> mounted(String name, BlockBehaviour.Properties properties, MachineBlock.Factory factory, AABB shape, Port... ports) {
        return machine(name, () -> new MachineBlock.Mounted(properties, factory, shape, ports));
    }

    private static DeferredBlock<MachineBlock> locker(String name, Locker.Kind kind) { return locker(name, machinery(), kind); }

    private static DeferredBlock<MachineBlock> locker(String name, BlockBehaviour.Properties properties, Locker.Kind kind) {
        return machine(name, () -> new LockedBlock(properties, kind, power("power", Flow.IN, Side.SOUTH, 3, 0), data(Flow.BOTH, Side.SOUTH, 4, 0)).leads(Outlets.CUBE, "power", "data"));
    }

    /** Lets pipes of other mods reach what is in a container that is not locked. */
    public static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, CRATE.get(), (crate, side) -> new InvWrapper(crate));
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, MACHINE.get(), (machine, side) -> machine instanceof Locker locker ? new SidedInvWrapper(locker, side == null ? Direction.UP : side) : null);
    }

    private static DeferredBlock<MachineBlock> machine(String name, Supplier<MachineBlock> maker) { return block(name, maker); }

    static <T extends Block> DeferredBlock<T> block(String name, Supplier<T> maker) {
        DeferredBlock<T> block = BLOCKS.register(name, maker);
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }
}
