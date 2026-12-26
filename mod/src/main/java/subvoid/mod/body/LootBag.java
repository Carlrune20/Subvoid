package subvoid.mod.body;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import subvoid.mod.content.Content;

/** Everything that someone carried when they died. It stays until it is empty, and anyone can open it. */
public final class LootBag extends Entity {
    private static final int SIZE = 6 * 9;
    private static final double GRAVITY = 0.04, DRAG = 0.98, GROUND_DRAG = 0.6, FLOAT = 0.02, SINK = 0.06, REACH = 8;

    private final SimpleContainer items = new SimpleContainer(SIZE) {
        @Override public boolean stillValid(Player player) { return isAlive() && player.distanceToSqr(LootBag.this) < REACH * REACH; }
    };

    public LootBag(EntityType<? extends LootBag> type, Level level) { super(type, level); }

    // Death

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        List<ItemStack> all = new ArrayList<>(event.getDrops().stream().map(ItemEntity::getItem).toList());
        // What is on the cursor or laid out for crafting would fall to the ground later.
        if (!all.isEmpty()) for (AbstractContainerMenu menu : List.of(player.containerMenu, player.inventoryMenu)) {
            all.add(menu.getCarried());
            menu.setCarried(ItemStack.EMPTY);
            for (Slot slot : menu.slots) if (slot.container instanceof CraftingContainer) all.add(slot.container.removeItemNoUpdate(slot.getContainerSlot()));
        }
        if (!player.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) all.add(Backpacks.pack(player).removeItemNoUpdate(0));
        all.removeIf(ItemStack::isEmpty);
        if (all.isEmpty()) return;
        event.setCanceled(true);
        ServerLevel level = player.serverLevel();
        Vec3 at = player.position();
        if (at.y < level.getMinBuildHeight()) at = Body.lastGround(player).equals(Vec3.ZERO) ? level.getSharedSpawnPos().getBottomCenter() : Body.lastGround(player);
        for (int from = 0; from < all.size(); from += SIZE) {
            LootBag bag = new LootBag(Content.LOOT_BAG.get(), level);
            for (ItemStack stack : all.subList(from, Math.min(all.size(), from + SIZE))) bag.items.addItem(stack);
            bag.setCustomName(Component.translatable("subvoid.loot_bag.of", player.getGameProfile().getName()));
            bag.moveTo(at.x, at.y, at.z, player.getYRot(), 0);
            level.addFreshEntity(bag);
        }
        player.sendSystemMessage(Component.translatable("subvoid.loot_bag.left", BlockPos.containing(at).toShortString()));
    }

    // In the world

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!level().isClientSide) {
            if (player.isSecondaryUseActive()) takeAll(player);
            else player.openMenu(new SimpleMenuProvider((id, inventory, someone) -> ChestMenu.sixRows(id, inventory, items), getDisplayName()));
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    /** Moves as much as fits to a player. A backpack goes on their back first, so that there is room in it. */
    private void takeAll(Player player) {
        for (ItemStack stack : items.getItems()) Backpacks.wear(player, stack);
        for (ItemStack stack : items.getItems()) player.getInventory().add(stack);
        items.setChanged();
    }

    public boolean isEmpty() { return items.isEmpty(); }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && items.isEmpty()) {
            discard();
            return;
        }
        Vec3 speed = getDeltaMovement();
        if (isInWater() || isInLava()) setDeltaMovement(speed.x * GROUND_DRAG, Math.min(speed.y + FLOAT, SINK), speed.z * GROUND_DRAG);
        else applyGravity();
        move(MoverType.SELF, getDeltaMovement());
        double drag = onGround() ? GROUND_DRAG : DRAG;
        setDeltaMovement(getDeltaMovement().multiply(drag, DRAG, drag));
    }

    @Override protected double getDefaultGravity() { return GRAVITY; }
    @Override public boolean isPickable() { return true; }
    @Override public boolean isInvulnerable() { return true; }
    @Override protected MovementEmission getMovementEmission() { return MovementEmission.NONE; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        NonNullList<ItemStack> saved = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, saved, registryAccess());
        for (int i = 0; i < SIZE; i++) items.setItem(i, saved.get(i));
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) { ContainerHelper.saveAllItems(tag, items.getItems(), registryAccess()); }
}
