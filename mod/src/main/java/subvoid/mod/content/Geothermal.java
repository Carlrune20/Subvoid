package subvoid.mod.content;

import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.api.Bus;
import subvoid.api.Pipe;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.mod.wiring.LevelNetwork;
import subvoid.sim.steam.Steam;

/** Stands on a well of upright pipes and boils water with the heat at its lower end. The deeper, the hotter. */
final class Geothermal extends MachineBlockEntity {
    /** Fewer pipes do not make a well. */
    static final int SHORTEST = 8;
    /** Watts at this height and above, and more for each block below it. In our world the bottom is at -128. */
    private static final int WARM = 0, LEAST = 2000, DEEPER = 100;
    /** How much hotter a well is that ends in lava. */
    private static final double LAVA = 1.25;
    /** Wells this close together, in blocks, share the heat. */
    private static final int APART = 16;
    private static final int LOOK_TICKS = 40;
    private static final double WATER = 200_000, STEAM = 200_000;

    private final Report report = new Report(this);
    private double water, steam, boiled;
    private int length, sharing = 1;
    private double heat;

    Geothermal(BlockPos pos, BlockState state) { super(pos, state); }

    /** What a well that ends at this height gives, in watts. */
    static double heat(int bottom, boolean lava) { return (LEAST + DEEPER * Math.max(0, WARM - bottom)) * (lava ? LAVA : 1); }

    private void look() {
        length = 0;
        BlockPos.MutableBlockPos at = worldPosition.mutable().move(Direction.DOWN);
        while (level.getBlockState(at).is(Content.PIPE) && level.getBlockState(at).getValue(RotatedPillarBlock.AXIS) == Direction.Axis.Y) {
            length++;
            at.move(Direction.DOWN);
        }
        sharing = (int) LevelNetwork.of((ServerLevel) level).bus.machines().stream().filter(machine -> machine instanceof Geothermal other && other.length >= SHORTEST && Math.hypot(other.worldPosition.getX() - worldPosition.getX(), other.worldPosition.getZ() - worldPosition.getZ()) < APART).count();
        heat = length < SHORTEST ? 0 : heat(at.getY(), level.getFluidState(at).is(FluidTags.LAVA)) / Math.max(1, sharing);
    }

    @Override
    protected void run(Outbox outbox) {
        if ((level.getGameTime() + worldPosition.hashCode()) % LOOK_TICKS == 0 || level.getGameTime() < 2) look();
        boiled = Math.min(Steam.boiled(heat), Math.min(water, STEAM - steam));
        if (boiled > 0) {
            water -= boiled;
            steam += boiled;
            changed();
        }
        if (level.getGameTime() % Machines.TICKS == 0) active(boiled > 0);
    }

    @Override public Pipe pipe(Bus bus) { return bus == Bus.WATER ? Pipe.vessel() : null; }

    @Override public PowerSpec flow(String port) { return port.startsWith("steam") ? PowerSpec.source((long) steam) : PowerSpec.load((long) (WATER - water), 0).underPressure(); }

    @Override
    public void flowed(String port, PowerResult result) {
        steam -= result.supplied();
        water += result.received();
    }

    /** Liters of steam it makes in a second, how full of steam it is, and how full of water, in percent. */
    @Override protected String state() { return report.of(() -> String.format(Locale.ROOT, "%.0f %.0f %.0f", Steam.liters(boiled), 100 * steam / STEAM, 100 * water / WATER)); }
    @Override public Set<String> settingNames() { return Set.of(NAME); }

    @Override
    public String reading() {
        if (length < SHORTEST) return "needs a well of " + SHORTEST + " upright pipes or more below, has " + length;
        return Plumbing.liters(boiled) + " of " + Plumbing.liters(Steam.boiled(heat)) + ", " + length + " deep, water " + Math.round(100 * water / WATER) + "%, steam " + Math.round(100 * steam / STEAM) + "%" + (sharing > 1 ? ", shares its heat with " + (sharing - 1) + " more" : "") + (water < 1 ? ", needs a pump" : "");
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putDouble("water", water);
        tag.putDouble("steam", steam);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        water = Math.clamp(tag.getDouble("water"), 0, WATER);
        steam = Math.clamp(tag.getDouble("steam"), 0, STEAM);
    }
}
