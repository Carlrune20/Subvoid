package subvoid.mod.content;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Bus;
import subvoid.api.Frame;
import subvoid.api.Pipe;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.sim.steam.Core;
import subvoid.sim.steam.Steam;

/** Boils water with fuel rods. What stands beside what in its grid decides how hot it gets. {@link Core} has the rules. */
public final class Reactor extends MachineBlockEntity {
    /** Columns of the grid without chambers, and with a chamber on every side but the front. */
    public static final int LEAST = 3, MOST = 8;
    /** Water that fits into the core and into each chamber, and steam in each of them. */
    private static final double WATER = 1_000_000, MORE_WATER = 500_000, STEAM = 500_000;
    /** How fast the control rods move, in percent a tick. The last is for when they shall go all the way in. */
    private static final double PULL = 0.25, PUSH = 1, DROP = 2.5;
    private static final int BREAK_TICKS = 60, ALARM_TICKS = 20, LOOK_TICKS = 20;
    private static final float BLAST = 5;

    private final Report report = new Report(this);
    private final Core core = new Core();
    private final SimpleContainer parts = new SimpleContainer(MOST * Core.ROWS) {
        @Override public int getMaxStackSize() { return 1; }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return part(stack) != null && slot % MOST < columns; }
        @Override public boolean stillValid(Player player) { return !isRemoved() && player.distanceToSqr(worldPosition.getCenter()) < 100; }

        @Override
        public void setChanged() {
            super.setChanged();
            grid = null;
            changed();
        }
    };
    private int columns = LEAST;
    private Core.Part @Nullable [] grid;
    private Core.Result last = new Core.Result(0, 0);
    /** How far out the control rods are and should be, in percent. */
    private double out;
    private int wanted;
    private double water, steam, burnt;

    Reactor(BlockPos pos, BlockState state) { super(pos, state); }

    /** What an item does in the grid, or null. */
    static Core.@Nullable Part part(ItemStack stack) {
        Item item = stack.getItem();
        return item == Content.FUEL_ROD.get() ? Core.Part.FUEL : item == Content.WATER_CHANNEL.get() ? Core.Part.CHANNEL : item == Content.HEAT_SPREADER.get() ? Core.Part.SPREADER : item == Content.NEUTRON_REFLECTOR.get() ? Core.Part.REFLECTOR : null;
    }

    /** What is in the columns that are there, row after row. */
    static Core.Part[] grid(Container parts, int columns) {
        Core.Part[] grid = new Core.Part[columns * Core.ROWS];
        for (int i = 0; i < grid.length; i++) grid[i] = part(parts.getItem(i / columns * MOST + i % columns));
        return grid;
    }

    private Direction front() { return getBlockState().getValue(MachineBlock.Facing.FACING); }

    private int chambers() { return columns - LEAST; }
    private double mostWater() { return WATER + MORE_WATER * chambers(); }
    private double mostSteam() { return STEAM * (1 + chambers()); }

    /** The chambers that belong to it. One that touches two cores belongs to the first that it finds. */
    private List<BlockPos> near() {
        List<BlockPos> found = new ArrayList<>();
        for (Direction side : Direction.values()) if (side != front() && level.getBlockEntity(worldPosition.relative(side)) instanceof Chamber chamber && chamber.core() == this) found.add(chamber.getBlockPos());
        return found;
    }

    private void look() {
        int now = LEAST + near().size();
        if (now == columns) return;
        columns = now;
        grid = null;
        for (int i = 0; i < parts.getContainerSize(); i++) if (i % MOST >= columns && !parts.getItem(i).isEmpty()) Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY() + 1, worldPosition.getZ(), parts.removeItemNoUpdate(i));
        water = Math.min(water, mostWater());
        steam = Math.min(steam, mostSteam());
        changed();
    }

    @Override
    protected void run(Outbox outbox) {
        long time = level.getGameTime();
        if (time % LOOK_TICKS == 0) look();
        if (grid == null) grid = grid(parts, columns);
        double before = out;
        out = wanted > out ? Math.min(wanted, out + PULL) : Math.max(wanted, out - (wanted == 0 ? DROP : PUSH));
        last = core.tick(grid, out / 100, water / mostWater());
        double boiled = Math.min(water, Steam.boiled(last.boiling()));
        water -= boiled;
        steam += boiled;
        if (steam > mostSteam()) {
            // The safety valve
            steam = mostSteam();
            if (time % 2 == 0) Plumbing.puff(level, worldPosition.getCenter().add(0.4, 0.6, 0.4), new Vec3(0, 1, 0), 2);
            if (time % 10 == 0) Plumbing.hiss(level, worldPosition, 0.8f);
        }
        burn();
        if (before != out || boiled > 0 || core.temperature() > Core.COLD) changed();
        if (time % Machines.TICKS == 0) active(last.heat() > 1);
        if (core.temperature() > Core.ALARM && time % ALARM_TICKS == 0) level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 4, core.temperature() > Core.BREAKS ? 1.6f : 1);
        if (core.temperature() > Core.BREAKS && time % BREAK_TICKS == 0) boil();
        if (core.temperature() > Core.MELTS) melt();
    }

    /** Wears down all fuel rods, as much as the control rods are out. */
    private void burn() {
        burnt += out / 100;
        double each = (double) Core.LIFE / Content.FUEL_ROD.get().getDefaultInstance().getMaxDamage();
        if (burnt < each) return;
        burnt -= each;
        for (int i = 0; i < parts.getContainerSize(); i++) {
            ItemStack rod = parts.getItem(i);
            if (part(rod) != Core.Part.FUEL) continue;
            rod.setDamageValue(rod.getDamageValue() + 1);
            if (rod.getDamageValue() >= rod.getMaxDamage()) parts.setItem(i, Content.SPENT_FUEL_ROD.toStack());
        }
    }

    /** Too hot: one of the water channels bursts. */
    private void boil() {
        List<Integer> left = new ArrayList<>();
        for (int i = 0; i < parts.getContainerSize(); i++) if (part(parts.getItem(i)) == Core.Part.CHANNEL) left.add(i);
        if (left.isEmpty()) return;
        parts.setItem(left.get(level.random.nextInt(left.size())), ItemStack.EMPTY);
        level.playSound(null, worldPosition, SoundEvents.ITEM_BREAK, SoundSource.BLOCKS, 1.5f, 0.6f);
        Plumbing.puff(level, worldPosition.getCenter().add(0, 0.6, 0), new Vec3(0, 1, 0), 12);
    }

    /** The core, its chambers and everything in them are lost, and so is what stands close by. */
    private void melt() {
        ServerLevel server = (ServerLevel) level;
        Vec3 center = worldPosition.getCenter();
        parts.clearContent();
        for (BlockPos chamber : near()) server.removeBlock(chamber, false);
        server.removeBlock(worldPosition, false);
        server.explode(null, center.x, center.y, center.z, BLAST, true, Level.ExplosionInteraction.BLOCK);
    }

    // Water and steam

    @Override public Pipe pipe(Bus bus) { return bus == Bus.WATER ? Pipe.vessel() : null; }
    @Override public PowerSpec flow(String port) { return flowing(port); }
    @Override public void flowed(String port, PowerResult result) { flow(result); }

    /** The same for the core and each of its chambers, so that they take and give equal parts. */
    PowerSpec flowing(String port) {
        int openings = 1 + chambers();
        return port.startsWith("steam") ? PowerSpec.source((long) (steam / openings)) : PowerSpec.load((long) ((mostWater() - water) / openings), 0).underPressure();
    }

    void flow(PowerResult result) {
        steam = Math.max(0, steam - result.supplied());
        water = Math.min(mostWater(), water + result.received());
    }

    // People and computers

    @Override public Set<String> settingNames() { return Set.of(NAME, "layout", "rods", "water"); }
    @Override public boolean usable() { return true; }
    @Override public void use(Player player) { ReactorMenu.open(player, this); }

    @Override
    public void receive(String port, Frame frame) {
        Integer percent = Report.percent(frame);
        if (percent != null) rods(percent);
    }

    /** Moves the control rods until they are out this far, in percent. */
    void rods(int out) {
        wanted = Math.clamp(out, 0, 100);
        changed();
    }

    Container parts() { return parts; }

    /** What the menu shows, in the order of its numbers. */
    ContainerData numbers() {
        return new ContainerData() {
            @Override
            public int get(int index) {
                return (int) Math.round(switch (index) {
                    case ReactorMenu.TEMPERATURE -> core.temperature();
                    case ReactorMenu.HEAT -> last.heat() / 10;
                    case ReactorMenu.BOILING -> last.boiling() / 10;
                    case ReactorMenu.WATER -> 100 * water / mostWater();
                    case ReactorMenu.STEAM -> 100 * steam / mostSteam();
                    case ReactorMenu.RODS -> out;
                    case ReactorMenu.WANTED -> wanted;
                    default -> columns;
                });
            }

            @Override public void set(int index, int value) {}
            @Override public int getCount() { return ReactorMenu.NUMBERS; }
        };
    }

    /** Degrees, watts of heat, steam and water in percent, and how far the control rods are out. */
    @Override protected String state() { return report.of(() -> String.format(Locale.ROOT, "%.0f %.0f %.0f %.0f %.0f", core.temperature(), last.heat(), 100 * steam / mostSteam(), 100 * water / mostWater(), out)); }

    @Override
    public String reading() {
        return String.format(Locale.ROOT, "%.0f degrees, %,.0f W of heat, rods %.0f%% out, water %.0f%%, steam %.0f%%", core.temperature(), last.heat(), out, 100 * water / mostWater(), 100 * steam / mostSteam()) + (core.temperature() > Core.ALARM ? ", TOO HOT" : "");
    }

    @Override protected void broken() { Containers.dropContents(level, worldPosition, parts); }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, parts.getItems(), registries);
        tag.putInt("columns", columns);
        tag.putDouble("temperature", core.temperature());
        tag.putDouble("decay", core.decay());
        tag.putDouble("out", out);
        tag.putInt("wanted", wanted);
        tag.putDouble("water", water);
        tag.putDouble("steam", steam);
        tag.putDouble("burnt", burnt);
    }

    /** In a site, {@code layout} has a word for each row, with F for fuel, W for a water channel, S for a spreader, R for a reflector and a dot for nothing. */
    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        parts.getItems().clear();
        grid = null;
        boolean saved = tag.contains("columns");
        columns = saved ? Math.clamp(tag.getInt("columns"), LEAST, MOST) : LEAST;
        if (saved) ContainerHelper.loadAllItems(tag, parts.getItems(), registries);
        else {
            String[] rows = setting("layout").toUpperCase(Locale.ROOT).split(" ");
            // Its chambers are not there yet, and would come too late
            for (int y = 0; y < Math.min(rows.length, Core.ROWS); y++) {
                columns = Math.clamp(rows[y].length(), columns, MOST);
                for (int x = 0; x < Math.min(rows[y].length(), MOST); x++) parts.getItems().set(y * MOST + x, item(rows[y].charAt(x)));
            }
        }
        core.set(tag.contains("temperature") ? tag.getDouble("temperature") : Core.COLD, tag.getDouble("decay"));
        wanted = Math.clamp(saved ? tag.getInt("wanted") : setting("rods", 0), 0, 100);
        out = Math.clamp(tag.getDouble("out"), 0, 100);
        water = saved ? Math.clamp(tag.getDouble("water"), 0, mostWater()) : mostWater() * Math.clamp(setting("water", 0), 0, 100) / 100;
        steam = Math.clamp(tag.getDouble("steam"), 0, mostSteam());
        burnt = tag.getDouble("burnt");
    }

    private static ItemStack item(char mark) {
        return switch (mark) {
            case 'F' -> Content.FUEL_ROD.toStack();
            case 'W' -> Content.WATER_CHANNEL.toStack();
            case 'S' -> Content.HEAT_SPREADER.toStack();
            case 'R' -> Content.NEUTRON_REFLECTOR.toStack();
            default -> ItemStack.EMPTY;
        };
    }

    /** Makes the core beside it bigger by one column. Pipes on it lead into the core. */
    static final class Chamber extends MachineBlockEntity {
        Chamber(BlockPos pos, BlockState state) { super(pos, state); }

        @Nullable Reactor core() {
            for (Direction side : Direction.values())
                if (level.isLoaded(worldPosition.relative(side)) && level.getBlockEntity(worldPosition.relative(side)) instanceof Reactor core && core.front() != side.getOpposite()) return core;
            return null;
        }

        @Override public Pipe pipe(Bus bus) { return bus == Bus.WATER ? Pipe.vessel() : null; }

        @Override
        public PowerSpec flow(String port) {
            Reactor core = core();
            return core == null ? PowerSpec.NONE : core.flowing(port);
        }

        @Override
        public void flowed(String port, PowerResult result) {
            Reactor core = core();
            if (core != null) core.flow(result);
        }

        @Override
        protected void run(Outbox outbox) {
            if (level.getGameTime() % LOOK_TICKS != 0) return;
            Reactor core = core();
            active(core != null && core.active());
        }

        @Override protected String state() { return null; }
        @Override public boolean usable() { return true; }

        @Override
        public void use(Player player) {
            Reactor core = core();
            if (core != null) core.use(player);
        }

        @Override
        public String reading() {
            Reactor core = core();
            return core == null ? "no reactor core beside it" : core.reading();
        }
    }
}
