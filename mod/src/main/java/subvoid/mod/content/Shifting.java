package subvoid.mod.content;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Frame;
import subvoid.api.Join;
import subvoid.api.Port;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;
import subvoid.mod.arms.MeleeItem;
import subvoid.sim.BusNetwork;

/** Machines in a shaft that people and computers work while it turns. */
final class Shifting {
    /** Close enough to an angle, in degrees. */
    private static final double CLOSE = 1e-3;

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

        @Override public List<Join> joins() { return active() && slipping == 0 ? List.of(Join.loose("back", "front", 1)) : List.of(); }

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

    /** What a gearshift does with its front shaft. */
    enum Position implements StringRepresentable {
        FORWARD("f", 1), NEUTRAL("n", 0), REVERSE("r", -1);

        private final String mark;
        private final int way;

        Position(String mark, int way) {
            this.mark = mark;
            this.way = way;
        }

        @Override public String getSerializedName() { return mark; }
    }

    static final class GearshiftBlock extends MachineBlock.Facing {
        static final EnumProperty<Position> POSITION = EnumProperty.create("position", Position.class);

        GearshiftBlock(Properties properties, Factory factory, AABB shape, Port... ports) {
            super(properties, factory, shape, ports);
            registerDefaultState(defaultBlockState().setValue(POSITION, Position.FORWARD));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(POSITION);
        }
    }

    /**
     * Reverses its front shaft while it is activated, at the same speed. It can also turn the shaft by an angle and then stop, which is how to
     * open and close something on a bearing.
     */
    static final class Gearshift extends Machines.Turning {
        private static final String TURN = "turn";
        /** What a wrench chooses from, in degrees. 0 is to go on and on. */
        private static final List<Integer> ANGLES = List.of(0, 90, 180, 360, 720, 1440);

        private boolean activated;
        /** The last order to the whole network. A switch repeats its own every second. */
        private String heard = "";
        /** How far it has turned the shaft forward and how far it should, in degrees. No goal if it goes on and on. */
        private double turned;
        private @Nullable Double goal;
        /** How fast its back shaft turns, and how much of that goes to the front. It slows down for the last tick, to stop right at its goal. */
        private double rpm, part = 1;

        Gearshift(BlockPos pos, BlockState state) { super(pos, state); }

        private Position position() { return getBlockState().getValue(GearshiftBlock.POSITION); }

        @Override public Set<String> settingNames() { return Set.of(NAME, TURN); }
        @Override public List<Join> joins() { return position() == Position.NEUTRAL ? List.of() : List.of(Join.loose("back", "front", position().way * part)); }

        @Override
        public void rotated(String port, RotationResult result) {
            if (port.equals("back")) {
                rpm = Math.abs(result.rpm());
                return;
            }
            turning(result);
            if (goal == null) return;
            turned += Math.abs(result.rpm()) * BusNetwork.DEGREES * position().way;
            changed();
            aim();
        }

        @Override
        protected void run(Outbox outbox) {
            // One that turns by an angle waits for an order.
            if (goal == null && setting(TURN, 0) != 0) shift(Position.NEUTRAL, 1);
        }

        @Override public boolean usable() { return true; }

        @Override
        public void use(Player player) {
            activate(!activated);
            player.displayClientMessage(Component.translatable(activated ? "subvoid.gearshift.r" : "subvoid.gearshift.f"), true);
        }

        @Override public boolean accepts(ItemStack stack) { return MeleeItem.wrench(stack); }

        /** A wrench sets how far it turns. */
        @Override
        public void insert(Player player, ItemStack stack) {
            int next = ANGLES.get((ANGLES.indexOf(setting(TURN, 0)) + 1) % ANGLES.size());
            configure(TURN, next == 0 ? "" : String.valueOf(next));
            turned = 0;
            activate(false);
            player.displayClientMessage(next == 0 ? Component.translatable("subvoid.gearshift.on") : Component.translatable("subvoid.gearshift.turn", next), true);
        }

        @Override
        public void receive(String port, Frame frame) {
            if (!frame.topic().equals(Frame.SET)) return;
            String order = frame.body().strip().toLowerCase(Locale.ROOT);
            if (order.startsWith(TURN + " ")) {
                try {
                    double angle = Double.parseDouble(order.substring(TURN.length()));
                    if (Double.isFinite(angle)) turn((goal == null ? turned : goal) + angle);
                } catch (NumberFormatException e) {
                    // Not for a gearshift.
                }
                return;
            }
            if (frame.to().equals(Frame.EVERYONE)) {
                if (order.equals(heard)) return;
                heard = order;
            }
            activate(Machines.isOn(frame));
        }

        private void activate(boolean on) {
            activated = on;
            changed();
            int angle = setting(TURN, 0);
            if (angle != 0) {
                turn(on ? -angle : 0);
                return;
            }
            goal = null;
            shift(on ? Position.REVERSE : Position.FORWARD, 1);
        }

        private void turn(double to) {
            goal = to;
            changed();
            aim();
        }

        private void aim() {
            double left = goal - turned, step = rpm * BusNetwork.DEGREES;
            if (Math.abs(left) < CLOSE) {
                goal = null;
                shift(Position.NEUTRAL, 1);
            } else shift(left > 0 ? Position.FORWARD : Position.REVERSE, step == 0 ? 1 : Math.min(1, Math.abs(left) / step));
        }

        private void shift(Position position, double part) {
            boolean lever = position != position();
            if (!lever && part == this.part) return;
            this.part = part;
            if (lever) {
                level.setBlock(worldPosition, getBlockState().setValue(GearshiftBlock.POSITION, position), Block.UPDATE_CLIENTS);
                level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.4f, 0.5f + 0.1f * position.ordinal());
            }
            rejoin();
        }

        @Override protected String state() { return activated ? "1" : "0"; }

        @Override
        public String reading() {
            return switch (position()) {
                case FORWARD -> "forward, ";
                case NEUTRAL -> "waiting, ";
                case REVERSE -> "reversed, ";
            } + super.reading();
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putBoolean("activated", activated);
            tag.putString("heard", heard);
            tag.putDouble("turned", turned);
            if (goal != null) tag.putDouble("goal", goal);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            activated = tag.contains("activated") ? tag.getBoolean("activated") : position() == Position.REVERSE;
            heard = tag.getString("heard");
            turned = tag.getDouble("turned");
            goal = tag.contains("goal") ? tag.getDouble("goal") : null;
        }
    }
}
