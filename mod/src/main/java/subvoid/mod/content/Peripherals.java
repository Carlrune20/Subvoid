package subvoid.mod.content;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.mod.Convert;
import subvoid.mod.wiring.LevelNetwork;
import subvoid.sim.hardware.Build;
import subvoid.sim.hardware.Housing;
import subvoid.sim.hardware.Panels;

/** Computer cases, and the screens and keyboards that belong to them. */
public final class Peripherals {
    /** How often screens and keyboards look for their computer, and how long a computer remembers them. */
    private static final int LOOK_TICKS = 10, FORGET_TICKS = 25;
    /** How far a screen or keyboard can be from the computer it is wired to, in blocks. */
    private static final int REACH = 32;

    private Peripherals() {}

    /** A computer that needs a screen and a keyboard. */
    static final class Case extends ComputerMachine {
        private record Shown(int wide, int high, long at) {}

        private final Map<BlockPos, Shown> displays = new HashMap<>();
        private final Map<BlockPos, Long> keyboards = new HashMap<>();
        /** The largest display, which sets the size of the text. */
        private @Nullable BlockPos display;

        Case(BlockPos pos, BlockState state, Housing housing) { super(pos, state, housing); }

        @Override
        public Set<String> settingNames() {
            Set<String> names = new HashSet<>(super.settingNames());
            names.add("phosphor");
            return names;
        }

        @Override protected String kind() { return "computer"; }

        void show(BlockPos at, Panels.Display size) { displays.put(at, new Shown(size.wide(), size.high(), level.getGameTime())); }

        void type(BlockPos at) { keyboards.put(at, level.getGameTime()); }

        boolean hasKeyboard() { return !keyboards.isEmpty(); }

        @Nullable BlockPos display() { return display; }

        @Override
        protected void run(Outbox outbox) {
            long now = level.getGameTime();
            displays.values().removeIf(shown -> now - shown.at > FORGET_TICKS);
            keyboards.values().removeIf(at -> now - at > FORGET_TICKS);
            display = displays.entrySet().stream().max(Comparator.comparingInt((Map.Entry<BlockPos, Shown> e) -> e.getValue().wide * e.getValue().high).thenComparing(Map.Entry::getKey)).map(Map.Entry::getKey).orElse(null);
            Build build = rig.build();
            if (display != null && build.graphics() != null) {
                int[] size = build.resolution(displays.get(display).wide, displays.get(display).high);
                computer.resize(size[0], size[1]);
            }
            super.run(outbox);
        }

        /** Changes whenever its screens have to. */
        long version() { return lit() ? computer.version() : -1; }

        private boolean lit() { return computer.on() && rig.build().graphics() != null; }

        ScreenView current() {
            int color = switch (setting("phosphor")) {
                case "green" -> Terminal.Phosphor.GREEN.color;
                case "cyan" -> Terminal.Phosphor.CYAN.color;
                default -> Terminal.Phosphor.WHITE.color;
            };
            return lit() ? ScreenView.of(computer, color) : ScreenView.OFF;
        }
    }

    /** A screen or keyboard. It belongs to the computer it touches, or else to the nearest one on the wires. Those that touch each other share both. */
    abstract static class Peripheral extends MachineBlockEntity {
        private static final int MAX_TOUCHING = 200;
        private @Nullable Case computer;

        Peripheral(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public Set<String> settingNames() { return Set.of("computer"); }
        @Override protected @Nullable String state() { return null; }
        @Override public boolean usable() { return true; }
        @Override public void use() {}

        final @Nullable Case computer() { return computer == null || computer.isRemoved() ? null : computer; }

        /** The blocks it is made of. */
        abstract Collection<BlockPos> blocks();

        final void look() {
            String name = setting("computer");
            ServerLevel server = (ServerLevel) level;
            Set<BlockPos> seen = new HashSet<>(blocks());
            List<BlockPos> group = new ArrayList<>(seen);
            ArrayDeque<BlockPos> open = new ArrayDeque<>(seen);
            while (!open.isEmpty() && seen.size() < MAX_TOUCHING) {
                BlockPos at = open.poll();
                for (Direction side : Direction.values()) {
                    BlockPos next = at.relative(side);
                    if (!level.isLoaded(next) || !seen.add(next)) continue;
                    if (level.getBlockEntity(next) instanceof Case found && (name.isEmpty() || name.equals(found.address()))) {
                        computer = found;
                        return;
                    }
                    if (level.getBlockEntity(next) instanceof Peripheral) {
                        open.add(next);
                        group.add(next);
                    }
                }
            }
            var bus = LevelNetwork.of(server).bus;
            computer = group.stream().flatMap(at -> bus.connected(new PortKey(Convert.key(at), "data")).stream()).distinct().map(bus::machine)
                    .filter(m -> m instanceof Case found && (name.isEmpty() || name.equals(found.address())) && found.getBlockPos().closerThan(worldPosition, REACH))
                    .map(Case.class::cast).min(Comparator.comparingDouble((Case c) -> c.getBlockPos().distSqr(worldPosition)).thenComparing(Case::getBlockPos)).orElse(null);
        }

        @Override public String reading() { return computer() == null ? "no computer" : "belongs to " + computer().address(); }
    }

    public static final class Keyboard extends Peripheral implements ScreenView.Source {
        /** The display it types on, for clients. */
        private @Nullable BlockPos display;

        Keyboard(BlockPos pos, BlockState state) { super(pos, state); }

        @Override Collection<BlockPos> blocks() { return List.of(worldPosition); }

        @Override
        protected void run(Outbox outbox) {
            if (level.getGameTime() % LOOK_TICKS != 0) return;
            look();
            Case computer = computer();
            if (computer != null) computer.type(worldPosition);
            BlockPos now = computer == null ? null : computer.display();
            if (Objects.equals(now, display)) return;
            display = now;
            changed();
            sync();
        }

        @Override public ScreenView view() { return display != null && level.getBlockEntity(display) instanceof Panel panel ? panel.view() : ScreenView.OFF; }

        @Override protected void writeClient(CompoundTag tag) { if (display != null) tag.putLong("display", display.asLong()); }
        @Override protected void readClient(CompoundTag tag) { display = tag.contains("display") ? BlockPos.of(tag.getLong("display")) : null; }
    }

    public static final class PanelBlock extends MachineBlock.Facing {
        /** Sides where the next screen belongs to the same display, as seen from the front. */
        public static final BooleanProperty LEFT = BooleanProperty.create("left"), RIGHT = BooleanProperty.create("right"), UP = BooleanProperty.create("up"), DOWN = BooleanProperty.create("down");

        @SuppressWarnings("this-escape")
        public PanelBlock(Properties properties, Factory factory, AABB shape, Port... ports) {
            super(properties, factory, shape, ports);
            registerDefaultState(defaultBlockState().setValue(LEFT, false).setValue(RIGHT, false).setValue(UP, false).setValue(DOWN, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(LEFT, RIGHT, UP, DOWN);
        }
    }

    /** One screen. The top left one of each display does the work for all of it. */
    public static final class Panel extends Peripheral implements ScreenView.Source {
        private Panels.Display display = new Panels.Display(0, 0, 1, 1);
        private long sent = -1;
        private ScreenView view = ScreenView.OFF;

        Panel(BlockPos pos, BlockState state) { super(pos, state); }

        /** The way to the right for someone who looks at it. */
        private Direction right() { return getBlockState().getValue(MachineBlock.Facing.FACING).getCounterClockWise(); }

        private BlockPos at(int x, int y) { return worldPosition.relative(right(), x).above(y); }

        @Override
        Collection<BlockPos> blocks() {
            Set<BlockPos> blocks = new HashSet<>();
            for (int x = 0; x < display.wide(); x++) for (int y = 0; y < display.high(); y++) blocks.add(at(display.x() + x, display.y() - y));
            return blocks;
        }

        /** The screen that works for the whole display. */
        private @Nullable Panel main() { return level.getBlockEntity(at(display.x(), display.y())) instanceof Panel panel ? panel : null; }

        /** The computer that a player at this screen types into, or null if it has no keyboard. */
        @Nullable Case typist() {
            Panel main = main();
            Case computer = main == null ? null : main.computer();
            return computer != null && computer.hasKeyboard() ? computer : null;
        }

        @Override
        protected void run(Outbox outbox) {
            long now = level.getGameTime();
            if (now % LOOK_TICKS == 0) join();
            Panel main = main();
            if (main == this) {
                if (now % LOOK_TICKS == 0) {
                    look();
                    if (computer() != null) computer().show(worldPosition, display);
                }
                long version = computer() == null ? -1 : computer().version();
                if (version != sent && now % Terminal.SYNC_TICKS == 0) {
                    sent = version;
                    view = version < 0 ? ScreenView.OFF : computer().current();
                    sync();
                }
            } else if (view.on()) {
                view = ScreenView.OFF;
                sent = -1;
                sync();
            }
            active(main != null && main.view.on());
        }

        /** Finds the screens around it that make up one display. */
        private void join() {
            BlockState mine = getBlockState();
            Panels.Display found = Panels.around(spot -> {
                BlockPos at = at(spot.x(), spot.y());
                if (!level.isLoaded(at)) return false;
                BlockState other = level.getBlockState(at);
                return other.is(mine.getBlock()) && other.getValue(MachineBlock.Facing.FACING) == mine.getValue(MachineBlock.Facing.FACING);
            });
            if (!found.equals(display)) {
                display = found;
                sync();
            }
            BlockState joined = mine.setValue(PanelBlock.LEFT, found.x() < 0).setValue(PanelBlock.RIGHT, found.x() + found.wide() > 1)
                    .setValue(PanelBlock.UP, found.y() > 0).setValue(PanelBlock.DOWN, found.y() - found.high() < -1);
            if (joined != mine) level.setBlock(worldPosition, joined, Block.UPDATE_CLIENTS);
        }

        @Override
        public ScreenView view() {
            Panel main = main();
            return main == null ? ScreenView.OFF : main.view;
        }

        /** Its own part of the display, where 0, 0 is this screen. */
        public Panels.Display display() { return display; }

        @Override
        protected void writeClient(CompoundTag tag) {
            tag.putIntArray("display", new int[] {display.x(), display.y(), display.wide(), display.high()});
            view.write(tag);
        }

        @Override
        protected void readClient(CompoundTag tag) {
            int[] d = tag.getIntArray("display");
            if (d.length == 4) display = new Panels.Display(d[0], d[1], d[2], d[3]);
            view = ScreenView.read(tag);
        }

        @Override
        public String reading() {
            Panel main = main();
            return main == null || main.computer() == null ? "no computer" : display.wide() + " by " + display.high() + ", " + (main.view.on() ? main.view.columns() + " by " + main.view.rows() + " letters" : "off");
        }
    }
}
