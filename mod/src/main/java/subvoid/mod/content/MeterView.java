package subvoid.mod.content;

import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import subvoid.mod.Subvoid;

/** What the meter in a player's hand says about what they look at, sent to that player. */
public record MeterView(List<String> lines) implements CustomPacketPayload {
    private static final Type<MeterView> TYPE = new Type<>(Subvoid.id("meter_view"));
    private static final StreamCodec<ByteBuf, MeterView> CODEC = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).map(MeterView::new, MeterView::lines);

    /** On a client, the last one that came. */
    public static List<String> latest = List.of();

    public static void register(RegisterPayloadHandlersEvent event) { event.registrar("1").playToClient(TYPE, CODEC, (view, context) -> latest = view.lines); }

    @Override public Type<MeterView> type() { return TYPE; }
}
