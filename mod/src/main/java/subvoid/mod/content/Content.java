package subvoid.mod.content;

import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import subvoid.api.Bus;
import subvoid.api.Flow;
import subvoid.api.Port;
import subvoid.api.Side;
import subvoid.mod.Subvoid;

/** Every block and item. */
public final class Content {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Subvoid.ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Subvoid.ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Subvoid.ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Subvoid.ID);

    /** Voltage class of all Phase 1 machines. */
    private static final int LOW_VOLTAGE = 1;

    public static final DeferredBlock<Block> CONCRETE = block("concrete", stone());
    public static final DeferredBlock<Block> STEEL_PLATE = block("steel_plate", metal());

    public static final DeferredBlock<MachineBlock> GENERATOR = facing("generator", metal(), Machines.Generator::new, power("power", Flow.OUT, Side.UP));
    public static final DeferredBlock<MachineBlock> BATTERY = facing("battery", metal(), Machines.Battery::new, power("power", Flow.BOTH, Side.UP));
    public static final DeferredBlock<MachineBlock> JUNCTION = facing("junction", metal(), Machines.Junction::new,
            power("up", Flow.BOTH, Side.UP), power("down", Flow.BOTH, Side.DOWN), power("front", Flow.BOTH, Side.NORTH),
            power("back", Flow.BOTH, Side.SOUTH), power("left", Flow.BOTH, Side.WEST), power("right", Flow.BOTH, Side.EAST));
    public static final DeferredBlock<MachineBlock> LAMP = facing("lamp",
            metal().lightLevel(state -> state.getValue(MachineBlock.Facing.ACTIVE) ? 15 : 0), Machines.Lamp::new,
            new Port("power", Bus.POWER, Flow.IN, Side.DOWN, 1, 6, LOW_VOLTAGE), new Port("data", Bus.DATA, Flow.IN, Side.DOWN, 6, 6, 0));
    public static final DeferredBlock<MachineBlock> SWITCH = facing("switch", metal(), Machines.Switch::new,
            new Port("data", Bus.DATA, Flow.OUT, Side.DOWN, 3, 6, 0));
    public static final DeferredBlock<MachineBlock> MOTOR = facing("motor", metal(), Machines.Motor::new,
            power("power", Flow.IN, Side.UP), new Port("data", Bus.DATA, Flow.IN, Side.UP, 6, 6, 0), shaft("shaft", Flow.OUT, Side.NORTH));
    public static final DeferredBlock<MachineBlock> GEARBOX = facing("gearbox", metal(), Machines.Gears::gearbox,
            shaft("back", Flow.BOTH, Side.SOUTH), shaft("front", Flow.BOTH, Side.NORTH));
    public static final DeferredBlock<MachineBlock> FAN = facing("fan", metal(), Machines.Fan::new, shaft("shaft", Flow.IN, Side.SOUTH));
    public static final DeferredBlock<MachineBlock> SHAFT = machine("shaft", () -> new MachineBlock.Shaft(metal().noOcclusion(), Machines.Gears::shaft));

    public static final DeferredItem<WireSpoolItem> POWER_WIRE = ITEMS.registerItem("power_wire", p -> new WireSpoolItem(p, Bus.POWER, 2_000_000));
    public static final DeferredItem<WireSpoolItem> DATA_WIRE = ITEMS.registerItem("data_wire", p -> new WireSpoolItem(p, Bus.DATA, 256));
    public static final DeferredItem<MeterItem> METER = ITEMS.registerItem("meter", MeterItem::new, new Item.Properties().stacksTo(1));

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
        TABS.register(bus);
    }

    private static BlockBehaviour.Properties stone() { return BlockBehaviour.Properties.of().strength(3, 9).sound(SoundType.STONE); }

    private static BlockBehaviour.Properties metal() { return BlockBehaviour.Properties.of().strength(4, 12).sound(SoundType.METAL); }

    private static Port power(String name, Flow flow, Side side) { return new Port(name, Bus.POWER, flow, side, 3, 3, LOW_VOLTAGE); }

    private static Port shaft(String name, Flow flow, Side side) { return new Port(name, Bus.ROTATION, flow, side, 3, 3, 0); }

    private static DeferredBlock<Block> block(String name, BlockBehaviour.Properties properties) {
        DeferredBlock<Block> block = BLOCKS.registerSimpleBlock(name, properties);
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    private static DeferredBlock<MachineBlock> facing(String name, BlockBehaviour.Properties properties, MachineBlock.Factory factory, Port... ports) {
        return machine(name, () -> new MachineBlock.Facing(properties, factory, ports));
    }

    private static DeferredBlock<MachineBlock> machine(String name, Supplier<MachineBlock> maker) {
        DeferredBlock<MachineBlock> block = BLOCKS.register(name, maker);
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }
}
