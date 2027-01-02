package subvoid.mod.mixin;

import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import subvoid.mod.client.SkyView;

/** Makes places without light black. The game adds some grey after the last moment where a dimension can change the light. */
@Mixin(LightTexture.class)
abstract class LightTextureMixin {
    @ModifyArg(method = "updateLightTexture", index = 2, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/NativeImage;setPixelRGBA(III)V"))
    private int subvoid$darken(int blockLight, int skyLight, int color) { return SkyView.darken(skyLight, color); }
}
