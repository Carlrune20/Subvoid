package subvoid.mod.content;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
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
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;

/** A battery made of the crystals that people put in it. */
public final class CrystalBank extends Machines.Lasting {
    public static final ModelProperty<Crystal.Shown> SHOWN = new ModelProperty<>();

    final Crystal kind;
    private final Crystals crystals;
    private long flow;
    private Crystal.Shown shown = Crystal.Shown.EMPTY;

    CrystalBank(BlockPos pos, BlockState state, Crystal kind, int places) {
        super(pos, state);
        this.kind = kind;
        crystals = new Crystals(places);
    }

    private final class Crystals extends SimpleContainer {
        Crystals(int places) { super(places); }

        @Override public int getMaxStackSize() { return 1; }
        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return stack.getItem() instanceof CrystalItem item && item.kind == kind; }
        @Override public boolean stillValid(Player player) { return Container.stillValidBlockEntity(CrystalBank.this, player); }

        @Override
        public void setChanged() {
            super.setChanged();
            refresh();
        }
    }

    public Container crystals() { return crystals; }

    /** What it takes in, or gives if negative, in milliwatts. */
    long flow() { return flow; }

    /** After a change to its crystals. Clients only hear of what they can see. */
    private void refresh() {
        changed();
        Crystal.Shown now = Crystal.shown(crystals.getItems());
        if (now.equals(shown)) return;
        shown = now;
        if (level != null) sync();
    }

    // People

    @Override public boolean usable() { return true; }
    @Override public void use(Player player) { CrystalMenu.open(player, this); }
    @Override public boolean accepts(ItemStack stack) { return crystals.canPlaceItem(0, stack) && crystals.getItems().stream().anyMatch(ItemStack::isEmpty); }

    @Override
    public void insert(Player player, ItemStack stack) {
        for (int i = 0; i < crystals.getContainerSize(); i++) {
            if (!crystals.getItem(i).isEmpty()) continue;
            crystals.setItem(i, stack.split(1));
            return;
        }
    }

    @Override protected void broken() { Containers.dropContents(level, worldPosition, crystals); }

    // Power

    @Override public PowerSpec power(String port) { return Crystal.power(crystals.getItems()); }

    @Override
    public void powered(String port, PowerResult result) {
        flow = result.charged();
        if (flow == 0) return;
        Crystal.flow(crystals.getItems(), flow);
        refresh();
    }

    @Override
    public String reading() {
        long count = crystals.getItems().stream().filter(Crystal::is).count();
        return Crystal.mah(Crystal.stored(crystals.getItems()), Crystal.capacity(crystals.getItems())) + ", " + Machines.watts(flow) + ", " + count + " of " + crystals.getContainerSize() + " crystals";
    }

    // Saving, and what clients see

    /** Sites say how many crystals it starts with, and how full they are in percent. */
    @Override public Set<String> settingNames() { return Set.of("crystals", "charge"); }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, crystals.getItems(), registries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        crystals.getItems().clear();
        if (tag.contains("Items")) ContainerHelper.loadAllItems(tag, crystals.getItems(), registries);
        else for (int i = 0; i < Math.min(setting("crystals", 0), crystals.getContainerSize()); i++) {
            ItemStack stack = Content.crystal(kind);
            Crystal.store(stack, Math.clamp(setting("charge", 0), 0, 100) * (kind.capacity / 100));
            crystals.getItems().set(i, stack);
        }
        shown = Crystal.shown(crystals.getItems());
    }

    @Override public ModelData getModelData() { return ModelData.of(SHOWN, shown); }

    @Override
    protected void writeClient(CompoundTag tag) { tag.putIntArray("shown", new int[] {shown.filled(), shown.charged(), shown.steps()}); }

    @Override
    protected void readClient(CompoundTag tag) {
        int[] now = tag.getIntArray("shown");
        if (now.length != 3) return;
        shown = new Crystal.Shown(now[0], now[1], now[2]);
        if (level == null) return;
        requestModelDataUpdate();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
    }
}
