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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Frame;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Welds;
import subvoid.mod.wiring.Wiring;

/**
 * A rope pulley raises and lowers whatever is welded together below it, the way its shaft turns. With call panels on its data network it is
 * an elevator, which goes to floors.
 */
public final class Pulleys {
    private static final int MAX_DEPTH = 64;

    private Pulleys() {}

    public static final class Pulley extends Machines.Turning implements Moving.Mover {
        private static final int FORGET_TICKS = 60, LOOK_TICKS = 10;
        /** How long it waits at a floor before people take it to the next, so that they have time to let go. */
        private static final int REST_TICKS = 15;
        private static final double BLOCKS_PER_TURN = 1, LOAD_EMPTY = 2, LOAD_PER_BLOCK = 0.15, LOAD_PER_RIDER = 4, LOAD_RESTING = 0.5;
        private static final int NOTHING = Integer.MIN_VALUE;
        /** How fast a load goes to the nearest place where it can stand, after its shaft stops. */
        static final double SETTLE = 0.05;
        private static final String MODE = "elevator";

        /** Heights where call panels say it can stop, with ticks until each is forgotten. */
        private final TreeMap<Integer, Integer> stops = new TreeMap<>();
        private @Nullable Integer target;
        private int rest;
        /** Whether a call panel ever told it about a floor. It must not run away while the panels are silent. */
        private boolean elevator;
        private @Nullable Moving moving;
        /** Which way its shaft moves it: 1 is up, -1 is down, and 0 if it does not. */
        private int way;
        /** Heights of the lowest block of the load and of the block on the rope, when last seen. */
        private int height = NOTHING, hook = NOTHING;
        private String trouble = "";

        Pulley(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public Set<String> settingNames() { return Set.of(NAME); }
        @Override protected String kind() { return elevator ? "elevator" : "pulley"; }

        /** The floor that an elevator stands at, counted from 1 at the bottom, or 0 while it moves. For others how far down the load hangs. */
        @Override
        protected String state() {
            if (!elevator) return String.valueOf(hook == NOTHING ? 0 : worldPosition.getY() - 1 - hook);
            return String.valueOf(moving != null || !stops.containsKey(height) ? 0 : stops.headMap(height, true).size());
        }

        @Override
        public void receive(String port, Frame frame) {
            int number;
            try {
                number = Integer.parseInt(frame.body());
            } catch (NumberFormatException e) {
                return;
            }
            switch (frame.topic()) {
                case Frame.STOP -> {
                    stops.put(number, FORGET_TICKS);
                    if (!elevator) {
                        elevator = true;
                        target = null;
                        changed();
                    }
                }
                case Frame.CALL -> { if (elevator) go(number); }
                // A switch on the same network says 0 and 1 to everyone, which would send it to the bottom.
                case Frame.SET -> { if (elevator && frame.to().equals(address()) && number >= 1 && number <= stops.size()) go(stops.keySet().stream().skip(number - 1).findFirst().orElseThrow()); }
                default -> {}
            }
        }

        private void go(int y) {
            // Calls wait while someone moves it by hand.
            if (way != 0 || y >= worldPosition.getY()) return;
            target = y;
            changed();
        }

        /**
         * Goes the way its shaft turns, which is up if that is clockwise from behind. When the shaft stops, so does the load. A machine that
         * turns an elevator only gives it strength, but people take it from floor to floor.
         */
        private void follow() {
            if (turning().state() == RotationResult.State.STALLED) return;
            int to = elevator && !turning().hand() ? 0 : (int) Math.signum(Machines.clockwise(turning(), getBlockState().getValue(MachineBlock.Facing.FACING)));
            if (to == way && (to == 0 || target != null || elevator && rest > 0 || level.getGameTime() % LOOK_TICKS != 0)) return;
            way = to;
            Integer next = to == 0 ? null : next(to);
            if (Objects.equals(next, target)) return;
            target = next;
            changed();
        }

        /** The next floor above or below, or as far as it can go if there is none. */
        private @Nullable Integer next(int way) {
            Welded load = moving == null ? look() : null;
            if (moving == null && height == NOTHING) return null;
            double at = moving == null ? height : moving.along();
            int most = way > 0 ? worldPosition.getY() - 1 : Math.max(level.getMinBuildHeight(), worldPosition.getY() - MAX_DEPTH + 1);
            int end = Moving.reach(this, moving, Direction.Axis.Y, load, height, way, most);
            Integer stop = way > 0 ? stops.higherKey(Mth.floor(at)) : stops.lowerKey(Mth.ceil(at));
            int to = stop == null ? end : way > 0 ? Math.min(stop, end) : Math.max(stop, end);
            return to == at ? null : Integer.valueOf(to);
        }

        /** Where the lowest block of the load should be, or null if it may stay. */
        @Override
        public @Nullable Integer goal() { return target; }

        @Override
        protected void run(Outbox outbox) {
            stops.entrySet().removeIf(e -> e.setValue(e.getValue() - 1) <= 1);
            if (moving != null && moving.isRemoved()) moving = null;
            if (rest > 0) rest--;
            // Without its panels and their wire it is a plain pulley again.
            if (elevator && stops.isEmpty() && level.getGameTime() % FORGET_TICKS == 0 && !Wiring.connected((ServerLevel) level, worldPosition, "data")) {
                elevator = false;
                changed();
            }
            follow();
            if (moving != null) return;
            if (level.getGameTime() % LOOK_TICKS != 0 && (target == null || target == height)) return;
            Welded load = look();
            if (target == null || height == NOTHING) return;
            if (height == target) {
                target = null;
                return;
            }
            if (turning().rpm() == 0 || !trouble.isEmpty()) return;
            moving = Moving.start(this, Direction.Axis.Y, load, height, hook - height);
        }

        /** Finds the load below, and what keeps it from moving. */
        private Welded look() {
            BlockPos.MutableBlockPos at = worldPosition.mutable().move(0, -1, 0);
            int lowest = Math.max(level.getMinBuildHeight(), worldPosition.getY() - MAX_DEPTH);
            while (at.getY() > lowest && level.getBlockState(at).isAir()) at.move(0, -1, 0);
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
            rest = REST_TICKS;
            look();
            changed();
        }

        @Override
        public RotationSpec rotation(String port) {
            if (moving == null) return new RotationSpec(0, 0, LOAD_RESTING);
            return new RotationSpec(0, 0, LOAD_EMPTY + LOAD_PER_BLOCK * moving.size() + LOAD_PER_RIDER * moving.riders().keySet().stream().filter(LivingEntity.class::isInstance).count());
        }

        @Override public void rotated(String port, RotationResult result) { turning(result); }

        /** Height where the rope ends, or null if nothing hangs on it. */
        public @Nullable Double ropeEnd(float partialTick) {
            return level.getEntitiesOfClass(Moving.class, new AABB(worldPosition).expandTowards(0, -MAX_DEPTH, 0), m -> m.mover().equals(worldPosition)).stream()
                    .map(m -> Mth.lerp(partialTick, m.yOld, m.getY()) + m.hook() + 1).min(Comparator.naturalOrder()).orElse(hook == NOTHING ? null : Double.valueOf(hook + 1));
        }

        @Override
        public String reading() {
            String place = moving != null ? "moving" : height == NOTHING ? "no load" : "at height " + height;
            return place + ", " + (elevator ? stops.size() + " floors, " : "") + (trouble.isEmpty() ? "" : trouble + ", ") + super.reading();
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (target != null) tag.putInt("target", target);
            tag.putBoolean(MODE, elevator);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            target = tag.contains("target") ? tag.getInt("target") : null;
            elevator = tag.getBoolean(MODE);
        }

        @Override
        protected void writeClient(CompoundTag tag) {
            super.writeClient(tag);
            tag.putInt("hook", hook);
        }

        @Override
        protected void readClient(CompoundTag tag) {
            super.readClient(tag);
            hook = tag.getInt("hook");
        }
    }
}
