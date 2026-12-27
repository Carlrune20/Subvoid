package subvoid.mod.content;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import subvoid.api.Bus;
import subvoid.api.Flow;
import subvoid.api.Frame;
import subvoid.api.Pipe;
import subvoid.api.Port;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.Side;
import subvoid.mod.Convert;
import subvoid.mod.arms.MeleeItem;
import subvoid.sim.steam.Steam;

/** Pipes for water and steam, and what belongs to them. Amounts are in milliliters and what flows is in milliliters a tick. */
final class Plumbing {
    /** What one pipe lets through: 40 liters a second. */
    static final int FLOW = 2000;

    private Plumbing() {}

    static String liters(double milliliters) { return String.format(Locale.ROOT, "%.1f L/s", Steam.liters(milliliters)); }

    /** Ports for one bus in the middle of these sides. */
    static Port[] ports(Bus bus, Side... sides) { return Arrays.stream(sides).map(side -> new Port(bus.name().toLowerCase(Locale.ROOT) + "_" + side.name().toLowerCase(Locale.ROOT), bus, Flow.BOTH, side, 3, 3, 0)).toArray(Port[]::new); }

    /** Steam that gets away. */
    static void puff(Level level, Vec3 at, Vec3 way, int count) {
        if (level instanceof ServerLevel server) for (int i = 0; i < count; i++)
            server.sendParticles(ParticleTypes.CLOUD, at.x + (level.random.nextDouble() - 0.5) * 0.3, at.y, at.z + (level.random.nextDouble() - 0.5) * 0.3, 0, way.x, way.y, way.z, 0.12 + level.random.nextDouble() * 0.1);
    }

    static void hiss(Level level, BlockPos at, float volume) { level.playSound(null, at, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, volume, 0.5f + level.random.nextFloat() * 0.2f); }

    /** A pipe that reaches out to everything it touches that carries the same. */
    static final class PipelineBlock extends MachineBlock {
        private static final int THIN = 4;
        private final List<Port> ports;
        private final Map<BlockState, VoxelShape> shapes = new ConcurrentHashMap<>();

        PipelineBlock(Properties properties, Bus bus) {
            super(properties, (pos, state) -> new Pipeline(pos, state, bus));
            ports = List.of(Plumbing.ports(bus, Side.values()));
            BlockState plain = stateDefinition.any();
            for (Direction side : Direction.values()) plain = plain.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), false);
            registerDefaultState(plain);
        }

        @Override public List<Port> ports(BlockState state) { return ports; }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(builder::add); }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return shapes.computeIfAbsent(state, s -> {
                VoxelShape shape = box(THIN, THIN, THIN, 16 - THIN, 16 - THIN, 16 - THIN);
                for (Direction side : Direction.values()) {
                    if (!s.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) continue;
                    AABB arm = new AABB(THIN, THIN, THIN, 16 - THIN, 16 - THIN, 16 - THIN).expandTowards(Vec3.atLowerCornerOf(side.getNormal()).scale(THIN));
                    shape = Shapes.or(shape, box(arm.minX, arm.minY, arm.minZ, arm.maxX, arm.maxY, arm.maxZ));
                }
                return shape;
            });
        }

        @Override
        protected BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            if (level.getBlockEntity(pos) instanceof Pipeline pipe) pipe.stale = true;
            return state;
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) {
            BlockState turned = state;
            for (Direction side : Direction.Plane.HORIZONTAL) turned = turned.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(rotation.rotate(side)), state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side)));
            return turned;
        }
    }

    /** A wrench closes a side of it, so that two pipes can run side by side. */
    static final class Pipeline extends MachineBlockEntity {
        private static final String SHUT = "shut";
        private static final int LOOK_TICKS = 40;
        private final Bus bus;
        private final Set<Side> shut = EnumSet.noneOf(Side.class);
        private boolean stale = true;

        Pipeline(BlockPos pos, BlockState state, Bus bus) {
            super(pos, state);
            this.bus = bus;
        }

        @Override public Pipe pipe(Bus bus) { return bus == this.bus ? new Pipe(FLOW, false, Set.copyOf(shut)) : null; }
        @Override public Set<String> settingNames() { return Set.of(SHUT); }
        @Override protected String state() { return null; }

        private boolean open(Direction side) {
            if (shut.contains(Convert.side(side)) || !(level.getBlockEntity(worldPosition.relative(side)) instanceof MachineBlockEntity other)) return false;
            Side back = Convert.side(side.getOpposite());
            return !(other instanceof Pipeline pipe && pipe.shut.contains(back)) && other.ports().stream().anyMatch(port -> port.bus() == bus && port.side() == back);
        }

        @Override
        protected void run(Outbox outbox) {
            if (!stale && (level.getGameTime() + worldPosition.hashCode()) % LOOK_TICKS != 0) return;
            stale = false;
            BlockState state = getBlockState();
            for (Direction side : Direction.values()) if (level.isLoaded(worldPosition.relative(side))) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), open(side));
            if (state != getBlockState()) level.setBlock(worldPosition, state, Block.UPDATE_CLIENTS);
        }

        @Override public boolean accepts(ItemStack stack) { return MeleeItem.wrench(stack); }

        @Override
        public void insert(Player player, ItemStack stack, Vec3 point) {
            Vec3 off = point.subtract(worldPosition.getCenter());
            Side side = Convert.side(Direction.getNearest(off.x, off.y, off.z));
            // Both pipes, so that one click is enough
            boolean closed = open(Convert.direction(side));
            set(side, closed);
            if (level.getBlockEntity(worldPosition.relative(Convert.direction(side))) instanceof Pipeline other && other.bus == bus) other.set(side.opposite(), closed);
            level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.4f, closed ? 0.6f : 0.8f);
        }

        private void set(Side side, boolean closed) {
            if (closed) shut.add(side);
            else shut.remove(side);
            stale = true;
            changed();
            rejoin();
        }

        @Override public String reading() { return "up to " + liters(FLOW); }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt(SHUT, shut.stream().mapToInt(side -> 1 << side.ordinal()).sum());
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            shut.clear();
            // Sites name the sides
            for (Side side : Side.values()) if (tag.contains(SHUT) ? (tag.getInt(SHUT) >> side.ordinal() & 1) == 1 : List.of(setting(SHUT).split(" ")).contains(side.name().toLowerCase(Locale.ROOT))) shut.add(side);
            rejoin();
        }
    }

    /** Something that is open or on by a percentage, which people and computers set. */
    abstract static class Adjusted extends MachineBlockEntity {
        private static final int STEP = 25;
        private final String name;
        private final int first;
        private int percent;
        final Report report = new Report(this);

        /** @param name of its setting in a site @param first what a new one is set to */
        Adjusted(BlockPos pos, BlockState state, String name, int first) {
            super(pos, state);
            this.name = name;
            this.first = percent = first;
        }

        final int percent() { return percent; }
        final double part() { return percent / 100.0; }

        @Override public Set<String> settingNames() { return Set.of(NAME, name); }
        @Override public boolean usable() { return true; }

        /** Each click opens it by another quarter, and then shuts it. Someone who sneaks goes the other way. */
        @Override
        public void use(Player player) {
            set(player.isSecondaryUseActive() ? percent == 0 ? 100 : Math.max(0, percent - STEP) : percent == 100 ? 0 : Math.min(100, percent + STEP));
            player.displayClientMessage(Component.literal(percent + "%"), true);
            level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.4f, 0.5f + percent / 250f);
        }

        @Override
        public void receive(String port, Frame frame) {
            Integer wanted = Report.percent(frame);
            if (wanted != null) set(wanted);
        }

        private void set(int wanted) {
            if (wanted == percent) return;
            percent = wanted;
            changed();
            adjusted();
        }

        void adjusted() { active(percent > 0); }

        /** Takes over what another block of the same machine is set to. */
        final void follow(int percent) {
            this.percent = percent;
            changed();
        }

        @Override protected String state() { return String.valueOf(percent); }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt("percent", percent);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            percent = Math.clamp(tag.contains("percent") ? tag.getInt("percent") : setting(name, first), 0, 100);
            rejoin();
        }
    }

    /** Lets part of what a pipe carries through. */
    static final class Valve extends Adjusted {
        private final Bus bus;

        Valve(BlockPos pos, BlockState state, Bus bus) {
            super(pos, state, "open", 100);
            this.bus = bus;
        }

        @Override public Pipe pipe(Bus bus) { return bus == this.bus ? new Pipe(FLOW * percent() / 100, false) : null; }

        @Override
        void adjusted() {
            super.adjusted();
            rejoin();
        }

        @Override
        public void onLoad() {
            super.onLoad();
            if (level instanceof ServerLevel) active(percent() > 0);
        }

        @Override public String reading() { return percent() == 0 ? "shut" : percent() + "% open, up to " + liters(FLOW * part()); }
    }

    /** Lets steam out into the open. It only takes what nothing else wants. */
    static final class Vent extends Adjusted {
        private long gone;

        Vent(BlockPos pos, BlockState state) { super(pos, state, "open", 0); }

        @Override public PowerSpec flow(String port) { return PowerSpec.load(FLOW * percent() / 100, -1); }

        @Override
        public void flowed(String port, PowerResult result) {
            gone = result.received();
            if (gone == 0) return;
            Vec3 way = Vec3.atLowerCornerOf(front(this).getNormal());
            puff(level, worldPosition.getCenter().add(way.scale(0.55)), way, 1 + (int) (gone / 700));
            if (level.getGameTime() % 10 == 0) hiss(level, worldPosition, 0.5f);
        }

        @Override protected String state() { return report.of(() -> percent() + " " + Math.round(Steam.liters(gone))); }
        @Override public String reading() { return percent() + "% open, lets out " + liters(gone); }
    }

    /** The way that something on a wall, a floor or a ceiling points. */
    static Direction front(MachineBlockEntity machine) {
        BlockState state = machine.getBlockState();
        return switch (state.getValue(MachineBlock.Mounted.FACE)) {
            case WALL -> state.getValue(MachineBlock.Facing.FACING);
            case FLOOR -> Direction.UP;
            case CEILING -> Direction.DOWN;
        };
    }

    /** Moves water from its back to its front and puts it under pressure. If it stands in water or beside it, that is where it takes it from. */
    static final class Pump extends Adjusted {
        /** At full speed, in milliwatts. */
        private static final long DEMAND = 100_000;
        private static final int LOOK_TICKS = 20;
        private double share;
        private long inside, moved;
        private boolean wet;

        Pump(BlockPos pos, BlockState state) { super(pos, state, "speed", 100); }

        private long rate() { return Math.round(FLOW * part() * share); }

        @Override public PowerSpec power(String port) { return port.equals("power") && percent() > 0 ? PowerSpec.load(DEMAND * percent() / 100, 1) : PowerSpec.NONE; }

        @Override
        public void powered(String port, PowerResult result) { if (port.equals("power")) share = percent() == 0 ? 0 : (double) result.received() / (DEMAND * percent() / 100); }

        @Override
        protected void run(Outbox outbox) {
            if (level.getGameTime() % LOOK_TICKS == 0) {
                wet = Arrays.stream(Direction.values()).anyMatch(side -> side != front(this) && level.getFluidState(worldPosition.relative(side)).is(FluidTags.WATER) && level.getFluidState(worldPosition.relative(side)).isSource());
                active(rate() > 0);
            }
            if (wet) inside = Math.max(inside, rate());
        }

        @Override public PowerSpec flow(String port) { return port.equals("in") ? PowerSpec.load(Math.max(0, rate() - inside), 0) : PowerSpec.source(Math.min(inside, rate())).underPressure(); }

        @Override
        public void flowed(String port, PowerResult result) {
            inside += result.received() - result.supplied();
            if (port.equals("out")) moved = result.supplied();
        }

        /** Empty lights do not count as on, so it says itself whether it runs. */
        @Override void adjusted() {}
        @Override protected String state() { return report.of(() -> percent() + " " + Math.round(Steam.liters(moved))); }
        @Override public String reading() { return (share == 0 && percent() > 0 ? "no power" : percent() + "% speed") + ", moves " + liters(moved) + (wet ? ", in water" : ""); }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putLong("inside", inside);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            inside = Math.clamp(tag.getLong("inside"), 0, FLOW);
        }
    }

    static final class TankBlock extends MachineBlock.Facing {
        static final int MARKS = 4;
        static final IntegerProperty FILL = IntegerProperty.create("fill", 0, MARKS);

        TankBlock(Properties properties, Port... ports) {
            super(properties, Tank::new, new AABB(0, 0, 0, 16, 16, 16), ports);
            registerDefaultState(defaultBlockState().setValue(FILL, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(FILL);
        }
    }

    /** Holds water. Tanks that touch are one. */
    static final class Tank extends MachineBlockEntity {
        private static final long BUCKET = 1_000_000, MOST = 16 * BUCKET;
        private static final long FAST = 2 * FLOW;
        private long inside;

        Tank(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public Set<String> settingNames() { return Set.of(NAME, "fill"); }
        @Override public Pipe pipe(Bus bus) { return bus == Bus.WATER ? Pipe.vessel() : null; }
        @Override public PowerSpec flow(String port) { return PowerSpec.battery(Math.min(inside, FAST), Math.min(MOST - inside, FAST)); }

        @Override
        public void flowed(String port, PowerResult result) {
            if (result.charged() != 0) fill(inside + result.charged());
        }

        private void fill(long to) {
            inside = Math.clamp(to, 0, MOST);
            changed();
            int marks = (int) Math.ceilDiv(inside * TankBlock.MARKS, MOST);
            if (getBlockState().getValue(TankBlock.FILL) != marks) level.setBlock(worldPosition, getBlockState().setValue(TankBlock.FILL, marks), Block.UPDATE_CLIENTS);
        }

        @Override
        public void onLoad() {
            super.onLoad();
            if (level instanceof ServerLevel) fill(inside);
        }

        @Override public boolean accepts(ItemStack stack) { return stack.is(Items.WATER_BUCKET) && inside <= MOST - BUCKET || stack.is(Items.BUCKET) && inside >= BUCKET; }

        @Override
        public void insert(Player player, ItemStack stack) {
            boolean in = stack.is(Items.WATER_BUCKET);
            fill(inside + (in ? BUCKET : -BUCKET));
            level.playSound(null, worldPosition, in ? SoundEvents.BUCKET_EMPTY : SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1, 1);
            player.setItemInHand(player.getUsedItemHand(), ItemUtils.createFilledResult(stack, player, new ItemStack(in ? Items.BUCKET : Items.WATER_BUCKET)));
        }

        @Override protected String state() { return String.valueOf(inside * 100 / MOST); }
        @Override public String reading() { return String.format(Locale.ROOT, "%,d of %,d L", inside / 1000, MOST / 1000); }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putLong("inside", inside);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            inside = tag.contains("inside") ? Math.clamp(tag.getLong("inside"), 0, MOST) : Math.clamp(setting("fill", 0), 0, 100) * (MOST / 100);
        }
    }
}
