package subvoid.mod.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import subvoid.mod.wiring.Tripwires;

/** Adds hanging wires to what stops someone. The game has no event for that. */
@Mixin(Entity.class)
abstract class EntityMixin {
    @ModifyExpressionValue(method = "collide", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntityCollisions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<VoxelShape> subvoid$wires(List<VoxelShape> shapes, Vec3 way) { return Tripwires.add((Entity) (Object) this, way, shapes); }
}
