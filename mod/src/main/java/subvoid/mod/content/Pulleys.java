package subvoid.mod.content;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Frame;
import subvoid.api.Join;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Welds;

/** Machines that raise and lower whatever is welded together below them, by a rope on a drum. Shafts turn the drum from either end. */
public final class Pulleys {
    static final int MAX_DEPTH = 64;

    private Pulleys() {}

    /** Knows its load and the rope to it. Its kinds decide where the load goes. */
    public abstract static class Pulley extends Machines.Turning implements Moving.Mover {
        private static final int LOOK_TICKS = 10;
        private static final double BLOCKS_PER_TURN = 1, LOAD_EMPTY = 2, LOAD_PER_BLOCK = 0.15, LOAD_PER_RIDER = 4, LOAD_RESTING = 0.5;
        private static final int NOTHING = Integer.MIN_VALUE;
        /** How fast a load goes to the nearest place where it can stand, after its shaft stops. */
        static final double SETTLE = 0.05;

        private @Nullable Integer target;
        private @Nullable Moving moving;
        /** Which way its shaft moves it: 1 is up, -1 is down, and 0 if it does not. */
        private int way;
        /** Heights of the lowest block of the load and of the block on the rope, when last seen. */
        private int height = NOTHING, hook = NOTHING;
        private String trouble = "";
        private boolean settled;

        Pulley(BlockPos pos, BlockState state) { super(pos, state); }

        /** Which way its drum lifts: 1 is up, -1 is down, and 0 if it does not. It lifts if it turns clockwise for someone at its right end. */
        final int lifts() { return (int) Math.signum(Machines.clockwise(turning(), getBlockState().getValue(MachineBlock.Facing.FACING).getClockWise())); }

        /** The way it should go now. */
        int pulls() { return lifts(); }

        /** Whether it takes a rest before it goes on the same way. */
        boolean rests() { return false; }

        /** Where to stop on the way from a height to the end. */
        int stop(double at, int way, int end) { return end; }

        final void go(int y) {
            // Calls wait while someone moves it by hand.
            if (way != 0 || y >= worldPosition.getY()) return;
            target = y;
            changed();
        }

        /** Goes the way it is pulled. When that stops, so does the load. */
        private void follow() {
            if (turning().state() == RotationResult.State.STALLED) return;
            int to = pulls();
            if (to == way && (to == 0 || target != null || rests() || level.getGameTime() % LOOK_TICKS != 0)) return;
            way = to;
            Integer next = to == 0 ? null : next(to);
            if (Objects.equals(next, target)) return;
            target = next;
            changed();
        }

        /** Where it goes from here, or null if there is no room. */
        private @Nullable Integer next(int way) {
            Welded load = moving == null ? look() : null;
            if (moving == null && height == NOTHING) return null;
            double at = moving == null ? height : moving.along();
            int most = way > 0 ? worldPosition.getY() - 1 : Math.max(level.getMinBuildHeight(), worldPosition.getY() - MAX_DEPTH + 1);
            int to = stop(at, way, Moving.reach(this, moving, Direction.Axis.Y, load, height, way, most));
            return to == at ? null : Integer.valueOf(to);
        }

        /** Where the lowest block of the load should be, or null if it may stay. */
        @Override
        public @Nullable Integer goal() { return target; }

        @Override
        protected void run(Outbox outbox) {
            if (!settled && !(settled = Moving.settled(this))) return;
            if (moving != null && moving.isRemoved()) moving = null;
            follow();
            if (moving != null) return;
            if (level.getGameTime() % LOOK_TICKS != 0 && (target == null || target == height)) return;
            Welded load = look();
            if (target == null || height == NOTHING) return;
            if (height == target) {
                target = null;
                return;
            }
            if (speed() == 0 || !trouble.isEmpty()) return;
            moving = Moving.start(this, Direction.Axis.Y, load, height, hook - height);
        }

        /** Whether something holds its load still between two blocks. */
        boolean hanging() { return false; }

        /** What it says about floors. */
        String floors() { return ""; }

        final boolean moving() { return moving != null; }
        final int height() { return height; }

        final boolean hangsOn() { return height != NOTHING; }

        /** Layers from the lowest block to the one on the rope. */
        final int rope() { return height == NOTHING ? 0 : moving == null ? hook - height : moving.hook(); }

        /** Where the lowest block of its load is, also between two blocks. */
        final double at() { return moving == null ? height : moving.along(); }

        /** Finds the load below, and what keeps it from moving. */
        private Welded look() {
            BlockPos.MutableBlockPos at = worldPosition.mutable().move(0, -1, 0);
            int lowest = Math.max(level.getMinBuildHeight(), worldPosition.getY() - MAX_DEPTH);
            while (at.getY() > lowest && (level.getBlockState(at).isAir() || level.getBlockState(at).getBlock() instanceof LiquidBlock)) at.move(0, -1, 0);
            Welded load = Welds.welded(level, at);
            List<BlockPos> blocks = load.blocks().stream().map(Convert::pos).toList();
            trouble = Moving.fault((ServerLevel) level, load, worldPosition);
            int low = blocks.stream().mapToInt(BlockPos::getY).min().orElse(NOTHING), rope = blocks.isEmpty() ? NOTHING : at.getY();
            if (low == height && rope == hook) return load;
            height = low;
            hook = rope;
            sync();
            return load;
        }

        @Override
        public double speed() { return turning().rpm() == 0 && target == null ? SETTLE : Math.abs(turning().rpm()) * BLOCKS_PER_TURN / 1200; }

        @Override public void adopt(Moving found) { if (moving == null) moving = found; }
        @Override public void trouble(String what) { trouble = what; }

        @Override
        public void arrived(int at) {
            if (target != null && target == at) target = null;
            moving = null;
            look();
            changed();
        }

        @Override
        public RotationSpec rotation(String port) {
            if (!port.equals("left")) return RotationSpec.NONE;
            if (moving == null || hanging()) return new RotationSpec(0, 0, LOAD_RESTING);
            return new RotationSpec(0, 0, LOAD_EMPTY + LOAD_PER_BLOCK * moving.size() + LOAD_PER_RIDER * moving.riders().keySet().stream().filter(LivingEntity.class::isInstance).count());
        }

        @Override public List<Join> joins() { return List.of(Join.direct("left", "right")); }
        @Override public void rotated(String port, RotationResult result) { if (port.equals("left")) turning(result); }

        /** Height where the rope ends, or null if nothing hangs on it. */
        public @Nullable Double ropeEnd(float partialTick) {
            return level.getEntitiesOfClass(Moving.class, new AABB(worldPosition).expandTowards(0, -MAX_DEPTH, 0), m -> m.mover().equals(worldPosition)).stream()
                    .map(m -> Mth.lerp(partialTick, m.yOld, m.getY()) + m.hook() + 1).min(Comparator.naturalOrder()).orElse(hook == NOTHING ? null : Double.valueOf(hook + 1));
        }

        @Override
        public String reading() {
            String place = hanging() ? "hanging" : moving != null ? "moving" : height == NOTHING ? "no load" : "at height " + height;
            return place + ", " + floors() + (trouble.isEmpty() ? "" : trouble + ", ") + super.reading();
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (target != null) tag.putInt("target", target);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            target = tag.contains("target") ? tag.getInt("target") : null;
        }

        @Override
        protected void writeClient(CompoundTag tag) {
            tag.putInt("hook", hook);
        }

        @Override
        protected void readClient(CompoundTag tag) {
            hook = tag.getInt("hook");
        }
    }

    /** Moves its load the way its shaft turns, and listens to nothing else. */
    static final class Rope extends Pulley {
        Rope(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public Set<String> settingNames() { return Set.of(); }
        @Override protected String kind() { return "pulley"; }
    }

    /**
     * Takes its load to the floors of the call panels on its data network. A machine that turns its shaft only gives it strength and speed, but
     * people take it from floor to floor by hand.
     */
    static final class Elevator extends Pulley {
        private static final int FORGET_TICKS = 60;
        /** How long it waits at a floor before people take it to the next, so that they have time to let go. */
        private static final int REST_TICKS = 15;

        /** Heights where call panels say it can stop, with ticks until each is forgotten. */
        private final TreeMap<Integer, Integer> stops = new TreeMap<>();
        private int rest;

        Elevator(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public Set<String> settingNames() { return Set.of(NAME); }
        @Override protected String kind() { return "elevator"; }
        @Override int pulls() { return turning().hand() ? lifts() : 0; }
        @Override boolean rests() { return rest > 0; }

        @Override
        int stop(double at, int way, int end) {
            Integer stop = way > 0 ? stops.higherKey(Mth.floor(at)) : stops.lowerKey(Mth.ceil(at));
            return stop == null ? end : way > 0 ? Math.min(stop, end) : Math.max(stop, end);
        }

        /** The floor that it stands at, counted from 1 at the bottom, or 0 while it moves. */
        @Override protected String state() { return String.valueOf(moving() || !stops.containsKey(height()) ? 0 : stops.headMap(height(), true).size()); }

        @Override
        public void receive(String port, Frame frame) {
            int number;
            try {
                number = Integer.parseInt(frame.body());
            } catch (NumberFormatException e) {
                return;
            }
            switch (frame.topic()) {
                case Frame.STOP -> stops.put(number, FORGET_TICKS);
                // Whoever calls it to where it is wants to go on from there
                case Frame.CALL -> go(moving() || number != height() ? number : stops.higherKey(number) == null ? stops.firstKey() : stops.higherKey(number));
                // A switch on the same network says 0 and 1 to everyone, which would send it to the bottom.
                case Frame.SET -> { if (frame.to().equals(address()) && number >= 1 && number <= stops.size()) go(stops.keySet().stream().skip(number - 1).findFirst().orElseThrow()); }
                default -> {}
            }
        }

        @Override
        protected void run(Outbox outbox) {
            stops.entrySet().removeIf(e -> e.setValue(e.getValue() - 1) <= 1);
            if (rest > 0) rest--;
            super.run(outbox);
        }

        @Override
        public void arrived(int at) {
            rest = REST_TICKS;
            super.arrived(at);
        }

        @Override String floors() { return stops.size() + " floors, "; }

        /** What its car fills now, or null if it has none. */
        @Nullable AABB car(ServerLevel level) {
            if (moving()) return level.getEntitiesOfClass(Moving.class, new AABB(worldPosition).expandTowards(0, -MAX_DEPTH, 0), m -> m.mover().equals(worldPosition)).stream().findFirst().map(Moving::getBoundingBox).orElse(null);
            return Welds.welded(level, worldPosition.atY(height() + rope())).blocks().stream().map(Convert::pos).map(AABB::new).reduce(AABB::minmax).orElse(null);
        }
    }

    /**
     * Holds control rods at any height. A magnet carries them, so they fall as soon as it has no power. A shaft gives it strength and speed, whichever way it turns.
     */
    static final class RodDrive extends Pulley {
        private static final long MAGNET = 20_000;
        private static final double BLOCKS_PER_TURN = 0.25, FALL = 0.3;
        /** How long the magnet lasts without power, so that a short dip drops nothing. */
        private static final int LET_GO = 10, LOOK_TICKS = 10;

        private final Report report = new Report(this);
        /** How far out the rods should be, in percent. */
        private int wanted;
        private int dark;
        /** Where the lowest block is when they are all the way in, and how long they are. */
        private int bottom, length;

        RodDrive(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public Set<String> settingNames() { return Set.of(NAME, "rods"); }
        @Override protected String kind() { return "rods"; }
        @Override int pulls() { return 0; }
        @Override public PowerSpec power(String port) { return port.equals("power") ? PowerSpec.load(MAGNET, 2) : PowerSpec.NONE; }
        @Override public void powered(String port, PowerResult result) { if (port.equals("power")) dark = result.received() * 2 >= MAGNET ? 0 : Math.min(LET_GO, dark + 1); }

        private boolean holds() { return dark < LET_GO; }

        private double wish() {
            double most = worldPosition.getY() - 1 - rope();
            return holds() ? Math.min(most, bottom + length * wanted / 100.0) : bottom;
        }

        @Override public @Nullable Double hangs() { return length == 0 ? null : Double.valueOf(wish()); }
        @Override public double speed() { return holds() || at() < wish() ? Math.abs(turning().rpm()) * BLOCKS_PER_TURN / 1200 : FALL; }

        @Override boolean hanging() { return moving() && length > 0 && holds() && Math.abs(at() - wish()) < 0.01; }

        @Override
        protected void run(Outbox outbox) {
            if (!moving() && level.getGameTime() % LOOK_TICKS == 0) measure();
            if (!moving() && length > 0 && Math.abs(wish() - height()) > 0.01) go(wish() > height() ? Mth.ceil(wish()) : Mth.floor(wish()));
            super.run(outbox);
        }

        private void measure() {
            Welded load = Welds.welded(level, worldPosition.atY(height() + rope()));
            int[] rods = load.blocks().stream().map(Convert::pos).filter(pos -> level.getBlockState(pos).is(Content.CONTROL_ROD)).mapToInt(BlockPos::getY).sorted().toArray();
            length = rods.length == 0 || !hangsOn() ? 0 : rods[rods.length - 1] - rods[0] + 1;
            if (length > 0) bottom = Moving.reach(this, null, Direction.Axis.Y, load, height(), -1, Math.max(level.getMinBuildHeight(), worldPosition.getY() - MAX_DEPTH + 1));
        }

        @Override
        public void arrived(int at) {
            // What it wanted may have changed on the way
            ((Pulley) this).target = null;
            super.arrived(at);
        }

        @Override
        public void receive(String port, Frame frame) {
            Integer percent = Report.percent(frame);
            if (percent == null) return;
            wanted = percent;
            changed();
        }

        private double out() { return length == 0 ? 0 : Math.clamp(100 * (at() - bottom) / length, 0, 100); }

        @Override protected String state() { return report.of(() -> String.valueOf(Math.round(out()))); }
        @Override String floors() { return length == 0 ? "no control rods, " : Math.round(out()) + "% out of " + wanted + "%, " + (holds() ? "" : "no power for the magnet, "); }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt("wanted", wanted);
            tag.putInt("bottom", bottom);
            tag.putInt("length", length);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            wanted = Math.clamp(tag.contains("wanted") ? tag.getInt("wanted") : setting("rods", 0), 0, 100);
            bottom = tag.getInt("bottom");
            length = tag.getInt("length");
        }
    }
}
