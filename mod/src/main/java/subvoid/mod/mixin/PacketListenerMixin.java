package subvoid.mod.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import subvoid.mod.body.Backpacks;

/** While the creative menu is open, the game takes the slots of the inventory for those of that menu, which has fewer. */
@Mixin(ClientPacketListener.class)
abstract class PacketListenerMixin {
    @Inject(method = "handleContainerSetSlot", cancellable = true, at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V", shift = At.Shift.AFTER))
    private void subvoid$backpack(ClientboundContainerSetSlotPacket packet, CallbackInfo info) {
        var player = Minecraft.getInstance().player;
        if (player == null || packet.getContainerId() != player.inventoryMenu.containerId || packet.getSlot() < Backpacks.SLOT) return;
        player.inventoryMenu.setItem(packet.getSlot(), packet.getStateId(), packet.getItem());
        info.cancel();
    }
}
