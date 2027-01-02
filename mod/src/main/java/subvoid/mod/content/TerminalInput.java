package subvoid.mod.content;

import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import subvoid.mod.Subvoid;
import subvoid.sim.shell.Computer;
import subvoid.sim.shell.Seat;

/**
 * What a player types into a computer, sent to the server.
 *
 * @param pos where the computer is, or nothing for the tablet in their hand
 */
public record TerminalInput(Optional<BlockPos> pos, ComputerMachine.Action action, String text) implements CustomPacketPayload {
    private static final Type<TerminalInput> TYPE = new Type<>(Subvoid.id("terminal_input"));
    private static final StreamCodec<ByteBuf, TerminalInput> CODEC = StreamCodec.composite(ByteBufCodecs.optional(BlockPos.STREAM_CODEC), TerminalInput::pos,
            ByteBufCodecs.idMapper(i -> ComputerMachine.Action.values()[Math.floorMod(i, ComputerMachine.Action.values().length)], ComputerMachine.Action::ordinal), TerminalInput::action,
            ByteBufCodecs.stringUtf8(Computer.MAX_EDIT), TerminalInput::text, TerminalInput::new);
    /** How much farther than usual a player may stand while typing. */
    private static final double SLACK = 4;

    public static void register(RegisterPayloadHandlersEvent event) { event.registrar("1").playToServer(TYPE, CODEC, TerminalInput::handle); }

    private static void handle(TerminalInput input, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        if (player.isSpectator()) return;
        if (input.pos.isEmpty()) {
            Tablet tablet = Tablet.openFor(player);
            if (tablet != null) tablet.act(input.action, input.text);
            return;
        }
        BlockPos pos = input.pos.get();
        if (!player.canInteractWithBlock(pos, SLACK)) return;
        if (player.level().getBlockEntity(pos) instanceof MachineBlockEntity machine && machine.shattered()) return;
        Seat seat = switch (player.level().getBlockEntity(pos)) {
            case Terminal terminal -> terminal.computer;
            case Laptop laptop when laptop.open() -> laptop.computer;
            case Peripherals.Keyboard keyboard -> keyboard.seat();
            case Peripherals.Panel panel -> panel.typist();
            case null, default -> null;
        };
        if (seat != null) ComputerMachine.act(seat, input.action, input.text);
        else player.displayClientMessage(Component.translatable("subvoid.computer.no_keyboard"), true);
    }

    @Override public Type<TerminalInput> type() { return TYPE; }
}
