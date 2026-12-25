package subvoid.mod.arms;

import java.util.Locale;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import subvoid.sim.arms.Figure;

/** Something to shoot at until there are creatures. It walks to and fro, has as much health as a person, and shows what hit it. */
public final class Target extends PathfinderMob {
    private static final int HEALTH = 100, HEAL_AFTER = 100, FORGET_AFTER = 60;
    private static final double PACE = 4, SPEED = 0.2, CLOSE = 0.3;

    private Vec3 home = Vec3.ZERO;
    private boolean walks = true, back;
    private int sinceShot;

    public Target(EntityType<? extends Target> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setCustomNameVisible(true);
    }

    static AttributeSupplier.Builder attributes() { return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED); }

    /** Where it walks to and fro. */
    public void home(Vec3 home, boolean walks) {
        this.home = home;
        this.walks = walks;
    }

    /** @param stopped the damage that its armor took */
    void struck(Figure.Zone zone, double damage, double stopped) {
        sinceShot = 0;
        String key = "subvoid.target.hit" + (stopped > 0 ? ".armor" : "");
        setCustomName(Component.translatable(key, Component.translatable("subvoid.zone." + zone.name().toLowerCase(Locale.ROOT)), Math.round(damage), Math.max(0, Math.round(getHealth() - damage)), HEALTH, Math.round(stopped)));
    }

    @Override
    protected void customServerAiStep() {
        if (home == Vec3.ZERO) home = position();
        if (++sinceShot == HEAL_AFTER) setHealth(getMaxHealth());
        if (sinceShot == HEAL_AFTER + FORGET_AFTER) setCustomName(null);
        if (!walks) return;
        double to = home.x + (back ? -PACE : PACE);
        if (Math.abs(to - getX()) < CLOSE || horizontalCollision) back = !back;
        getMoveControl().setWantedPosition(home.x + (back ? -PACE : PACE), getY(), home.z, 1);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (level().isClientSide || hand != InteractionHand.MAIN_HAND) return InteractionResult.sidedSuccess(level().isClientSide);
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof ArmorItem armor) {
            // It wears a copy, so that the player keeps their own.
            setItemSlot(armor.getEquipmentSlot(), held.copy());
            setDropChance(armor.getEquipmentSlot(), 0);
        } else if (player.isShiftKeyDown()) discard();
        else {
            walks = !walks;
            home = position();
            setDeltaMovement(0, Mth.clamp(getDeltaMovement().y, -1, 0), 0);
        }
        return InteractionResult.SUCCESS;
    }

    @Override public boolean isPushable() { return false; }
    @Override protected boolean shouldDespawnInPeaceful() { return false; }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Walks", walks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        walks = tag.getBoolean("Walks");
    }
}
