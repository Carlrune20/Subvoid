package subvoid.mod.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** Holds rows of nine stacks of items, and may start with random loot. */
public final class StorageCrate extends RandomizableContainerBlockEntity {
    private static final String SETTINGS = "settings";
    private final int rows;
    private NonNullList<ItemStack> items;
    /** What is written on the paper that someone left in it, until the first one looks. */
    private String note = "";

    public StorageCrate(BlockPos pos, BlockState state) {
        super(Content.CRATE.get(), pos, state);
        rows = ((CrateBlock) state.getBlock()).rows;
        items = NonNullList.withSize(rows * 9, ItemStack.EMPTY);
    }

    @Override public int getContainerSize() { return items.size(); }

    @Override protected NonNullList<ItemStack> getItems() { return items; }

    @Override protected void setItems(NonNullList<ItemStack> items) { this.items = items; }

    @Override protected Component getDefaultName() { return getBlockState().getBlock().getName(); }

    @Override protected AbstractContainerMenu createMenu(int id, Inventory inventory) { return new ChestMenu(rows == 2 ? MenuType.GENERIC_9x2 : MenuType.GENERIC_9x3, id, inventory, this, rows); }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!trySaveLootTable(tag)) ContainerHelper.saveAllItems(tag, items, registries);
        if (note.isEmpty()) return;
        CompoundTag settings = new CompoundTag();
        settings.putString(Locker.NOTE, note);
        tag.put(SETTINGS, settings);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
        if (!tryLoadLootTable(tag)) ContainerHelper.loadAllItems(tag, items, registries);
        note = tag.getCompound(SETTINGS).getString(Locker.NOTE);
    }

    /** The paper comes with the loot. */
    @Override
    public void unpackLootTable(@Nullable Player player) {
        // It asks for itself again while it fills
        String left = note;
        note = "";
        super.unpackLootTable(player);
        if (left.isEmpty()) return;
        int free = 0;
        while (free < items.size() - 1 && !items.get(free).isEmpty()) free++;
        items.set(free, NoteItem.of(left));
        setChanged();
    }

    @Override public void startOpen(Player player) { sound(player, 0.8f); }

    @Override public void stopOpen(Player player) { sound(player, 0.7f); }

    private void sound(Player player, float pitch) {
        if (level != null && !player.isSpectator()) level.playSound(null, worldPosition, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.4f, pitch);
    }

    public static final class CrateBlock extends Structures.Turned implements EntityBlock {
        private final int rows;

        /** @param rows two or three */
        public CrateBlock(Properties properties, int rows, VoxelShape shape) {
            super(properties, true, shape);
            this.rows = rows;
        }

        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new StorageCrate(pos, state); }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof StorageCrate crate) player.openMenu(crate);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
            Containers.dropContentsOnDestroy(state, next, level, pos);
            super.onRemove(state, level, pos, next, moved);
        }

        @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

        @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) { return AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(pos)); }
    }
}
