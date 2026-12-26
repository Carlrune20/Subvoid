package subvoid.dev;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.registries.DeferredBlock;
import subvoid.api.PortKey;
import subvoid.mod.Convert;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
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

    /** Both beside each other, for pictures. */
    static void show(ServerLevel level, BlockPos at) {
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(30, 14, 14))) level.setBlock(pos, (pos.getY() == at.getY() ? Content.CONCRETE.get() : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-3, 1, -3), at.offset(30, 6, -3))) level.setBlock(pos, Content.STEEL_PLATE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        // What an older plant in the same world has dropped
        level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(40)).forEach(ItemEntity::discard);
        level.getServer().tickRateManager().setFrozen(false);
        level.setDayTime(3000);
        reactor(level, at, SCRIPT);
        well(level, at.offset(16, 0, 0), 12);
    }
}
