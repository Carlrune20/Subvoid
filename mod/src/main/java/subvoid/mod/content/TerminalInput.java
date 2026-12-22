package subvoid.mod.content;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import subvoid.mod.Subvoid;
import subvoid.sim.shell.Computer;

/** What a player does at a terminal, sent to the server. */
public record TerminalInput(BlockPos pos, Terminal.Action action, String text) implements CustomPacketPayload {
    private static final Type<TerminalInput> TYPE = new Type<>(Subvoid.id("terminal_input"));
    private static final StreamCodec<ByteBuf, TerminalInput> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, TerminalInput::pos,
            ByteBufCodecs.idMapper(i -> Terminal.Action.values()[Math.floorMod(i, Terminal.Action.values().length)], Terminal.Action::ordinal), TerminalInput::action,
            ByteBufCodecs.stringUtf8(Computer.MAX_EDIT), TerminalInput::text, TerminalInput::new);
    /** How much farther than usual a player may stand while typing. */
    private static final double SLACK = 4;

    public static void register(RegisterPayloadHandlersEvent event) { event.registrar("1").playToServer(TYPE, CODEC, TerminalInput::handle); }

    private static void handle(TerminalInput input, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        if (player.isSpectator() || !player.canInteractWithBlock(input.pos, SLACK)) return;
        if (player.level().getBlockEntity(input.pos) instanceof Terminal terminal) terminal.act(input.action, input.text);
    }

    @Override public Type<TerminalInput> type() { return TYPE; }
}
