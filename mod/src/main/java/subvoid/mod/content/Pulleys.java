package subvoid.mod.content;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Frame;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Welds;

/**
 * Elevators and big doors. A rope pulley raises and lowers whatever is welded together below it.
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
        private static final String MODE = "mode", DOOR = "door";

        /** Heights where call panels say it can stop, with ticks until each is forgotten. */
        private final TreeMap<Integer, Integer> stops = new TreeMap<>();
        private @Nullable Integer target;
        private int rest;
        /** Whether a door should be up, and the height it closes to. */
        private boolean open;
        private int closed = NOTHING;
        private @Nullable Moving moving;
        /** Which way people turn it as an elevator: 1 is up, -1 is down, and 0 if they do not. */
        private int cranked;
        /** Heights of the lowest block of the load, of the block on the rope, and of the whole load, when last seen. */
        private int height = NOTHING, hook = NOTHING, size;
        private String trouble = "";

        Pulley(BlockPos pos, BlockState state) { super(pos, state); }

        /** As an elevator it goes to floors when called. As a door it goes up by its own height, and down again. */
        private boolean door() { return setting(MODE).equals(DOOR); }

        @Override public Set<String> settingNames() { return Set.of(NAME, MODE); }
        @Override protected String kind() { return door() ? "door" : "elevator"; }
        @Override public boolean usable() { return true; }

        @Override
        public void use(Player player) {
            configure(MODE, door() ? "" : DOOR);
            // Where it hangs now is where it closes.
            open = false;
            closed = NOTHING;
            player.displayClientMessage(Component.translatable(door() ? "subvoid.pulley.door" : "subvoid.pulley.elevator"), true);
        }

        /** For a door whether it is open. Otherwise the floor it stands at, counted from 1 at the bottom, or 0 while it moves. */
        @Override
        protected String state() {
            if (door()) return open ? "1" : "0";
            return String.valueOf(moving != null || !stops.containsKey(height) ? 0 : stops.headMap(height, true).size());
        }

        @Override
        public void receive(String port, Frame frame) {
            if (door()) {
                if (!frame.topic().equals(Frame.SET) || Machines.isOn(frame) == open) return;
                open = !open;
                changed();
                return;
            }
            int number;
            try {
                number = Integer.parseInt(frame.body());
            } catch (NumberFormatException e) {
                return;
            }
            switch (frame.topic()) {
                case Frame.STOP -> stops.put(number, FORGET_TICKS);
                case Frame.CALL -> go(number);
                // A switch on the same network says 0 and 1 to everyone, which would send it to the bottom.
                case Frame.SET -> { if (frame.to().equals(address()) && number >= 1 && number <= stops.size()) go(stops.keySet().stream().skip(number - 1).findFirst().orElseThrow()); }
                default -> {}
            }
        }

        private void go(int y) {
            // Calls wait while someone moves it by hand.
            if (cranked != 0 || y >= worldPosition.getY()) return;
            target = y;
            changed();
        }

        /** Follows people who turn its shaft. Clockwise from behind is up. A door opens or closes, and an elevator goes to the next floor. It stays where it is when they let go. */
        private void crank() {
            int way = Crank.way(turning(), getBlockState().getValue(MachineBlock.Facing.FACING));
            if (door()) {
                if (way == 0 || open == way > 0) return;
                open = !open;
                changed();
                return;
            }
            if (way == cranked && (way == 0 || target != null || rest > 0 || level.getGameTime() % LOOK_TICKS != 0)) return;
            cranked = way;
            target = way == 0 ? null : next(way);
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
        public @Nullable Integer goal() {
            if (!door()) return target;
            return closed == NOTHING ? null : Integer.valueOf(open ? closed + size : closed);
        }

        @Override
        protected void run(Outbox outbox) {
            stops.entrySet().removeIf(e -> e.setValue(e.getValue() - 1) <= 1);
            if (moving != null && moving.isRemoved()) moving = null;
            if (rest > 0) rest--;
            crank();
            if (moving != null) return;
            Integer goal = goal();
            if (level.getGameTime() % LOOK_TICKS != 0 && (goal == null || goal == height)) return;
            Welded load = look();
            if (door() && closed == NOTHING && height != NOTHING) closed = open ? height - size : height;
            goal = goal();
            if (goal == null || height == NOTHING) return;
            if (height == goal) {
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
            size = blocks.stream().mapToInt(BlockPos::getY).max().orElse(-1) - (blocks.isEmpty() ? 0 : low) + 1;
            if (low == height && rope == hook) return load;
            height = low;
            hook = rope;
            sync();
            return load;
        }

        @Override
        public double speed() { return Math.abs(turning().rpm()) * BLOCKS_PER_TURN / 1200; }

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
            String place = moving != null ? "moving" : height == NOTHING ? "no load" : door() && closed != NOTHING && height == closed ? "closed"
                    : door() && height == closed + size ? "open" : "at height " + height;
            return place + ", " + (door() ? "" : stops.size() + " floors, ") + (trouble.isEmpty() ? "" : trouble + ", ") + super.reading();
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (target != null) tag.putInt("target", target);
            tag.putBoolean("open", open);
            if (closed != NOTHING) tag.putInt("closed", closed);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            target = tag.contains("target") ? tag.getInt("target") : null;
            open = tag.getBoolean("open");
            closed = tag.contains("closed") ? tag.getInt("closed") : NOTHING;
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
