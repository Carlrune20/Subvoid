package subvoid.mod.content;

import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import subvoid.mod.Subvoid;
import subvoid.mod.wiring.Wiring;

/**
 * What a player hits with a spool, sent to the server.
 *
 * @param wire the wire to remove, or nothing to give up the unfinished one
 * @param at a block that the wire passes
 */
public record WireInput(Optional<UUID> wire, BlockPos at) implements CustomPacketPayload {
    private static final Type<WireInput> TYPE = new Type<>(Subvoid.id("wire_input"));
    private static final StreamCodec<ByteBuf, WireInput> CODEC = StreamCodec.composite(ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), WireInput::wire, BlockPos.STREAM_CODEC, WireInput::at, WireInput::new);
    private static final double SLACK = 2;

    public static void register(RegisterPayloadHandlersEvent event) { event.registrar("1").playToServer(TYPE, CODEC, WireInput::handle); }

    private static void handle(WireInput input, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        if (input.wire.isEmpty()) {
            WireSpoolItem.giveUp(player);
            return;
        }
        if (player.isSpectator() || !player.mayBuild() || !(player.getMainHandItem().getItem() instanceof WireSpoolItem) || !player.canInteractWithBlock(input.at, SLACK)) return;
        if (!player.serverLevel().isLoaded(input.at) || !Wiring.remove(player.serverLevel(), input.at, input.wire.get())) return;
        player.serverLevel().playSound(null, input.at, SoundEvents.SHEEP_SHEAR, SoundSource.BLOCKS, 0.6f, 1.4f);
        player.displayClientMessage(Component.translatable("subvoid.wire.cut", 1), true);
    }

    @Override public Type<WireInput> type() { return TYPE; }
}
