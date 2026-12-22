package subvoid.mod.content;

import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Port;
import subvoid.sim.shell.Computer;

/** A computer with a screen and a keyboard. */
public final class Terminal extends ComputerMachine {
    /** Phosphor color, which shows who runs the place. */
    public enum Phosphor implements StringRepresentable {
        /** Nobody in particular, or long abandoned. */
        WHITE(0xD8DCD6),
        /** The military. */
        GREEN(0x4BE36B),
        /** The Usurpation. */
        CYAN(0x57E0E8);

        public final int color;

        Phosphor(int color) { this.color = color; }

        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    public static final class TerminalBlock extends MachineBlock.Facing {
        public static final EnumProperty<Phosphor> PHOSPHOR = EnumProperty.create("phosphor", Phosphor.class);

        public TerminalBlock(Properties properties, Factory factory, AABB shape, Port... ports) {
            super(properties, factory, shape, ports);
            registerDefaultState(defaultBlockState().setValue(PHOSPHOR, Phosphor.WHITE));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(PHOSPHOR);
        }
    }

    /** What a player does at the keyboard. */
    public enum Action { TYPE, INTERRUPT, SAVE, CLOSE_EDITOR }

    /** @param prompt what stands before the line being typed, or null while the terminal is busy */
    public record View(List<String> lines, @Nullable String prompt, Computer.@Nullable Edit edit) {
        static final View OFF = new View(List.of(), null, null);
    }

    /** Clients hear about changes at most this often, in ticks. */
    private static final int SYNC_TICKS = 2;
    private static final int STEPS_PER_TICK = 100;
    private long sent = -1;
    /** On a client, what the screen shows. */
    private View view = View.OFF;

    Terminal(BlockPos pos, BlockState state) { super(pos, state, 40_000, STEPS_PER_TICK); }

    @Override public boolean usable() { return true; }

    @Override
    public void use(Player player) { if (player.isSecondaryUseActive()) eject(player); }

    public void act(Action action, String text) {
        switch (action) {
            case TYPE -> computer.type(text);
            case INTERRUPT -> computer.interrupt();
            case SAVE -> computer.save(text);
            case CLOSE_EDITOR -> computer.closeEditor();
        }
    }

    @Override
    protected void run(Outbox outbox) {
        super.run(outbox);
        if (sent == computer.version() || level.getGameTime() % SYNC_TICKS != 0) return;
        sent = computer.version();
        sync();
    }

    public View view() { return view; }

    public Phosphor phosphor() { return getBlockState().getValue(TerminalBlock.PHOSPHOR); }

    /** What it shows, as the server has it. */
    public View current() { return new View(computer.screen(), computer.prompt(), computer.edit()); }

    @Override
    protected void writeClient(CompoundTag tag) {
        View now = current();
        tag.putString("lines", String.join("\n", now.lines));
        if (now.prompt != null) tag.putString("prompt", now.prompt);
        if (now.edit == null) return;
        tag.putString("path", now.edit.path());
        tag.putString("text", now.edit.text());
    }

    @Override
    protected void readClient(CompoundTag tag) {
        String lines = tag.getString("lines");
        view = new View(lines.isEmpty() ? List.of() : List.of(lines.split("\n", -1)), tag.contains("prompt") ? tag.getString("prompt") : null,
                tag.contains("path") ? new Computer.Edit(tag.getString("path"), tag.getString("text")) : null);
    }
}
