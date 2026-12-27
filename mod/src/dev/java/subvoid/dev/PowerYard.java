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
import subvoid.mod.Convert;
import subvoid.mod.content.Building;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.sky.Skies;
import subvoid.mod.sky.Winds;
import subvoid.mod.wiring.Wiring;

/** Solar tables and wind turbines, for pictures. */
final class PowerYard {
    private final ServerLevel level;
    private final BlockPos at;

    private PowerYard(ServerLevel level, BlockPos at) {
        this.level = level;
        this.at = at;
    }

    private void set(int x, int y, int z, BlockState state) { level.setBlockAndUpdate(at.offset(x, y, z), state); }

    private void set(int x, int y, int z, DeferredBlock<?> block, Direction facing) { set(x, y, z, block.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing)); }

    private MachineBlockEntity machine(int x, int y, int z) { return (MachineBlockEntity) level.getBlockEntity(at.offset(x, y, z)); }

    private void wire(BlockPos from, BlockPos to, String port, String type, long capacity) {
        Wiring.connect(level, new PortKey(Convert.key(at.offset(from)), port), new PortKey(Convert.key(at.offset(to)), port), List.of(), type, capacity);
    }

    private void clear(long time) {
        level.getServer().tickRateManager().setFrozen(false);
        level.setDayTime(time);
        Skies.set(level, "low_sun");
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-4, 0, -4), at.offset(27, 20, 20))) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-4, -1, -4), at.offset(27, -1, 20))) level.setBlock(pos, Building.INDUSTRIAL_FLOOR.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(40)).forEach(Entity::discard);
    }

    /** Six tables, a sensor and a battery. One of them is not finished. */
    static void solar(ServerLevel level, BlockPos at) {
        PowerYard yard = new PowerYard(level, at);
        yard.clear(8200);
        BlockPos battery = new BlockPos(2, 0, 10), sensor = new BlockPos(5, 0, 9);
        yard.set(2, 0, 10, Content.POWER_RIG, Direction.NORTH);
        yard.set(5, 0, 9, Content.SUN_SENSOR, Direction.SOUTH);
        for (int i = 0; i < 6; i++) {
            BlockPos table = new BlockPos(5 + i % 3 * 4, 0, 5 + i / 3 * 7);
            yard.set(table.getX(), 0, table.getZ(), Content.SOLAR_ARRAY, Direction.SOUTH);
            MachineBlockEntity array = yard.machine(table.getX(), 0, table.getZ());
            var saved = array.saveWithFullMetadata(level.registryAccess());
            saved.putInt("panels", i == 5 ? 2 : 6);
            saved.putDouble("from", 215);
            saved.putDouble("goal", 215);
            array.loadWithComponents(saved, level.registryAccess());
            level.sendBlockUpdated(at.offset(table), array.getBlockState(), array.getBlockState(), Block.UPDATE_CLIENTS);
            yard.wire(battery, table, "power", "subvoid:orange_wire", 2_000_000);
            yard.wire(sensor, table, "data", "subvoid:data_wire", 256);
        }
    }

    /** Two turbines of each kind on towers. The nearest one drives a dynamo through gears and a brake, and a gauge watches the wind. */
    static void wind(ServerLevel level, BlockPos at) {
        PowerYard yard = new PowerYard(level, at);
        yard.clear(10600);
        Winds.set(level, 9);
        yard.tower(6, 6, 8, Content.WIND_TURBINE, 3);
        yard.tower(15, 4, 10, Content.WIND_TURBINE, 3);
        yard.tower(11, 12, 6, Content.UPRIGHT_WIND_TURBINE, 3);
        yard.tower(18, 13, 7, Content.UPRIGHT_WIND_TURBINE, 1);
        yard.set(6, 0, 6, Content.CORNER_GEARBOX, Direction.WEST);
        yard.machine(6, 0, 6).loadWithComponents(BusTests.settings("gears", "up:military_large right:military_small"), level.registryAccess());
        yard.set(6, 0, 7, Content.GEARBOX, Direction.SOUTH);
        yard.set(6, 0, 8, Content.BRAKE, Direction.SOUTH);
        yard.set(6, 0, 9, Content.DYNAMO, Direction.SOUTH);
        yard.set(3, 0, 10, Content.POWER_RIG, Direction.NORTH);
        yard.wire(new BlockPos(6, 0, 9), new BlockPos(3, 0, 10), "power", "subvoid:orange_wire", 2_000_000);
        for (int y = 0; y < 3; y++) yard.set(3, y, 7, Building.LATTICE_TRUSS.get().defaultBlockState());
        yard.set(3, 3, 7, Content.WIND_GAUGE, Direction.NORTH);
    }

    private void tower(int x, int z, int high, DeferredBlock<?> turbine, int blades) {
        for (int y = 0; y < high; y++) set(x, y, z, Content.TOWER_SHAFT.get().defaultBlockState());
        set(x, high, z, turbine, Direction.NORTH);
        machine(x, high, z).loadWithComponents(BusTests.settings("blades", String.valueOf(blades)), level.registryAccess());
    }
}
