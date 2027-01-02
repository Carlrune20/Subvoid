package subvoid.mod.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import subvoid.mod.client.Torches;

/** Flashlights light up machines and particles. Blocks that are part of a chunk ask with another kind of world, and are lit by {@link Torches} itself. */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @ModifyReturnValue(method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I", at = @At("RETURN"))
    private static int subvoid$torch(int light, BlockAndTintGetter level, BlockState state, BlockPos pos) { return level instanceof ClientLevel ? Torches.brighten(pos, light) : light; }
}
