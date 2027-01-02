package subvoid.mod.content;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import subvoid.api.Port;
import subvoid.sim.hardware.Housing;
import subvoid.sim.hardware.Part;
import subvoid.sim.shell.Ink;

/** A computer with a screen and a keyboard, all in one. */
public final class Terminal extends AllInOne {
    /** Phosphor color, which shows who runs the place. */
    public enum Phosphor implements StringRepresentable {
        /** Nobody in particular, or long abandoned. */
        WHITE(Ink.WHITE),
        /** The military. */
        GREEN(Ink.GREEN),
        /** The Usurpation. */
        CYAN(Ink.CYAN);

        public final int color;

        Phosphor(Ink ink) { color = ink.rgb; }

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
            builder.add(PHOSPHOR, Glass.STATE);
        }
    }

    private final Glass glass = new Glass(this, Glass.THIN, 0, face -> face == getBlockState().getValue(MachineBlock.Facing.FACING));

    Terminal(BlockPos pos, BlockState state) { super(pos, state, Housing.TERMINAL, Part.BASIC_PROCESSOR, Part.BASIC_MEMORY); }

    /** The computer behind it keeps running when it breaks. */
    @Override Glass glass() { return glass; }

    /** A click opens the screen, on the client. */
    @Override public void use(Player player) { if (player.isSecondaryUseActive()) super.use(player); }

    @Override int color() { return getBlockState().getValue(TerminalBlock.PHOSPHOR).color; }

    @Override boolean visible() { return !shattered(); }
}
