package subvoid.mod.content;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import subvoid.api.BlockKey;
import subvoid.api.PortKey;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.mod.grid.Grid;
import subvoid.mod.wiring.LevelNetwork;
import subvoid.sim.BusNetwork;

/** A battery made of the cells that people put in it. */
public final class CellBank extends Machines.Lasting {
    public static final ModelProperty<PowerCell.Shown> SHOWN = new ModelProperty<>();

    /** Light from as many charged crystals as fit. Lithium cells only have small lamps. */
    static final int BRIGHTEST = 9;

    /** How full a sealed one is kept, how fast it fills again in milliwatts, and how many times as fast as usual it runs out without the grid. */
    private static final double KEPT = 0.8;
    private static final long CHARGES = 500_000, SHARED = 4;

    public final PowerCell kind;
    private final Cells cells;
    private long flow;
    private PowerCell.Shown shown = PowerCell.Shown.EMPTY;
    /** Whether nobody has touched it since the world made it. It gives power until then, but keeps its charge, so that a place that people find still has light. */
    private boolean sealed;

    CellBank(BlockPos pos, BlockState state, PowerCell kind, int places) {
        super(pos, state);
        this.kind = kind;
        cells = new Cells(places);
    }

    private final class Cells extends SimpleContainer {
        Cells(int places) { super(places); }

        @Override public int getMaxStackSize() { return 1; }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return stack.getItem() instanceof PowerCellItem item && item.kind == kind; }
        @Override public boolean stillValid(Player player) { return Container.stillValidBlockEntity(CellBank.this, player); }

        @Override
        public void setChanged() {
            super.setChanged();
            refresh();
        }
    }

    public Container cells() { return cells; }

    PowerCell.Shown shown() { return shown; }

    /** What it takes in, or gives if negative, in milliwatts. */
    long flow() { return flow; }

    /** After a change to its cells. Clients only hear of what they can see. */
    private void refresh() {
        changed();
        PowerCell.Shown now = PowerCell.shown(cells.getItems());
        if (now.equals(shown)) return;
        shown = now;
        if (level != null) sync();
        shine();
    }

    private void shine() { shine(kind == PowerCell.LITHIUM || shown.charged() == 0 ? 0 : BRIGHTEST - 5 + Math.ceilDiv(5 * Integer.bitCount(shown.charged()), cells.getContainerSize())); }

    @Override
    public void onLoad() {
        super.onLoad();
        shine();
    }

    // People

    /** From now on its charge is used up. */
    private void touch() {
        if (!sealed) return;
        sealed = false;
        changed();
    }

    /** Someone puts a cable on this port. If a sealed battery on the same wires stayed sealed, it would be a source of power without end. */
    static void touch(ServerLevel level, PortKey port) {
        BusNetwork bus = LevelNetwork.of(level).bus;
        if (bus.machine(port.block()) instanceof CellBank bank) bank.touch();
        for (BlockKey at : bus.connected(port)) if (bus.machine(at) instanceof CellBank bank) bank.touch();
    }

    @Override public boolean usable() { return true; }
    @Override public void use(Player player) {
        touch();
        CellMenu.open(player, this);
    }
    @Override public boolean accepts(ItemStack stack) { return cells.canPlaceItem(0, stack) && cells.getItems().stream().anyMatch(ItemStack::isEmpty); }

    @Override
    public void insert(Player player, ItemStack stack) {
        touch();
        for (int i = 0; i < cells.getContainerSize(); i++) {
            if (!cells.getItem(i).isEmpty()) continue;
            cells.setItem(i, stack.split(1));
            return;
        }
    }

    @Override protected void broken() { Containers.dropContents(level, worldPosition, cells); }

    // Power

    @Override public PowerSpec power(String port) { return PowerCell.power(cells.getItems()); }

    @Override
    public void powered(String port, PowerResult result) {
        flow = result.charged();
        if (sealed) {
            Boolean fed = level instanceof ServerLevel server ? Grid.of(server).feeds(worldPosition) : null;
            // The cable under the site keeps it full. Without that it has to do for everyone, and does not last
            if (fed == null || fed && PowerCell.stored(cells.getItems()) >= PowerCell.capacity(cells.getItems()) * KEPT) return;
            if (fed) flow = CHARGES;
            else flow *= SHARED;
        }
        if (flow == 0) return;
        PowerCell.flow(cells.getItems(), flow);
        refresh();
    }

    @Override
    public String reading() {
        long count = cells.getItems().stream().filter(PowerCell::is).count();
        return PowerCell.mah(PowerCell.stored(cells.getItems()), PowerCell.capacity(cells.getItems())) + ", " + Machines.watts(flow) + ", " + count + " of " + cells.getContainerSize() + " cells" + (sealed ? ", sealed" : "");
    }

    // Saving, and what clients see

    /** Sites say how many cells it starts with, how full they are in percent, and whether it is sealed. */
    @Override public Set<String> settingNames() { return Set.of("cells", "charge", "sealed"); }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, cells.getItems(), registries);
        tag.putBoolean("sealed", sealed);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        sealed = tag.contains("sealed") ? tag.getBoolean("sealed") : setting("sealed").equals("true");
        cells.getItems().clear();
        if (tag.contains("Items")) ContainerHelper.loadAllItems(tag, cells.getItems(), registries);
        else {
            // The battery of older worlds had no cells, only a charge.
            boolean old = tag.contains("stored");
            int count = old ? cells.getContainerSize() : Math.min(setting("cells", 0), cells.getContainerSize());
            long each = old ? Math.clamp(tag.getLong("stored") / count, 0, kind.capacity) : Math.clamp(setting("charge", 0), 0, 100) * (kind.capacity / 100);
            for (int i = 0; i < count; i++) {
                ItemStack stack = Content.cell(kind);
                PowerCell.store(stack, each);
                cells.getItems().set(i, stack);
            }
        }
        shown = PowerCell.shown(cells.getItems());
    }

    @Override public ModelData getModelData() { return ModelData.of(SHOWN, shown); }

    @Override
    protected void writeClient(CompoundTag tag) { tag.putIntArray("shown", shown.numbers()); }

    @Override
    protected void readClient(CompoundTag tag) {
        if (!tag.contains("shown")) return;
        shown = PowerCell.Shown.of(tag.getIntArray("shown"));
        if (level == null) return;
        shine();
        requestModelDataUpdate();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
    }
}
