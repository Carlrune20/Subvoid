package subvoid.mod.content;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;
import subvoid.mod.arms.MeleeItem;
import subvoid.mod.sky.Winds;
import subvoid.mod.wiring.LevelNetwork;
import subvoid.sim.sky.Wind;

/** Rotation from the wind, and a gauge that knows how hard it blows. */
public final class WindPower {
    /** Blades on every rotor. */
    public static final int BLADES = 3;

    private WindPower() {}

    /** Where the blades of a rotor go around. */
    public enum Kind {
        /** In front of the tower, up to three blocks away from the middle. */
        LONG(Wind.Rotor.LONG) {
            @Override List<BlockPos> swept(BlockPos pos, Direction front) {
                return IntStream.rangeClosed(-3, 3).boxed().flatMap(side -> IntStream.rangeClosed(-3, 3).filter(up -> Math.abs(side) + Math.abs(up) < 5).mapToObj(up -> pos.relative(front).relative(front.getClockWise(), side).above(up))).toList();
            }

            /** In front of and behind its blades. The tower stands behind those in the middle. */
            @Override double open(Turbine turbine, Direction front) {
                BlockPos middle = turbine.getBlockPos().relative(front);
                return swept(turbine.getBlockPos(), front).stream().filter(pos -> pos.getX() != middle.getX() || pos.getZ() != middle.getZ())
                        .mapToDouble(pos -> (Winds.free(turbine.getLevel(), pos, front) + Winds.free(turbine.getLevel(), pos, front.getOpposite())) / 2).average().orElseThrow();
            }
        },
        /** Above the block, three blocks wide and high. It takes the wind from all sides. */
        UPRIGHT(Wind.Rotor.UPRIGHT) {
            @Override List<BlockPos> swept(BlockPos pos, Direction front) { return BlockPos.betweenClosedStream(pos.offset(-1, 1, -1), pos.offset(1, 3, 1)).map(BlockPos::immutable).toList(); }

            @Override double open(Turbine turbine, Direction front) {
                return IntStream.rangeClosed(1, 3).mapToObj(turbine.getBlockPos()::above).flatMap(pos -> Direction.Plane.HORIZONTAL.stream().map(side -> Winds.free(turbine.getLevel(), pos, side))).mapToDouble(free -> free).average().orElseThrow();
            }
        };

        private final Wind.Rotor rotor;

        Kind(Wind.Rotor rotor) { this.rotor = rotor; }

        /** The blocks that have to be free. */
        abstract List<BlockPos> swept(BlockPos pos, Direction front);

        /** Share of the wind that the things around it let through. */
        abstract double open(Turbine turbine, Direction front);
    }

    /** Turns a shaft below it. Too much wind breaks one of its blades, unless a brake holds it. */
    public static final class Turbine extends Machines.Turning {
        private static final int LOOK_TICKS = 40, PUSH_TICKS = 5;
        /** Speed that it starts with, and how much closer it gets each time to the one that the wind would give it. */
        private static final double START = 8, GAINS = 0.05;
        /** Torque that is left at least each time that it pushes, so that a dynamo can follow. */
        private static final double KEEPS = 0.96;
        /** Most of the wind that another turbine takes. */
        private static final double TAKES = 0.25;

        public final Kind kind;
        private int blades;
        /** From 0 to 1, where a blade breaks. */
        private double wear;
        /** Share of the wind over the land that reaches it, and whether its blades would hit something. */
        private double share;
        private boolean blocked;
        private double free;
        private int speed;
        private double torque;

        Turbine(BlockPos pos, BlockState state, Kind kind) {
            super(pos, state);
            this.kind = kind;
        }

        public int blades() { return blades; }

        private Direction front() { return getBlockState().getValue(MachineBlock.Facing.FACING); }

        private double wind() { return Winds.over(level) * share; }

        // People

        @Override public boolean accepts(ItemStack stack) { return stack.is(Content.ROTOR_BLADE) ? blades < BLADES : MeleeItem.wrench(stack) && blades > 0; }

        /** Someone puts a blade on, or takes one off with a wrench. */
        @Override
        public void insert(Player player, ItemStack stack) {
            if (stack.is(Content.ROTOR_BLADE)) {
                stack.consume(1, player);
                blades(blades + 1);
                if (blocked) player.displayClientMessage(Component.translatable("subvoid.wind.room"), true);
            } else {
                blades(blades - 1);
                player.getInventory().placeItemBackInInventory(Content.ROTOR_BLADE.toStack());
            }
        }

        private void blades(int count) {
            blades = count;
            look();
            changed();
            sync();
        }

        @Override protected void broken() { Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), Content.ROTOR_BLADE.toStack(blades)); }

        // Wind

        @Override
        protected void run(Outbox outbox) {
            long time = level.getGameTime() + Math.floorMod(worldPosition.hashCode(), LOOK_TICKS);
            if (time % LOOK_TICKS == 0 || share == 0) look();
            if (time % PUSH_TICKS == 0) push();
            if (time % Machines.TICKS == 0) wear();
            active(rpm() != 0);
        }

        private void look() {
            blocked = kind.swept(worldPosition, front()).stream().anyMatch(pos -> Winds.blocks(level, pos));
            double[] left = {Winds.share(level, kind == Kind.LONG ? worldPosition.relative(front()) : worldPosition.above(2)) * kind.open(this, front())};
            LevelNetwork.of((ServerLevel) level).near(Vec3.atCenterOf(worldPosition), Winds.REACH, (machine, near) -> { if (machine != this && machine instanceof Turbine other && other.blades == BLADES) left[0] *= 1 - TAKES * near; });
            share = left[0];
        }

        private void push() {
            boolean whole = blades == BLADES && !blocked;
            double goal = whole ? kind.rotor.speed(wind()) : 0, most = whole ? kind.rotor.torque(wind()) : 0;
            free = rpm() == 0 ? Math.min(goal, START) : free + (goal - free) * GAINS;
            speed = whole ? Wind.Rotor.step(free, speed) : 0;
            torque = whole ? Math.rint(Math.max(most, torque * KEEPS)) : 0;
        }

        private void wear() {
            double before = wear;
            wear = blades == BLADES ? kind.rotor.wear(wear, rpm()) : 0;
            if (wear == before) return;
            changed();
            if (wear < before) return;
            level.playSound(null, worldPosition, SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, 1.5f, 0.5f);
            if (wear < 1) return;
            wear = 0;
            blades(blades - 1);
            Vec3 middle = Vec3.atCenterOf(kind == Kind.LONG ? worldPosition.relative(front()) : worldPosition.above(2));
            ((ServerLevel) level).sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, getBlockState()), middle.x, middle.y, middle.z, 60, 0.8, 0.8, 0.8, 0.2);
            level.playSound(null, worldPosition, SoundEvents.ANVIL_DESTROY, SoundSource.BLOCKS, 2, 0.8f);
        }

        // Its shaft

        @Override public RotationSpec rotation(String port) { return speed > 0 && torque > 0 ? new RotationSpec(speed, torque, 0) : RotationSpec.NONE; }
        @Override public void rotated(String port, RotationResult result) { turning(result); }

        @Override
        public String reading() {
            if (blades < BLADES) return blades + " of " + BLADES + " blades";
            if (blocked) return "something is in the way of its blades";
            String worn = wear == 0 ? "" : (Math.abs(rpm()) > kind.rotor.limit() ? ", too fast" : "") + ", " + Math.ceilDiv((int) (wear * 1000), 10) + "% worn";
            return "wind " + Winds.text(wind()) + ", " + super.reading() + worn;
        }

        // Saving

        /** A site says here how many blades it starts with. */
        @Override public Set<String> settingNames() { return Set.of("blades"); }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt("blades", blades);
            tag.putDouble("wear", wear);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            blades = Math.clamp(tag.contains("blades") ? tag.getInt("blades") : setting("blades", 0), 0, BLADES);
            wear = tag.getDouble("wear");
        }

        @Override protected void writeClient(CompoundTag tag) { tag.putInt("blades", blades); }
        @Override protected void readClient(CompoundTag tag) { blades = tag.getInt("blades"); }
    }

    /** Tells computers how hard the wind blows where it stands, now and at most in the last minute. It runs on the wind itself. */
    static final class Gauge extends MachineBlockEntity {
        /** The name of what turns on it. */
        static final String CUPS = "cups";
        private static final int SECONDS = 60, TURNS = 10;

        private final Deque<Double> last = new ArrayDeque<>();
        private double wind;
        private int speed;

        Gauge(BlockPos pos, BlockState state) { super(pos, state); }

        @Override
        protected void run(Outbox outbox) {
            if (level.getGameTime() % Machines.TICKS != 0 && !last.isEmpty()) return;
            wind = Winds.over(level) * Winds.share(level, worldPosition) * Direction.Plane.HORIZONTAL.stream().mapToDouble(side -> Winds.free(level, worldPosition, side)).average().orElseThrow();
            last.add(wind);
            if (last.size() > SECONDS) last.remove();
            speed = Wind.Rotor.step(wind * TURNS, speed);
            turned(CUPS, speed, angle(CUPS, 2));
            active(speed > 0);
        }

        private double most() { return last.stream().mapToDouble(each -> each).max().orElse(0); }

        @Override protected String state() { return Math.round(wind) + " " + Math.round(most()); }

        @Override public String reading() { return "wind " + Winds.text(wind) + ", at most " + Winds.text(most()) + " in the last minute"; }
    }
}
