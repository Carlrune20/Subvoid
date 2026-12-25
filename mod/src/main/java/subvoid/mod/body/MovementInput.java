package subvoid.mod.body;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import subvoid.mod.Subvoid;

/** What players do with their bodies, told to the server. */
public final class MovementInput {
    private static final StreamCodec<ByteBuf, Vec3> POINT = StreamCodec.composite(ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new);

    /** Lying down or getting up. The server sends it back if it does not agree. */
    public record Lie(boolean down) implements CustomPacketPayload {
        private static final Type<Lie> TYPE = new Type<>(Subvoid.id("lie"));

        @Override public Type<Lie> type() { return TYPE; }
    }

    /** The start of a climb onto a ledge. */
    public record Climb(Vec3 to, boolean low) implements CustomPacketPayload {
        private static final Type<Climb> TYPE = new Type<>(Subvoid.id("climb"));

        @Override public Type<Climb> type() { return TYPE; }
    }

    private MovementInput() {}

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playBidirectional(Lie.TYPE, StreamCodec.composite(ByteBufCodecs.BOOL, Lie::down, Lie::new), (input, context) -> {
            boolean lies = Movement.lie(context.player(), input.down);
            if (lies != input.down && context.player() instanceof ServerPlayer player) PacketDistributor.sendToPlayer(player, new Lie(lies));
        });
        registrar.playToServer(Climb.TYPE, StreamCodec.composite(POINT, Climb::to, ByteBufCodecs.BOOL, Climb::low, Climb::new), (input, context) -> Movement.climb((ServerPlayer) context.player(), input.to, input.low));
    }
}
