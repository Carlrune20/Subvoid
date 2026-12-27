package subvoid.dev;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.registries.DeferredBlock;
import subvoid.api.PortKey;
import subvoid.blueprint.Area;
import subvoid.mod.Convert;
import subvoid.mod.content.Building;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Moving;
import subvoid.mod.wiring.Welds;
import subvoid.mod.wiring.Wiring;
import subvoid.sim.hardware.Chip;
import subvoid.sim.shell.Firmware;
import subvoid.sim.shell.Programmer;

/** Whole power plants for tests and pictures. They look toward the south, and their floor is at the height where they begin. */
final class Plant {
    /** Keeps the core just below the alarm. docs/power-plants.md explains it. */
    static final String SCRIPT = """
            sleep 2
            while true; do
              read heat watts steam water rods < /dev/core
              out=$(( (790 - heat) / 3 ))
              if [ $out -gt 100 ]; then out=100; fi
              if [ $out -lt 0 ]; then out=0; fi
              if [ $water -lt 50 ] || [ $steam -gt 90 ]; then out=0; fi
              echo $out > /dev/core
              sleep 1
            done
            """;
    static final int STAGES = 4;
    static final BlockPos CORE = new BlockPos(3, 1, 4), CHIP = new BlockPos(1, 2, 6), BATTERY = new BlockPos(12, 1, 6), TANK = new BlockPos(5, 1, 5);
    static final List<BlockPos> DYNAMOS = List.of(new BlockPos(6 + STAGES, 2, 4), new BlockPos(6 + STAGES, 2, 1));
    static final BlockPos TAP = new BlockPos(3, 1, 3), WELL_DYNAMO = new BlockPos(8, 2, 3), WELL_BATTERY = new BlockPos(10, 1, 5);

    private final ServerLevel level;
    private final BlockPos at;

    private Plant(ServerLevel level, BlockPos at) {
        this.level = level;
        this.at = at;
    }

    private void set(int x, int y, int z, DeferredBlock<?> block) { level.setBlockAndUpdate(at.offset(x, y, z), block.get().defaultBlockState()); }

    private void set(BlockPos pos, Block block, Direction front) { level.setBlockAndUpdate(at.offset(pos), block.defaultBlockState().setValue(MachineBlock.Facing.FACING, front)); }

    private void set(int x, int y, int z, DeferredBlock<?> block, Direction front) { set(new BlockPos(x, y, z), block.get(), front); }

    private MachineBlockEntity machine(BlockPos pos) { return (MachineBlockEntity) level.getBlockEntity(at.offset(pos)); }

    private void settings(BlockPos pos, String... pairs) { machine(pos).loadWithComponents(BusTests.settings(pairs), level.registryAccess()); }

    private void wire(BlockPos a, BlockPos b, String port) {
        Wiring.Outcome outcome = Wiring.connect(level, new PortKey(Convert.key(at.offset(a)), port), new PortKey(Convert.key(at.offset(b)), port), List.of(), port.equals("data") ? "subvoid:blue_wire" : "subvoid:red_wire", port.equals("data") ? 256 : 2_000_000);
        if (outcome == Wiring.Outcome.NO_ROUTE) outcome = Wiring.connect(level, new PortKey(Convert.key(at.offset(a)), port), new PortKey(Convert.key(at.offset(b)), port), List.of(), true, port.equals("data") ? "subvoid:blue_wire" : "subvoid:red_wire", port.equals("data") ? 256 : 2_000_000);
        if (outcome != Wiring.Outcome.CONNECTED) throw new IllegalStateException("Wire from " + a + " to " + b + ": " + outcome);
    }

    private void battery(BlockPos pos, int charge) {
        set(pos, Content.CELL_BANKS.get(1).get(), Direction.SOUTH);
        settings(pos, "cells", "4", "charge", "" + charge);
    }

    /** Turbines from the west to the east, with condensers below them, a dynamo behind them and a pump that sends the water back. */
    private void row(int z, int stages, BlockPos battery) {
        for (int x = 6; x < 6 + stages; x++) {
            set(x, 1, z, Content.CONDENSER, Direction.EAST);
            set(x, 2, z, Content.STEAM_TURBINE, Direction.EAST);
        }
        set(6 + stages, 1, z, Content.STEEL_PLATE);
        set(6 + stages, 2, z, Content.DYNAMO, Direction.EAST);
        set(5, 1, z, Content.WATER_PIPE);
        set(4, 1, z, Content.WATER_PUMP, Direction.WEST);
        for (int x = 3; x <= 6; x++) set(x, 4, z, Content.STEAM_PIPE);
        set(6, 3, z, Content.STEAM_PIPE);
        wire(battery, new BlockPos(4, 1, z), "power");
        wire(new BlockPos(6 + stages, 2, z), battery, "power");
    }

    /** A core with two chambers that would melt with its rods out, two rows of turbines, and a chip that holds it. */
    static void reactor(ServerLevel level, BlockPos at, String script) {
        Plant plant = new Plant(level, at);
        plant.set(CORE.west(), Content.REACTOR_CHAMBER.get(), Direction.SOUTH);
        plant.set(CORE.north(), Content.REACTOR_CHAMBER.get(), Direction.SOUTH);
        plant.set(CORE, Content.REACTOR_CORE.get(), Direction.SOUTH);
        plant.settings(CORE, "name", "core", "layout", "FWFWF FWFWF FWFWF FWFWF FWFWF FWFWF", "water", "100");
        plant.battery(BATTERY, 10);
        plant.row(4, STAGES, BATTERY);
        plant.row(1, STAGES, BATTERY);
        for (int z = 3; z <= 4; z++) for (int y = 2; y <= 3; y++) plant.set(3, y, z, Content.STEAM_PIPE);
        for (int z = 2; z <= 3; z++) {
            plant.set(3, 4, z, Content.STEAM_PIPE);
            plant.set(5, 1, z, Content.WATER_PIPE);
        }
        for (int z = 1; z <= 2; z++) plant.set(3, 1, z, Content.WATER_PIPE);
        plant.set(TANK, Content.WATER_TANK.get(), Direction.SOUTH);
        plant.settings(TANK, "fill", "50");
        for (int y = 1; y <= 2; y++) plant.set(CHIP.getX(), y, CHIP.getZ() - 1, Content.STEEL_PLATE);
        plant.set(CHIP, Block.byItem(Content.microcontroller(Chip.BASIC).getItem()), Direction.SOUTH);
        plant.wire(BATTERY, CHIP, "power");
        plant.wire(CORE, CHIP, "data");
        ((Programmer) plant.machine(CHIP)).flash(Firmware.of(script, false));
    }

    /** Holds the fuel below the heat where steam keeps the water away from it. docs/power-plants.md explains it. */
    static final String POOL_SCRIPT = """
            sleep 2
            while true; do
              read fuel water watts level < /dev/core
              out=$(( (590 - fuel) / 2 ))
              calm=$(( (260 - water) * 2 ))
              if [ $calm -lt $out ]; then out=$calm; fi
              if [ $out -gt 100 ]; then out=100; fi
              if [ $out -lt 0 ] || [ $level -lt 90 ]; then out=0; fi
              echo $out > /dev/rods
              sleep 1
            done
            """;
    static final BlockPos OUTLET = new BlockPos(6, 3, 3), INLET = new BlockPos(6, 1, 3), GENERATOR = new BlockPos(9, 3, 3), POOL_DYNAMO = new BlockPos(12, 2, 7), POOL_BATTERY = new BlockPos(9, 1, 8), POOL_PUMP = new BlockPos(8, 1, 3), FEED = new BlockPos(10, 1, 5), PRIMARY = new BlockPos(10, 1, 2);
    static final BlockPos FUEL = new BlockPos(2, 1, 2);

    static BlockPos drive(int wide) { return new BlockPos(wide + 1, 9, wide + 1); }

    static BlockPos chip(int wide) { return new BlockPos(3, 2, 2 * wide + 3); }

    /** Where something east of the pool stands, if it is wider than two columns. */
    static BlockPos beside(BlockPos pos, int wide) { return pos.east(2 * (wide - 2)); }

    /**
     * Columns of fuel in a pool, control rods between them on a drive, and two loops of water: one to the steam generator and one to the turbines.
     *
     * @param wide how many columns stand in a row, and how many rows there are
     */
    static void pool(ServerLevel level, BlockPos at, int wide, String script) {
        new Plant(level, at).vessel(wide);
        new Plant(level, beside(at, wide)).loops();
        Plant all = new Plant(level, at);
        BlockPos battery = beside(POOL_BATTERY, wide), chip = chip(wide), drive = drive(wide);
        all.set(chip, Block.byItem(Content.microcontroller(Chip.BASIC).getItem()), Direction.SOUTH);
        for (BlockPos pos : List.of(drive, drive.east(wide + 1), chip)) all.wire(battery, pos, "power");
        all.wire(chip, beside(OUTLET, wide), "data");
        all.wire(beside(OUTLET, wide), drive, "data");
        ((Programmer) all.machine(chip)).flash(Firmware.of(script, false));
    }

    private void vessel(int wide) {
        int end = 2 * wide + 2;
        for (int y = 1; y <= 5; y++) for (int x = 0; x <= end; x++) for (int z = 0; z <= end; z++) {
            boolean corner = (x == 0 || x == end) && (z == 0 || z == end), wall = x == 0 || x == end || z == 0 || z == end;
            if (wall) set(x, y, z, corner || y == 1 || y == 5 || x == end ? Content.STEEL_PLATE : Building.REINFORCED_GLASS);
            else if (y <= 4) level.setBlock(at.offset(x, y, z), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        BlockState wet = Content.FUEL_ASSEMBLY.get().defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
        for (int x = 2; x <= 2 * wide; x++) for (int z = 2; z <= 2 * wide; z++) {
            BlockPos column = new BlockPos(x, 1, z);
            rod(column.above(3), Content.ROD_FRAME);
            if (x % 2 == 0 && z % 2 == 0) for (int y = 0; y < 3; y++) {
                level.setBlockAndUpdate(at.offset(column.above(y)), wet);
                // One with other fuel on all sides gets too hot with four
                settings(column.above(y), "rods", x > 2 && x < 2 * wide && z > 2 && z < 2 * wide ? "2" : "4");
            }
            if (x % 2 == z % 2) continue;
            for (int y = 0; y < 3; y++) rod(column.above(y), Content.CONTROL_ROD);
            Welds.add(level, Area.between(Convert.key(at.offset(column)), Convert.key(at.offset(column.above(3)))));
        }
        Welds.add(level, Area.between(Convert.key(at.offset(2, 4, 2)), Convert.key(at.offset(2 * wide, 4, 2 * wide))));
        BlockPos drive = drive(wide), motor = drive.east(wide + 1);
        for (int y = 1; y <= 3; y++) set(motor.getX(), motor.getY() - y, motor.getZ(), Content.STEEL_PLATE);
        set(motor, Content.MOTOR.get(), Direction.WEST);
        for (int x = drive.getX() + 1; x < motor.getX(); x++) level.setBlockAndUpdate(at.offset(x, drive.getY(), drive.getZ()), Content.SHAFT.get().defaultBlockState().setValue(MachineBlock.Shaft.AXIS, Direction.Axis.X));
        set(drive, Content.ROD_DRIVE.get(), Direction.SOUTH);
        settings(drive, "name", "rods");
    }

    private void loops() {
        set(INLET, Content.VESSEL_INLET.get(), Direction.EAST);
        set(OUTLET, Content.VESSEL_OUTLET.get(), Direction.EAST);
        settings(OUTLET, "name", "core");

        // From the reactor to the steam generator and back
        for (int x = 7; x <= 8; x++) set(x, 3, 3, Content.HOT_WATER_PIPE);
        set(GENERATOR, Content.STEAM_GENERATOR.get(), Direction.NORTH);
        settings(GENERATOR, "water", "50");
        for (int y = 1; y <= 3; y++) set(10, y, 3, Content.WATER_PIPE);
        set(PRIMARY, Content.WATER_TANK.get(), Direction.NORTH);
        settings(PRIMARY, "fill", "50");
        set(9, 1, 3, Content.WATER_PIPE);
        set(POOL_PUMP, Content.WATER_PUMP.get(), Direction.WEST);
        set(7, 1, 3, Content.WATER_PIPE);

        // From there to the turbines and back
        for (int z = 3; z < 3 + STAGES; z++) {
            set(12, 1, z, Content.CONDENSER, Direction.SOUTH);
            set(12, 2, z, Content.STEAM_TURBINE, Direction.SOUTH);
        }
        set(12, 1, 3 + STAGES, Content.STEEL_PLATE);
        set(POOL_DYNAMO, Content.DYNAMO.get(), Direction.SOUTH);
        for (int x = 9; x <= 12; x++) set(x, 5, 3, Content.STEAM_PIPE);
        for (int y = 3; y <= 4; y++) set(12, y, 3, Content.STEAM_PIPE);
        set(9, 4, 3, Content.STEAM_PIPE);
        for (int y = 1; y <= 3; y++) set(9, y, 5, Content.WATER_PIPE);
        set(9, 3, 4, Content.WATER_PIPE);
        set(11, 1, 5, Content.WATER_PIPE);
        set(FEED, Content.WATER_PUMP.get(), Direction.WEST);
        set(11, 1, 6, Content.WATER_TANK, Direction.WEST);
        settings(new BlockPos(11, 1, 6), "fill", "50");

        battery(POOL_BATTERY, 10);
        for (BlockPos pos : List.of(POOL_PUMP, FEED, POOL_DYNAMO)) wire(POOL_BATTERY, pos, "power");
    }

    private void rod(BlockPos pos, DeferredBlock<?> block) { level.setBlockAndUpdate(at.offset(pos), block.get().defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true)); }

    /** A well with two turbines. */
    static void well(ServerLevel level, BlockPos at, int deep) {
        Plant plant = new Plant(level, at);
        for (int y = 0; y > -deep; y--) plant.set(TAP.getX(), y, TAP.getZ(), Content.PIPE);
        plant.set(TAP, Content.GEOTHERMAL_TAP.get(), Direction.SOUTH);
        plant.battery(WELL_BATTERY, 10);
        plant.row(TAP.getZ(), 2, WELL_BATTERY);
        for (int y = 2; y <= 3; y++) plant.set(TAP.getX(), y, TAP.getZ(), Content.STEAM_PIPE);
        plant.set(5, 1, 4, Content.WATER_TANK, Direction.SOUTH);
        plant.settings(new BlockPos(5, 1, 4), "fill", "50");
    }

    /** Clears a place for pictures, with a floor and a wall behind it. */
    private static void clear(ServerLevel level, BlockPos at) {
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(30, 14, 14))) level.setBlock(pos, (pos.getY() == at.getY() ? Content.CONCRETE.get() : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-3, 1, -3), at.offset(30, 6, -3))) level.setBlock(pos, Content.STEEL_PLATE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        // What an older plant in the same world has dropped
        level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(40)).forEach(ItemEntity::discard);
        level.getServer().tickRateManager().setFrozen(false);
        level.setDayTime(3000);
    }

    static void showPool(ServerLevel level, BlockPos at) {
        level.getEntitiesOfClass(Moving.class, new AABB(at).inflate(40)).forEach(Entity::discard);
        clear(level, at);
        pool(level, at, 3, POOL_SCRIPT);
    }

    /** Both beside each other, for pictures. */
    static void show(ServerLevel level, BlockPos at) {
        clear(level, at);
        reactor(level, at, SCRIPT);
        well(level, at.offset(16, 0, 0), 12);
    }
}
