package subvoid.mod.content;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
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
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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
import subvoid.sim.shell.Monitors;
import subvoid.sim.shell.Seat;

/** Computer cases, and the screens and keyboards that belong to them. */
public final class Peripherals {
    /** How often screens and keyboards look for their computer, and how long a computer remembers keyboards. */
    private static final int LOOK_TICKS = 10, FORGET_TICKS = 25;
    /** How far a screen or keyboard can be from the computer it is wired to, in blocks. */
    private static final int REACH = 32;

    private Peripherals() {}

    /** A computer that needs a screen and a keyboard. */
    static final class Case extends ComputerMachine {
        private static final String LETTERS = "letters";
        /** Letters across or down a screen, however large they are. */
        private static final int FEWEST = 4;
        private final Monitors<BlockPos> monitors = new Monitors<>(computer);
        private final Map<BlockPos, Long> keyboards = new HashMap<>();
        /** Which session each display showed when it was last checked. */
        private Map<BlockPos, Integer> saved = Map.of();

        Case(BlockPos pos, BlockState state, Housing housing) { super(pos, state, housing); }

        @Override
        public Set<String> settingNames() {
            Set<String> names = new HashSet<>(super.settingNames());
            names.add("phosphor");
            names.add(LETTERS);
            return names;
        }

        @Override protected String kind() { return "computer"; }

        /** How many times as large as usual its letters are, for screens that people read from far away. */
        private int larger() { return setting(LETTERS).matches("[1-9]") ? Integer.parseInt(setting(LETTERS)) : 1; }

        void show(BlockPos at, Collection<BlockPos> screens, Panels.Display size) { monitors.report(at, screens, size.wide(), size.high(), level.getGameTime()); }

        void type(BlockPos at) { keyboards.put(at, level.getGameTime()); }

        boolean hasKeyboard() { return !keyboards.isEmpty(); }

        /** The display closest to a keyboard. */
        @Nullable BlockPos display(BlockPos keyboard) { return monitors.nearest(keyboard::distSqr); }

        /** What the display that starts here shows. */
        Seat seat(@Nullable BlockPos display) {
            Seat seat = display == null ? null : monitors.at(display);
            return seat == null ? computer : seat;
        }

        @Override
        protected void run(Outbox outbox) {
            long now = level.getGameTime();
            keyboards.values().removeIf(at -> now - at > FORGET_TICKS);
            // Half way between two looks, all displays have said that they are there.
            if (now % LOOK_TICKS == LOOK_TICKS / 2) {
                monitors.settle(now, level::isLoaded);
                Map<BlockPos, Integer> sessions = monitors.saved();
                if (!sessions.equals(saved)) changed();
                saved = sessions;
            }
            Build build = rig.build();
            if (build.graphics() != null) monitors.fit((wide, high) -> Arrays.stream(build.resolution(wide, high)).map(letters -> Math.max(FEWEST, letters / larger())).toArray());
            super.run(outbox);
        }

        /** Changes whenever this display has to. */
        long version(BlockPos display) { return lit() ? seat(display).version() : -1; }

        private boolean lit() { return computer.on() && rig.build().graphics() != null; }

        ScreenView current(BlockPos display) {
            int color = switch (setting("phosphor")) {
                case "green" -> Terminal.Phosphor.GREEN.color;
                case "cyan" -> Terminal.Phosphor.CYAN.color;
                default -> Terminal.Phosphor.WHITE.color;
            };
            return lit() ? ScreenView.of(seat(display), color) : ScreenView.OFF;
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            ListTag list = new ListTag();
            monitors.saved().forEach((display, tty) -> {
                CompoundTag monitor = new CompoundTag();
                // Counted from the computer, so that it stays right where a site puts a copy.
                monitor.putLong("at", display.subtract(worldPosition).asLong());
                monitor.putInt("tty", tty);
                list.add(monitor);
            });
            if (!list.isEmpty()) tag.put("monitors", list);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            saved = new HashMap<>();
            for (Tag entry : tag.getList("monitors", Tag.TAG_COMPOUND)) if (entry instanceof CompoundTag monitor) saved.put(worldPosition.offset(BlockPos.of(monitor.getLong("at"))), Math.max(1, monitor.getInt("tty")));
            monitors.load(saved);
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
            BlockPos now = computer == null ? null : computer.display(worldPosition);
            if (Objects.equals(now, display)) return;
            display = now;
            changed();
            sync();
        }

        /** What a player at this keyboard types into, or null if it has no computer. */
        public @Nullable Seat seat() { return computer() == null ? null : computer().seat(display); }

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
            builder.add(LEFT, RIGHT, UP, DOWN, Glass.STATE);
        }
    }

    /** One screen. The top left one of each display does the work for all of it, even when its own glass is broken. */
    public static final class Panel extends Peripheral implements ScreenView.Source {
        private Panels.Display display = new Panels.Display(0, 0, 1, 1);
        private long sent = -1;
        private ScreenView view = ScreenView.OFF;

        private final Glass glass;
        /** Whether all screens of its display are broken. The computer then does without the display. */
        private boolean dead;

        /** @param strength the damage that breaks it @param tier the least power of a bullet that does anything to it */
        Panel(BlockPos pos, BlockState state, double strength, int tier) {
            super(pos, state);
            glass = new Glass(this, strength, tier, face -> true);
        }

        @Override Glass glass() { return glass; }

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

        /** What a player at this screen types into, or null if its computer has no keyboard. */
        public @Nullable Seat typist() {
            Panel main = main();
            Case computer = main == null ? null : main.computer();
            return computer != null && computer.hasKeyboard() ? computer.seat(main.worldPosition) : null;
        }

        @Override
        protected void run(Outbox outbox) {
            long now = level.getGameTime();
            if (now % LOOK_TICKS == 0) join();
            Panel main = main();
            if (main == this) {
                if (now % LOOK_TICKS == 0) {
                    look();
                    dead = blocks().stream().allMatch(at -> level.getBlockEntity(at) instanceof Panel panel && panel.shattered());
                    if (computer() != null && !dead) computer().show(worldPosition, blocks(), display);
                }
                long version = computer() == null || dead ? -1 : computer().version(worldPosition);
                if (version != sent && now % Terminal.SYNC_TICKS == 0) {
                    sent = version;
                    view = version < 0 ? ScreenView.OFF : computer().current(worldPosition);
                    sync();
                }
            } else if (view.on()) {
                view = ScreenView.OFF;
                sent = -1;
                sync();
            }
            active(main != null && main.view.on() && !shattered());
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
            if (shattered()) return "broken";
            Panel main = main();
            return main == null || main.computer() == null ? "no computer" : display.wide() + " by " + display.high() + ", " + (main.view.on() ? main.view.columns() + " by " + main.view.rows() + " letters, tty" + main.computer().seat(main.worldPosition).tty() : "off");
        }
    }
}
