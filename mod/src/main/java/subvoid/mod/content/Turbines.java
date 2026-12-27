package subvoid.mod.content;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Bus;
import subvoid.api.Join;
import subvoid.api.Pipe;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;
import subvoid.sim.steam.Rotor;
import subvoid.sim.steam.Steam;

/** What makes steam turn a shaft, and what makes water of it again. */
final class Turbines {
    private Turbines() {}

    /**
     * One stage of a turbine. Up to four in a line with the same front are one turbine, which gets more out of the same steam the longer it is. The one
     * in front does the work for all of them, and steam can come in through any.
     */
    static final class Turbine extends Plumbing.Adjusted {
        private static final int LOOK_TICKS = 10;
        private final Rotor rotor = new Rotor();
        /** Steam that waits inside. */
        private double steam;
        private double taken, work, load, open;
        private int stages = 1;
        private BlockPos first;
        private List<Condenser> condensers = List.of();
        private RotationResult turning = RotationResult.IDLE;

        Turbine(BlockPos pos, BlockState state) {
            super(pos, state, "valve", 100);
            first = pos;
        }

        private Direction front() { return getBlockState().getValue(MachineBlock.Facing.FACING); }

        /** Whether another block belongs to the same line. */
        private boolean same(BlockPos at) { return level.isLoaded(at) && level.getBlockState(at).is(getBlockState().getBlock()) && level.getBlockState(at).getValue(MachineBlock.Facing.FACING) == front(); }

        /** Finds the stages of its turbine. A longer line is several turbines on one shaft. */
        private void look() {
            int before = 0;
            while (same(worldPosition.relative(front(), before + 1))) before++;
            first = worldPosition.relative(front(), before % Rotor.STAGES);
            if (before % Rotor.STAGES != 0) return;
            stages = 1;
            while (stages < Rotor.STAGES && same(worldPosition.relative(front(), -stages))) stages++;
            Set<BlockPos> seen = new LinkedHashSet<>();
            for (int i = 0; i < stages; i++) seen.add(worldPosition.relative(front(), -i).below());
            condensers = Condenser.cluster(level, seen);
        }

        private @Nullable Turbine leader() { return first.equals(worldPosition) ? this : level.isLoaded(first) && level.getBlockEntity(first) instanceof Turbine turbine ? turbine : null; }

        /** All stages share one valve. */
        @Override
        void adjusted() {
            for (Direction way : List.of(front(), front().getOpposite())) for (int i = 1; i < Rotor.STAGES; i++) {
                if (!same(worldPosition.relative(way, i))) break;
                if (level.getBlockEntity(worldPosition.relative(way, i)) instanceof Turbine other && other.leader() == leader() && other.percent() != percent()) other.follow(percent());
            }
        }

        @Override
        protected void run(Outbox outbox) {
            if ((level.getGameTime() + worldPosition.hashCode()) % LOOK_TICKS == 0 || level.getGameTime() < 2) look();
            if (leader() != this) {
                if (level.getGameTime() % Machines.TICKS == 0) active(leader() != null && leader().rotor.speed() > 0);
                return;
            }
            if (steam < 1 && rotor.exact() == 0) {
                taken = work = 0;
                return;
            }
            taken = Math.min(steam, rotor.wants(part()));
            steam -= taken;
            double left = taken;
            for (Condenser condenser : condensers) if (left > 0 && !condenser.isRemoved()) left -= condenser.condense(left);
            if (left > 1 && level.getGameTime() % 4 == 0) Plumbing.puff(level, worldPosition.relative(front(), -level.random.nextInt(stages)).getCenter().add(0, -0.4, 0), new Vec3(level.random.nextDouble() - 0.5, 0.2, level.random.nextDouble() - 0.5), 1);
            open = taken == 0 ? 0 : left / taken;
            work = rotor.tick(taken, stages, 1 - open, load);
            changed();
            if (level.getGameTime() % Machines.TICKS == 0) active(rotor.speed() > 0);
        }

        // Steam

        @Override
        public PowerSpec flow(String port) {
            Turbine leader = leader();
            return leader == null ? PowerSpec.NONE : PowerSpec.load(Math.round(Math.max(0, 2 * leader.rotor.wants(leader.part()) - leader.steam)), 0);
        }

        @Override
        public void flowed(String port, PowerResult result) { if (result.received() > 0 && leader() != null) leader().steam += result.received(); }

        // Shaft

        @Override public List<Join> joins() { return List.of(Join.direct("back", "front")); }

        @Override
        public RotationSpec rotation(String port) {
            if (!port.equals("front") || leader() != this || rotor.speed() == 0) return RotationSpec.NONE;
            return new RotationSpec(rotor.speed() * Machines.clockwise(front()), Rotor.GRIP, 0);
        }

        @Override
        public void rotated(String port, RotationResult result) {
            if (!port.equals("front")) return;
            turning = result;
            load = 0;
            if (rotor.speed() == 0) return;
            switch (result.state()) {
                // A faster one on the same shaft carries everything
                case TURNING -> load = Math.abs(result.rpm()) > rotor.speed() + 1 ? 0 : result.effort() * Rotor.GRIP;
                case STALLED, JAMMED -> rotor.speed(0);
                default -> {}
            }
        }

        // What people and computers see

        /** Watts on the shaft, speed, steam in liters a second, and how far its valve is open. */
        @Override
        protected String state() {
            Turbine leader = leader();
            return leader == null ? null : report.of(() -> String.format(Locale.ROOT, "%.0f %.0f %.0f %d", leader.work, leader.rotor.speed(), Steam.liters(leader.taken), leader.percent()));
        }

        @Override
        public String reading() {
            Turbine leader = leader();
            if (leader == null) return "too far away";
            return leader.stages + (leader.stages == 1 ? " stage, " : " stages, ") + String.format(Locale.ROOT, "%.0f rpm, ", Math.abs(leader.turning.rpm())) + Plumbing.liters(leader.taken) + " for " + Math.round(leader.work) + " W"
                    + (leader.open > 0.01 ? ", " + Math.round(leader.open * 100) + "% lost" : "") + (leader.percent() < 100 ? ", valve " + leader.percent() + "%" : "");
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putDouble("speed", rotor.exact());
            tag.putDouble("steam", steam);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            rotor.speed(tag.getDouble("speed"));
            steam = Math.clamp(tag.getDouble("steam"), 0, 2 * Rotor.STAGES * Rotor.INTAKE);
        }
    }

    /** Makes water of the steam that comes out of the turbine above it. It gets rid of the heat through its open sides. */
    static final class Condenser extends MachineBlockEntity {
        /** What one open side condenses, and one that a fan blows at. */
        private static final int SIDE = 100, BLOWN = 400;
        private static final int LOOK_TICKS = 20, MOST_TOGETHER = 32;
        private static final long MOST = 100_000;
        private double inside, done, shown;
        private int cooling;
        private long when;

        Condenser(BlockPos pos, BlockState state) { super(pos, state); }

        /** All that touch these places or each other. */
        static List<Condenser> cluster(Level level, Set<BlockPos> from) {
            List<Condenser> found = new ArrayList<>();
            Set<BlockPos> seen = new LinkedHashSet<>(from);
            ArrayDeque<BlockPos> open = new ArrayDeque<>(from);
            while (!open.isEmpty() && found.size() < MOST_TOGETHER) {
                BlockPos at = open.poll();
                if (!level.isLoaded(at) || !(level.getBlockEntity(at) instanceof Condenser condenser)) continue;
                found.add(condenser);
                for (Direction side : Direction.values()) if (seen.add(at.relative(side))) open.add(at.relative(side));
            }
            return found;
        }

        /** Takes steam from a turbine, as much as it still can in this tick. Returns how much. */
        double condense(double steam) {
            if (when != level.getGameTime()) {
                when = level.getGameTime();
                shown = done;
                done = 0;
            }
            double takes = Math.min(steam, Math.min(cooling - done, MOST - inside));
            if (takes <= 0) return 0;
            done += takes;
            inside += takes;
            changed();
            return takes;
        }

        @Override
        protected void run(Outbox outbox) {
            if (cooling != 0 && (level.getGameTime() + worldPosition.hashCode()) % LOOK_TICKS != 0) return;
            cooling = 0;
            for (Direction side : Direction.values()) {
                BlockPos at = worldPosition.relative(side);
                BlockState there = level.getBlockState(at);
                if (there.is(Content.FAN) && there.getValue(MachineBlock.Facing.FACING) == side.getOpposite() && there.getValue(MachineBlock.ACTIVE)) cooling += BLOWN;
                else if (there.getCollisionShape(level, at).isEmpty()) cooling += SIDE;
            }
            active(level.getGameTime() - when < 2 * LOOK_TICKS && when > 0);
        }

        @Override public Pipe pipe(Bus bus) { return bus == Bus.WATER ? Pipe.vessel() : null; }
        @Override public PowerSpec flow(String port) { return PowerSpec.source((long) inside); }
        @Override public void flowed(String port, PowerResult result) { inside -= result.supplied(); }
        @Override protected String state() { return null; }
        @Override public String reading() { return Plumbing.liters(level.getGameTime() - when > 2 ? 0 : shown) + " of " + Plumbing.liters(cooling) + (inside > MOST * 0.9 ? ", full of water" : ""); }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putDouble("inside", inside);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            inside = Math.clamp(tag.getDouble("inside"), 0, MOST);
        }
    }
}
