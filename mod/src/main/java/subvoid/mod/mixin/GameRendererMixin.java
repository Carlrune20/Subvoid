package subvoid.mod.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import subvoid.mod.client.WorldLight;

/** The hands are done. Later the game forgets how far away everything is, and what glows on a gun would shine through it. */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void subvoid$hands(CallbackInfo info) { WorldLight.onHandsDrawn(); }
}
