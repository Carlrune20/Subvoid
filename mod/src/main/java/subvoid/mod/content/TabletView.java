package subvoid.mod.content;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import subvoid.mod.Subvoid;

/** What the tablet in a player's hand shows, sent to that player. */
public record TabletView(CompoundTag screen) implements CustomPacketPayload {
    private static final Type<TabletView> TYPE = new Type<>(Subvoid.id("tablet_view"));
    private static final StreamCodec<ByteBuf, TabletView> CODEC = ByteBufCodecs.COMPOUND_TAG.map(TabletView::new, TabletView::screen);

    /** On a client, the last one that came. */
    public static ScreenView latest = ScreenView.OFF;

    public static void register(RegisterPayloadHandlersEvent event) { event.registrar("1").playToClient(TYPE, CODEC, (view, context) -> latest = ScreenView.read(view.screen)); }

    static void send(ServerPlayer player, ScreenView view) {
        CompoundTag tag = new CompoundTag();
        view.write(tag);
        PacketDistributor.sendToPlayer(player, new TabletView(tag));
    }

    @Override public Type<TabletView> type() { return TYPE; }
}
