package subvoid.mod.content;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import subvoid.api.Frame;
import subvoid.api.Join;
import subvoid.api.Port;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;

/** Machines in a shaft that people and computers work while it turns. */
final class Shifting {
    private Shifting() {}

    /** Has a lever that is on or off. */
    private abstract static class Lever extends Machines.Turning {
        Lever(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public final boolean usable() { return true; }
        @Override public final void use() { pull(!active()); }
        @Override public final void receive(String port, Frame frame) { if (frame.topic().equals(Frame.SET)) pull(Machines.isOn(frame)); }

        private void pull(boolean on) {
            if (on == active()) return;
            active(on);
            click(on ? 0.6f : 0.5f);
            pulled();
        }

        final void click(float pitch) { level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.4f, pitch); }

        void pulled() {}
    }

    /** Joins two shafts while its lever is on. It slips when what it drives is too heavy, so the motor keeps turning. */
    static final class Clutch extends Lever {
        /** How long it slips before it tries again. */
        private static final int SLIP_TICKS = 40;
        private final Map<String, RotationResult> sides = new HashMap<>();
        private int slipping;

        Clutch(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public List<Join> joins() { return active() && slipping == 0 ? List.of(Join.direct("back", "front")) : List.of(); }

        @Override
        void pulled() {
            slipping = 0;
            rejoin();
        }

        @Override
        public void rotated(String port, RotationResult result) {
            sides.put(port, result);
            turning(sides.values().stream().filter(side -> side.rpm() != 0).findFirst().orElse(result));
        }

        @Override
        protected void run(Outbox outbox) {
            if (!active()) return;
            boolean stuck = sides.values().stream().anyMatch(side -> side.state() == RotationResult.State.STALLED || side.state() == RotationResult.State.JAMMED);
            if (slipping == 0) {
                if (!stuck) return;
                slipping = SLIP_TICKS;
                level.playSound(null, worldPosition, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.3f, 0.5f);
                rejoin();
            } else if (slipping > 1 || !stuck) {
                // While one side is stuck by itself, there is no point in trying.
                if (--slipping == 0) rejoin();
            }
        }

        @Override protected String state() { return slipping > 0 ? "slipping" : super.state(); }
        @Override public String reading() { return (slipping > 0 ? "slipping" : active() ? "engaged" : "open") + ", " + super.reading(); }
    }

    /** Holds a shaft still while its lever is on. */
    static final class Brake extends Lever {
        /** More than a few motors can turn. */
        private static final double GRIP = 100;

        Brake(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public List<Join> joins() { return List.of(Join.direct("back", "front")); }
        @Override public RotationSpec rotation(String port) { return active() && port.equals("back") ? new RotationSpec(0, 0, GRIP) : RotationSpec.NONE; }
        @Override public void rotated(String port, RotationResult result) { if (port.equals("front")) turning(result); }
        @Override public String reading() { return (active() ? "holding" : "released") + ", " + super.reading(); }
    }

    /** What a gearshift is in. */
    enum Position implements StringRepresentable {
        REVERSE("r", -0.5), NEUTRAL("n", 0), FIRST("1", 0.5), SECOND("2", 1), THIRD("3", 2);

        private final String mark;
        private final double ratio;

        Position(String mark, double ratio) {
            this.mark = mark;
            this.ratio = ratio;
        }

        @Override public String getSerializedName() { return mark; }

        /** What a computer calls it: -1 is reverse and 0 is neutral. */
        private String number() { return String.valueOf(ordinal() - 1); }

        /** Null if there is no such position. */
        private static Position of(String text) {
            for (Position position : values()) if (text.equals(position.number()) || text.toLowerCase(Locale.ROOT).equals(position.mark)) return position;
            return null;
        }
    }

    static final class GearshiftBlock extends MachineBlock.Facing {
        static final EnumProperty<Position> POSITION = EnumProperty.create("position", Position.class);

        GearshiftBlock(Properties properties, Factory factory, AABB shape, Port... ports) {
            super(properties, factory, shape, ports);
            registerDefaultState(defaultBlockState().setValue(POSITION, Position.NEUTRAL));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(POSITION);
        }
    }

    /** Turns its front shaft at one of three speeds, backward, or not at all. */
    static final class Gearshift extends Machines.Turning {
        Gearshift(BlockPos pos, BlockState state) { super(pos, state); }

        private Position position() { return getBlockState().getValue(GearshiftBlock.POSITION); }

        @Override public List<Join> joins() { return position().ratio == 0 ? List.of() : List.of(Join.gear("back", "front", position().ratio)); }
        @Override public void rotated(String port, RotationResult result) { if (port.equals("front")) turning(result); }
        @Override public boolean usable() { return true; }

        /** Shifts up, or down for someone who sneaks. */
        @Override
        public void use(Player player) {
            shift(Position.values()[Math.clamp(position().ordinal() + (player.isSecondaryUseActive() ? -1 : 1), 0, Position.values().length - 1)]);
            player.displayClientMessage(Component.translatable("subvoid.gearshift." + position().mark), true);
        }

        @Override
        public void receive(String port, Frame frame) {
            Position position = frame.topic().equals(Frame.SET) ? Position.of(frame.body().strip()) : null;
            if (position != null) shift(position);
        }

        private void shift(Position position) {
            if (position == position()) return;
            level.setBlock(worldPosition, getBlockState().setValue(GearshiftBlock.POSITION, position), Block.UPDATE_CLIENTS);
            level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.4f, 0.5f + 0.1f * position.ordinal());
            rejoin();
        }

        @Override protected String state() { return position().number(); }
        @Override public String reading() { return "in " + position().name().toLowerCase(Locale.ROOT) + ", " + super.reading(); }
    }
}
