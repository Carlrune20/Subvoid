package subvoid.mod.content;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.entity.PartEntity;

/** One solid box of what moves. An entity has only one box of its own, and people must be able to walk into an elevator. */
final class Solid extends PartEntity<Entity> {
    /** How far above or below a surface someone still counts as standing on it. */
    private static final double REACH = 0.3;

    private AABB box;

    /** @param box relative to its parent */
    Solid(Entity parent, AABB box) {
        super(parent);
        this.box = box;
        noPhysics = true;
        blocksBuilding = true;
    }

    /** Changes its size and its place on the parent. */
    void box(AABB box) {
        this.box = box;
        setPos(getParent().position());
    }

    /** Everyone who stands on one of these, with the height of the surface under them. */
    static Map<Entity, Double> riders(Entity parent, Solid[] parts) {
        Map<Entity, Double> riders = new HashMap<>();
        for (Solid part : parts) {
            AABB box = part.getBoundingBox();
            double top = box.maxY;
            for (Entity rider : parent.level().getEntities(parent, new AABB(box.minX, top - REACH, box.minZ, box.maxX, top + REACH, box.maxZ),
                    e -> !(e instanceof PartEntity) && !e.isMultipartEntity() && !e.isSpectator() && (!e.noPhysics || e instanceof Player) && !e.isPassenger() && Math.abs(e.getY() - top) < REACH
                            && !(e instanceof Player p && p.getAbilities().flying))) riders.merge(rider, top, Math::max);
        }
        return riders;
    }

    /** Whether this side should move someone. Each player's own client moves that player. */
    static boolean moves(Entity rider) { return rider.level().isClientSide ? rider.isControlledByLocalInstance() : !(rider instanceof Player); }

    @Override protected AABB makeBoundingBox() { return box == null ? super.makeBoundingBox() : box.move(position()); }
    @Override public boolean canBeCollidedWith() { return getParent().isAlive(); }
    @Override public boolean isPickable() { return false; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
