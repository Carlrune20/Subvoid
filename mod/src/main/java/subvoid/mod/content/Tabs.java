package subvoid.mod.content;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.registries.DeferredRegister;
import subvoid.api.Bus;
import subvoid.mod.Subvoid;
import subvoid.sim.shell.Disk;
import subvoid.sim.shell.Software;

/** The sections of the creative menu. Weapons and armor have one of their own in {@link Arms}. */
final class Tabs {
    private enum Section {
        /** Whatever fits nowhere else. */
        MAIN("main", "itemGroup.subvoid", Content.WELDER::toStack),
        BUILDING("building", "itemGroup.subvoid.building", Building.BUNKER_WALL::toStack),
        COMPUTERS("computers", "itemGroup.subvoid.computers", Content.TERMINAL::toStack),
        ELECTRICITY("electricity", "itemGroup.subvoid.electricity", Content.GENERATOR::toStack),
        MECHANICAL("mechanical", "itemGroup.subvoid.mechanical", Content.GEARBOX::toStack),
        STEAM("steam", "itemGroup.subvoid.steam", Content.STEAM_TURBINE::toStack),
        LIGHTS("lights", "itemGroup.subvoid.lights", Content.CAGE_LIGHT::toStack);

        final String id, title;
        final Supplier<ItemStack> icon;

        Section(String id, String title, Supplier<ItemStack> icon) {
            this.id = id;
            this.title = title;
            this.icon = icon;
        }
    }

    private Tabs() {}

    static void register(DeferredRegister<CreativeModeTab> tabs) {
        for (Section section : Section.values()) tabs.register(section.id, () -> CreativeModeTab.builder().title(Component.translatable(section.title)).icon(section.icon).displayItems((parameters, output) -> {
            for (Item item : sorted().get(section)) {
                output.accept(item);
                if (item instanceof PowerCellItem) output.accept(PowerCellItem.full(item));
                if (item instanceof CellCaseItem cellCase) output.accept(CellCaseItem.filled(cellCase, PowerCellItem.full(Content.cell(cellCase.kind).getItem())));
            }
            if (section != Section.COMPUTERS) return;
            // Disks are together at the end
            BuiltInRegistries.ITEM.stream().filter(DiskItem.class::isInstance).forEach(output::accept);
            for (Disk.Kind kind : List.of(Disk.Kind.FLOPPY, Disk.Kind.CD, Disk.Kind.FLASH)) output.accept(Content.installDisk(kind));
            for (Software software : Software.values()) output.accept(Content.softwareDisk(software.kind, software));
        }).build());
    }

    private static Map<Section, List<Item>> sorted() {
        Map<Section, List<Item>> all = new EnumMap<>(Section.class);
        for (Section section : Section.values()) all.put(section, new ArrayList<>());
        // These stand in the order of the list, the others in the order they were made in
        Content.everyLight().forEach(light -> all.get(Section.LIGHTS).add(light.asItem()));
        Content.items().filter(item -> !(item instanceof DiskItem) && section(item) != Section.LIGHTS).forEach(item -> all.get(section(item)).add(item));
        // These are walls and floors too
        Content.LIT_BLOCKS.forEach(block -> all.get(Section.BUILDING).add(block.asItem()));
        return all;
    }

    private static Section section(Item item) {
        return switch (item) {
            case PartItem part -> Section.COMPUTERS;
            case TabletItem tablet -> Section.COMPUTERS;
            case MicrocontrollerItem chip -> Section.COMPUTERS;
            case WireSpoolItem wire -> wire.bus == Bus.POWER ? Section.ELECTRICITY : Section.COMPUTERS;
            case CableItem cable -> Section.ELECTRICITY;
            case PowerCellItem cell -> Section.ELECTRICITY;
            case CellCaseItem cells -> Section.ELECTRICITY;
            case GearItem gear -> Section.MECHANICAL;
            case CogwheelItem wheel -> Section.MECHANICAL;
            case ChainItem chain -> Section.MECHANICAL;
            case BlockItem block -> section(block.getBlock());
            default -> is(item, Content.FUEL_ROD, Content.SPENT_FUEL_ROD) ? Section.STEAM : is(item, Content.METER, Content.FUEL_CAN, Content.SOLAR_PANEL, Content.ROTOR_BLADE) ? Section.ELECTRICITY : Section.MAIN;
        };
    }

    private static Section section(Block block) {
        if (block == Content.CONCRETE.get() || block == Content.STEEL_PLATE.get() || block == Content.PLATFORM.get() || block == Content.PIPE.get() || Building.all().stream().anyMatch(each -> each.get() == block) || Content.LOCKERS.stream().anyMatch(each -> each.get() == block)) return Section.BUILDING;
        if (HighVoltage.all().stream().anyMatch(each -> each.get() == block)) return Section.ELECTRICITY;
        if (Content.everyLight().anyMatch(light -> light.get() == block)) return Section.LIGHTS;
        if (Content.CELL_BANKS.stream().anyMatch(bank -> bank.get() == block)) return Section.ELECTRICITY;
        if (Content.EXTERNAL_DRIVES.stream().anyMatch(drive -> drive.get() == block)) return Section.COMPUTERS;
        Item item = block.asItem();
        if (Content.STEAM.stream().anyMatch(each -> each.get() == block)) return Section.STEAM;
        if (is(item, Content.TRANSFORMER, Content.GENERATOR, Content.DYNAMO, Content.JUNCTION, Content.BREAKER, Content.SWITCH, Content.JAMMER, Content.EMP_CHARGE)) return Section.ELECTRICITY;
        if (is(item, Content.SOLAR_ARRAY, Content.SUN_SENSOR, Content.WIND_TURBINE, Content.UPRIGHT_WIND_TURBINE, Content.WIND_GAUGE)) return Section.ELECTRICITY;
        if (is(item, Content.TERMINAL, Content.DESK_COMPUTER, Content.LAPTOP, Content.DESKTOP_CASE, Content.RACK_CASE, Content.RUGGED_CASE, Content.SCREEN, Content.ARMORED_SCREEN, Content.KEYBOARD, Content.PROGRAMMER, Content.SENSOR, Content.ANTENNA, Content.ROUTER, Content.ACCESS_POINT, Content.DISH, Content.CALL_PANEL, Content.DATA_SWITCH)) return Section.COMPUTERS;
        if (is(item, Content.MOTOR, Content.GEARBOX, Content.CORNER_GEARBOX, Content.GEAR_CASE, Content.FAN, Content.SHAFT, Content.COVERED_SHAFT, Content.TOWER_SHAFT, Content.VALVE_WHEEL, Content.HAND_WINCH, Content.CLUTCH, Content.GEARSHIFT, Content.BRAKE,
                Content.DOOR_PANEL, Content.DOOR_DRIVE, Content.ROPE_PULLEY, Content.ELEVATOR_PULLEY, Content.BEARING)) return Section.MECHANICAL;
        return Section.MAIN;
    }

    private static boolean is(Item item, ItemLike... which) {
        for (ItemLike each : which) if (each.asItem() == item) return true;
        return false;
    }
}
