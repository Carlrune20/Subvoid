package subvoid.mod.content;

import com.mojang.serialization.Codec;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import subvoid.api.Bus;
import subvoid.api.Flow;
import subvoid.api.Port;
import subvoid.api.Side;
import subvoid.mod.Subvoid;
import subvoid.sim.shell.Disk;

/** Every block and item. */
public final class Content {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Subvoid.ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Subvoid.ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Subvoid.ID);
    private static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, Subvoid.ID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Subvoid.ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Subvoid.ID);

    /** Voltage class of all machines so far. */
    private static final int LOW_VOLTAGE = 1;
    private static final AABB FULL = new AABB(0, 0, 0, 16, 16, 16);

    public static final DeferredBlock<Block> CONCRETE = block("concrete", stone());
    public static final DeferredBlock<Block> STEEL_PLATE = block("steel_plate", metal());

    public static final DeferredBlock<MachineBlock> GENERATOR = facing("generator", metal(), Machines.Generator::new, power("power", Flow.OUT, Side.UP), data(Flow.IN, Side.UP, 6, 6));
    public static final DeferredBlock<MachineBlock> BATTERY = facing("battery", metal(), Machines.Battery::new, power("power", Flow.BOTH, Side.UP));
    public static final DeferredBlock<MachineBlock> JUNCTION = facing("junction", metal(), Machines.Junction::new,
            power("up", Flow.BOTH, Side.UP), power("down", Flow.BOTH, Side.DOWN), power("front", Flow.BOTH, Side.NORTH),
            power("back", Flow.BOTH, Side.SOUTH), power("left", Flow.BOTH, Side.WEST), power("right", Flow.BOTH, Side.EAST));
    public static final DeferredBlock<MachineBlock> BREAKER = facing("breaker", metal(), Machines.Breaker::new,
            power("in", Flow.BOTH, Side.WEST), power("out", Flow.BOTH, Side.EAST), data(Flow.IN, Side.DOWN, 3, 6));

    public static final DeferredBlock<MachineBlock> LAMP = facing("lamp", light(metal(), 15), Machines.Lamp::new,
            power("power", Flow.IN, Side.DOWN, 1, 6), data(Flow.IN, Side.DOWN, 6, 6));
    public static final DeferredBlock<MachineBlock> CEILING_LIGHT = mounted("ceiling_light", light(metal(), 14), Machines.CeilingLight::new, plate(1, 6, 15, 10, 2),
            power("power", Flow.IN, Side.WEST, 7, 3), data(Flow.IN, Side.EAST, 7, 3));
    public static final DeferredBlock<MachineBlock> EMERGENCY_LIGHT = mounted("emergency_light", light(metal(), 9), Machines.EmergencyLight::new, plate(3, 5, 13, 11, 4),
            power("power", Flow.IN, Side.DOWN, 3, 7));

    public static final DeferredBlock<MachineBlock> SWITCH = facing("switch", metal(), Machines.Switch::new, data(Flow.OUT, Side.DOWN, 3, 6));
    public static final DeferredBlock<MachineBlock> SENSOR = mounted("sensor", metal(), Devices.Sensor::new, plate(5, 5, 11, 11, 4),
            power("power", Flow.IN, Side.DOWN, 2, 7), data(Flow.BOTH, Side.DOWN, 5, 7));
    public static final DeferredBlock<MachineBlock> ANTENNA = mounted("antenna", metal(), Devices.Antenna::new, plate(5, 2, 11, 14, 4),
            power("power", Flow.IN, Side.DOWN, 2, 7), data(Flow.BOTH, Side.DOWN, 5, 7));
    public static final DeferredBlock<MachineBlock> JAMMER = facing("jammer", metal(), Devices.Jammer::new, power("power", Flow.IN, Side.UP), data(Flow.IN, Side.UP, 6, 6));
    public static final DeferredBlock<MachineBlock> EMP_CHARGE = facing("emp_charge", metal(), Devices.EmpCharge::new, data(Flow.IN, Side.UP, 6, 6));
    public static final DeferredBlock<MachineBlock> MICROCONTROLLER = mounted("microcontroller", metal(), Devices.Microcontroller::new, plate(4, 5, 12, 11, 3),
            power("power", Flow.IN, Side.DOWN, 2, 7), data(Flow.BOTH, Side.DOWN, 5, 7));
    public static final DeferredBlock<MachineBlock> TERMINAL = machine("terminal", () -> new Terminal.TerminalBlock(light(metal(), 5), Terminal::new, FULL,
            power("power", Flow.IN, Side.WEST, 6, 0), data(Flow.BOTH, Side.EAST, 6, 0)));

    public static final DeferredBlock<MachineBlock> MOTOR = facing("motor", metal(), Machines.Motor::new,
            power("power", Flow.IN, Side.UP), data(Flow.IN, Side.UP, 6, 6), shaft("shaft", Flow.OUT, Side.NORTH));
    public static final DeferredBlock<MachineBlock> GEARBOX = facing("gearbox", metal(), Machines.Gears::gearbox,
            shaft("back", Flow.BOTH, Side.SOUTH), shaft("front", Flow.BOTH, Side.NORTH));
    public static final DeferredBlock<MachineBlock> CORNER_GEARBOX = facing("corner_gearbox", metal(), Machines.CornerGears::new,
            shaft("up", Flow.BOTH, Side.UP), shaft("down", Flow.BOTH, Side.DOWN), shaft("front", Flow.BOTH, Side.NORTH),
            shaft("back", Flow.BOTH, Side.SOUTH), shaft("left", Flow.BOTH, Side.WEST), shaft("right", Flow.BOTH, Side.EAST));
    public static final DeferredBlock<MachineBlock> FAN = facing("fan", metal(), Machines.Fan::new, shaft("shaft", Flow.IN, Side.SOUTH));
    public static final DeferredBlock<MachineBlock> SHAFT = machine("shaft", () -> new MachineBlock.Shaft(metal().noOcclusion(), Machines.Gears::shaft, false));
    public static final DeferredBlock<MachineBlock> COVERED_SHAFT = machine("covered_shaft", () -> new MachineBlock.Shaft(metal(), Machines.Gears::shaft, true));

    public static final DeferredBlock<Doors.Panel> DOOR_PANEL = block("door_panel", () -> new Doors.Panel(metal().noOcclusion()));
    public static final DeferredBlock<MachineBlock> DOOR_DRIVE = facing("door_drive", metal(), Doors.Drive::new,
            power("power", Flow.IN, Side.NORTH, 1, 6), data(Flow.IN, Side.NORTH, 6, 6));
    public static final DeferredBlock<Elevators.PlatformBlock> ELEVATOR_PLATFORM = block("elevator_platform", () -> new Elevators.PlatformBlock(metal().noOcclusion()));
    public static final DeferredBlock<MachineBlock> ELEVATOR_DRIVE = facing("elevator_drive", metal(), Elevators.Drive::new,
            shaft("shaft", Flow.IN, Side.SOUTH), data(Flow.IN, Side.NORTH, 6, 6));
    public static final DeferredBlock<MachineBlock> CALL_PANEL = mounted("call_panel", metal(), Devices.CallPanel::new, plate(5, 4, 11, 12, 2), data(Flow.BOTH, Side.DOWN, 3, 7));

    public static final DeferredItem<WireSpoolItem> POWER_WIRE = ITEMS.registerItem("power_wire", p -> new WireSpoolItem(p, Bus.POWER, 2_000_000));
    /** Cheap, and burns through if more than three lamps hang on it. */
    public static final DeferredItem<WireSpoolItem> THIN_POWER_WIRE = ITEMS.registerItem("thin_power_wire", p -> new WireSpoolItem(p, Bus.POWER, 200_000));
    public static final DeferredItem<WireSpoolItem> DATA_WIRE = ITEMS.registerItem("data_wire", p -> new WireSpoolItem(p, Bus.DATA, 256));
    public static final DeferredItem<MeterItem> METER = ITEMS.registerItem("meter", MeterItem::new, new Item.Properties().stacksTo(1));

    public static final DeferredItem<Item> FUEL_CAN = ITEMS.registerSimpleItem("fuel_can", new Item.Properties().stacksTo(8));
    private static final Map<Disk.Kind, DeferredItem<DiskItem>> DISKS = new EnumMap<>(Disk.Kind.class);
    static {
        for (Disk.Kind kind : Disk.Kind.values()) DISKS.put(kind, ITEMS.registerItem(kind.name().toLowerCase(Locale.ROOT) + "_disk", p -> new DiskItem(p, kind)));
    }

    /** Which stored disk an item stands for. */
    public static final Supplier<DataComponentType<Integer>> DISK_ID = COMPONENTS.registerComponentType("disk", b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    public static final Supplier<EntityType<Elevators.Platform>> PLATFORM_ENTITY = ENTITY_TYPES.register("elevator_platform",
            () -> EntityType.Builder.<Elevators.Platform>of(Elevators.Platform::new, MobCategory.MISC).sized(1, 1).clientTrackingRange(10).updateInterval(2).fireImmune().build("elevator_platform"));

    public static final Supplier<BlockEntityType<MachineBlockEntity>> MACHINE = ENTITIES.register("machine", () -> {
        Block[] machines = BLOCKS.getEntries().stream().map(Supplier::get).filter(MachineBlock.class::isInstance).toArray(Block[]::new);
        return BlockEntityType.Builder.<MachineBlockEntity>of(
                (pos, state) -> (MachineBlockEntity) ((MachineBlock) state.getBlock()).newBlockEntity(pos, state), machines).build(null);
    });

    static {
        TABS.register("main", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.subvoid"))
                .icon(() -> GENERATOR.toStack())
                .displayItems((parameters, output) -> ITEMS.getEntries().forEach(item -> output.accept(item.get()))).build());
    }

    private Content() {}

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        ENTITY_TYPES.register(bus);
        COMPONENTS.register(bus);
        TABS.register(bus);
    }

    private static BlockBehaviour.Properties stone() { return BlockBehaviour.Properties.of().strength(3, 9).sound(SoundType.STONE); }

    private static BlockBehaviour.Properties metal() { return BlockBehaviour.Properties.of().strength(4, 12).sound(SoundType.METAL); }

    private static BlockBehaviour.Properties light(BlockBehaviour.Properties properties, int level) {
        return properties.lightLevel(state -> state.getValue(MachineBlock.ACTIVE) ? level : 0);
    }

    /** A flat box on the wall behind it, in pixels. */
    private static AABB plate(int x0, int y0, int x1, int y1, int depth) { return new AABB(x0, y0, 16 - depth, x1, y1, 16); }

    private static Port power(String name, Flow flow, Side side) { return power(name, flow, side, 3, 3); }

    private static Port power(String name, Flow flow, Side side, int u, int v) { return new Port(name, Bus.POWER, flow, side, u, v, LOW_VOLTAGE); }

    private static Port data(Flow flow, Side side, int u, int v) { return new Port("data", Bus.DATA, flow, side, u, v, 0); }

    private static Port shaft(String name, Flow flow, Side side) { return new Port(name, Bus.ROTATION, flow, side, 3, 3, 0); }

    private static DeferredBlock<Block> block(String name, BlockBehaviour.Properties properties) {
        DeferredBlock<Block> block = BLOCKS.registerSimpleBlock(name, properties);
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    /** A new disk of the kind with this name. */
    static ItemStack disk(String kind) { return DISKS.get(Disk.Kind.valueOf(kind)).toStack(); }

    private static DeferredBlock<MachineBlock> facing(String name, BlockBehaviour.Properties properties, MachineBlock.Factory factory, Port... ports) {
        return machine(name, () -> new MachineBlock.Facing(properties, factory, FULL, ports));
    }

    private static DeferredBlock<MachineBlock> mounted(String name, BlockBehaviour.Properties properties, MachineBlock.Factory factory, AABB shape, Port... ports) {
        return machine(name, () -> new MachineBlock.Mounted(properties.noOcclusion(), factory, shape, ports));
    }

    private static DeferredBlock<MachineBlock> machine(String name, Supplier<MachineBlock> maker) { return block(name, maker); }

    private static <T extends Block> DeferredBlock<T> block(String name, Supplier<T> maker) {
        DeferredBlock<T> block = BLOCKS.register(name, maker);
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }
}
