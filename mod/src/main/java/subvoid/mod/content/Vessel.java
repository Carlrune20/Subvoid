package subvoid.mod.content;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Port;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.sim.steam.Core;
import subvoid.sim.steam.Fuel;
import subvoid.sim.steam.Pool;
import subvoid.sim.steam.Steam;

/**
 * A reactor that people build out of blocks: fuel stands in a pool of water, control rods hang between it, and hot water goes out through the wall. An
 * outlet in the wall does the reckoning for the whole pool. {@link Fuel} and {@link Pool} have the rules.
 */
final class Vessel {
    private static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    /** Tells clients, but does not make the water flow. */
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    /** Milliliters in a block of water, which a bucket holds. */
    private static final double BLOCK = 1_000_000;

    private Vessel() {}

    private static boolean wet(Level level, BlockPos pos) {
        FluidState fluid = level.getFluidState(pos);
        return fluid.is(FluidTags.WATER) && fluid.isSource();
    }

    private static BlockState placed(BlockState state, BlockPlaceContext context) { return state.setValue(WATERLOGGED, context.getLevel().getFluidState(context.getClickedPos()).isSourceOfType(Fluids.WATER)); }

    private static FluidState fluid(BlockState state) { return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : Fluids.EMPTY.defaultFluidState(); }

    /** A control rod, or the frame that joins some of them. They stand and move in water. */
    static final class RodBlock extends Block implements SimpleWaterloggedBlock {
        private final VoxelShape shape;

        RodBlock(Properties properties, VoxelShape shape) {
            super(properties);
            this.shape = shape;
            registerDefaultState(stateDefinition.any().setValue(WATERLOGGED, false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(WATERLOGGED); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return placed(defaultBlockState(), context); }
        @Override protected FluidState getFluidState(BlockState state) { return fluid(state); }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return shape; }

        @Override
        protected BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
            return state;
        }
    }

    /** Holds up to four fuel rods. */
    static final class AssemblyBlock extends MachineBlock implements SimpleWaterloggedBlock {
        static final int PLACES = 4;
        static final IntegerProperty RODS = IntegerProperty.create("rods", 0, PLACES);
        private static final VoxelShape SHAPE = box(1, 0, 1, 15, 16, 15);

        AssemblyBlock(Properties properties) {
            super(properties, Bundle::new);
            registerDefaultState(stateDefinition.any().setValue(RODS, 0).setValue(ACTIVE, false).setValue(WATERLOGGED, false));
        }

        @Override public List<Port> ports(BlockState state) { return List.of(); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(RODS, ACTIVE, WATERLOGGED); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return placed(defaultBlockState(), context); }
        @Override protected FluidState getFluidState(BlockState state) { return fluid(state); }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }

        @Override
        protected BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
            return state;
        }
    }

    /** The rods in one block of fuel, and how hot they are. The outlet of the pool works it out. */
    static final class Bundle extends MachineBlockEntity {
        private static final int LOOK_TICKS = 20;
        private final NonNullList<ItemStack> rods = NonNullList.withSize(AssemblyBlock.PLACES, ItemStack.EMPTY);
        private final Fuel fuel = new Fuel();
        private double heat, burnt;
        private long seen;

        Bundle(BlockPos pos, BlockState state) { super(pos, state); }

        /** Share of its places with fuel that still works. */
        double part() { return rods.stream().filter(rod -> rod.is(Content.FUEL_ROD)).count() / (double) AssemblyBlock.PLACES; }

        private int count() { return (int) rods.stream().filter(rod -> !rod.isEmpty()).count(); }

        double temperature() { return fuel.temperature(); }

        /** One tick. Returns the heat that goes into the water, in watts. */
        double react(double links, int sides, double water) {
            heat = Fuel.heat(part(), links);
            double given = fuel.tick(heat, sides, water);
            seen = level.getGameTime();
            burnt += heat / Fuel.heat(1, 3);
            double each = (double) Core.LIFE / Content.FUEL_ROD.get().getDefaultInstance().getMaxDamage();
            if (burnt >= each) {
                burnt -= each;
                for (int i = 0; i < rods.size(); i++) if (rods.get(i).is(Content.FUEL_ROD)) {
                    rods.get(i).setDamageValue(rods.get(i).getDamageValue() + 1);
                    if (rods.get(i).getDamageValue() >= rods.get(i).getMaxDamage()) rods.set(i, Content.SPENT_FUEL_ROD.toStack());
                }
            }
            if (heat > 0 || temperature() > Fuel.COLD) changed();
            return given;
        }

        @Override
        protected void run(Outbox outbox) {
            if (level.getGameTime() % LOOK_TICKS != 0) return;
            // It cools down in its pool only
            if (level.getGameTime() - seen > LOOK_TICKS) heat = 0;
            show();
        }

        private void show() {
            BlockState state = getBlockState().setValue(AssemblyBlock.RODS, count()).setValue(MachineBlock.ACTIVE, heat > 5);
            if (state != getBlockState()) level.setBlock(worldPosition, state, QUIET);
        }

        @Override public Set<String> settingNames() { return Set.of("rods"); }
        @Override public boolean accepts(ItemStack stack) { return (stack.is(Content.FUEL_ROD) || stack.is(Content.SPENT_FUEL_ROD)) && count() < rods.size(); }

        @Override
        public void insert(Player player, ItemStack stack) {
            rods.set(rods.indexOf(ItemStack.EMPTY), stack.copyWithCount(1));
            stack.consume(1, player);
            moved();
        }

        /** Takes the last one out, a spent one first. */
        @Override
        public void use(Player player) {
            int at = -1;
            for (int i = 0; i < rods.size(); i++) if (!rods.get(i).isEmpty() && (at < 0 || !rods.get(at).is(Content.SPENT_FUEL_ROD))) at = i;
            if (at < 0) return;
            player.getInventory().placeItemBackInInventory(rods.set(at, ItemStack.EMPTY));
            moved();
        }

        @Override public boolean usable() { return getBlockState().getValue(AssemblyBlock.RODS) > 0; }

        private void moved() {
            level.playSound(null, worldPosition, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.6f, 1.2f);
            changed();
            show();
        }

        @Override protected String state() { return null; }
        @Override public String reading() { return String.format(Locale.ROOT, "%.0f degrees, %,.0f W, %d of %d rods", temperature(), heat, count(), rods.size()) + (temperature() > Fuel.DRY_OUT ? ", TOO HOT" : ""); }
        @Override protected void broken() { Containers.dropContents(level, worldPosition, rods); }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            ContainerHelper.saveAllItems(tag, rods, registries);
            tag.putDouble("temperature", fuel.temperature());
            tag.putDouble("decay", fuel.decay());
            tag.putDouble("burnt", burnt);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            rods.clear();
            if (tag.contains("temperature")) ContainerHelper.loadAllItems(tag, rods, registries);
            else for (int i = 0; i < Math.clamp(setting("rods", 0), 0, rods.size()); i++) rods.set(i, Content.FUEL_ROD.toStack());
            fuel.set(tag.contains("temperature") ? tag.getDouble("temperature") : Fuel.COLD, tag.getDouble("decay"));
            burnt = tag.getDouble("burnt");
        }
    }

    /** An opening in the wall of a pool. Its front looks away from the water. */
    abstract static class Nozzle extends MachineBlockEntity {
        static final double HOLDS = 2 * Plumbing.FLOW;
        double inside;

        Nozzle(BlockPos pos, BlockState state) { super(pos, state); }

        final BlockPos behind() { return worldPosition.relative(getBlockState().getValue(MachineBlock.Facing.FACING).getOpposite()); }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putDouble("inside", inside);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            inside = Math.clamp(tag.getDouble("inside"), 0, HOLDS);
        }
    }

    /** Takes cold water from a pump. */
    static final class Inlet extends Nozzle {
        private double moved;

        Inlet(BlockPos pos, BlockState state) { super(pos, state); }

        @Override public PowerSpec flow(String port) { return PowerSpec.load((long) Math.min(Plumbing.FLOW, HOLDS - inside), 0).underPressure(); }

        @Override
        public void flowed(String port, PowerResult result) {
            moved = result.received();
            inside += moved;
            if (moved > 0) changed();
        }

        @Override protected String state() { return null; }
        @Override public String reading() { return "takes in " + Plumbing.liters(moved); }
    }

    /** Lets hot water out. The first one of each pool looks after all the fuel in it. */
    static final class Outlet extends Nozzle {
        private static final int LOOK_TICKS = 20, ALARM_TICKS = 20, MOST = 2048;
        private static final float BLAST = 5;
        private final Report report = new Report(this);
        private final Pool pool = new Pool();
        /** Places in the pool that its water has boiled away from. */
        private final Set<BlockPos> dry = new LinkedHashSet<>();
        private List<BlockPos> water = List.of(), bundles = List.of();
        private List<Inlet> inlets = List.of();
        private List<Outlet> outlets = List.of();
        private AABB around;
        private @Nullable BlockPos first;
        private String trouble = "";
        private double hottest = Fuel.COLD, heat, refill, moved;

        Outlet(BlockPos pos, BlockState state) { super(pos, state); }

        private boolean leading() { return worldPosition.equals(first); }

        private boolean belongs(BlockPos pos) {
            BlockState state = level.getBlockState(pos);
            return wet(level, pos) || state.is(Content.FUEL_ASSEMBLY) || state.is(Content.CONTROL_ROD) || state.is(Content.ROD_FRAME) || dry.contains(pos) && state.isAir();
        }

        /** Finds everything in the pool, and all openings in its wall. */
        private void look() {
            Set<BlockPos> seen = new LinkedHashSet<>(), walls = new LinkedHashSet<>();
            ArrayDeque<BlockPos> open = new ArrayDeque<>();
            if (belongs(behind())) {
                seen.add(behind());
                open.add(behind());
            }
            while (!open.isEmpty() && seen.size() <= MOST) {
                BlockPos at = open.poll();
                for (Direction side : Direction.values()) {
                    BlockPos next = at.relative(side);
                    if (seen.contains(next) || !level.isLoaded(next)) continue;
                    if (belongs(next)) {
                        seen.add(next);
                        open.add(next);
                    } else walls.add(next);
                }
            }
            trouble = seen.isEmpty() ? "no water behind it" : seen.size() > MOST ? "its pool is too big" : "";
            if (!trouble.isEmpty()) seen.clear();
            List<Nozzle> nozzles = walls.stream().map(level::getBlockEntity).filter(Nozzle.class::isInstance).map(Nozzle.class::cast).filter(nozzle -> seen.contains(nozzle.behind())).toList();
            inlets = nozzles.stream().filter(Inlet.class::isInstance).map(Inlet.class::cast).toList();
            outlets = nozzles.stream().filter(Outlet.class::isInstance).map(Outlet.class::cast).sorted(Comparator.comparing(MachineBlockEntity::getBlockPos)).toList();
            BlockPos before = first;
            first = outlets.isEmpty() ? worldPosition : outlets.getFirst().worldPosition;
            // Another one takes over what it knows
            if (before != null && worldPosition.equals(before) && !leading()) {
                outlets.getFirst().pool.set(pool.temperature());
                outlets.getFirst().dry.addAll(dry);
                dry.clear();
            }
            water = seen.stream().filter(pos -> wet(level, pos)).toList();
            bundles = seen.stream().filter(pos -> level.getBlockState(pos).is(Content.FUEL_ASSEMBLY)).toList();
            around = bundles.stream().map(AABB::new).reduce(AABB::minmax).orElse(new AABB(worldPosition)).inflate(1);
        }

        /** How much of each block is filled by control rods, also by those on the move. */
        private Map<BlockPos, Double> rods() {
            Map<BlockPos, Double> all = new HashMap<>();
            for (Moving moving : level.getEntitiesOfClass(Moving.class, around)) moving.eachBlock((at, state, look) -> {
                if (!state.is(Content.CONTROL_ROD)) return;
                BlockPos column = moving.origin().offset(at);
                double low = moving.along() + at.getY();
                int floor = (int) Math.floor(low);
                all.merge(column.atY(floor), floor + 1 - low, Double::sum);
                all.merge(column.atY(floor + 1), low - floor, Double::sum);
            });
            return all;
        }

        @Override
        protected void run(Outbox outbox) {
            long time = level.getGameTime();
            if (first == null || time % LOOK_TICKS == 0) look();
            if (!leading()) return;
            Map<BlockPos, Double> rods = rods();
            Map<BlockPos, Bundle> fuel = new HashMap<>();
            for (BlockPos at : bundles) if (level.getBlockEntity(at) instanceof Bundle bundle) fuel.put(at, bundle);
            double given = 0;
            heat = 0;
            hottest = Fuel.COLD;
            for (Map.Entry<BlockPos, Bundle> each : fuel.entrySet()) {
                double links = 0;
                int sides = 0;
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    BlockPos gap = each.getKey().relative(side);
                    if (!wet(level, gap)) continue;
                    sides++;
                    Bundle other = fuel.get(gap.relative(side));
                    if (other != null && !level.getBlockState(gap).is(Content.FUEL_ASSEMBLY)) links += other.part() * (1 - (level.getBlockState(gap).is(Content.CONTROL_ROD) ? 1 : Math.min(1, rods.getOrDefault(gap, 0.0))));
                }
                given += each.getValue().react(links, sides, pool.temperature());
                heat += each.getValue().heat;
                hottest = Math.max(hottest, each.getValue().temperature());
                if (sides > 0 && each.getValue().heat > 5 && level.random.nextInt(8) == 0) bubble(each.getKey());
            }
            int away = pool.tick(given, exchange(), water.size());
            for (int i = 0; i < away; i++) boil();
            fill();
            changed();
            if (time % Machines.TICKS == 0) active(heat > 5);
            if (hottest > Fuel.ALARM && time % ALARM_TICKS == 0) level.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 4, hottest > (Fuel.ALARM + Fuel.MELTS) / 2 ? 1.6f : 1);
            if (hottest > Fuel.MELTS) melt(fuel);
        }

        /** Swaps cold water for hot water, and returns how much. */
        private double exchange() {
            double cold = inlets.stream().mapToDouble(inlet -> inlet.inside).sum(), room = outlets.stream().mapToDouble(outlet -> HOLDS - outlet.inside).sum();
            double much = Math.min(Math.min(cold, room), Plumbing.FLOW * pool.gives() * Math.min(inlets.size(), outlets.size()));
            if (much <= 0) return 0;
            for (Inlet inlet : inlets) inlet.inside -= much * inlet.inside / cold;
            for (Outlet outlet : outlets) outlet.inside += much * (HOLDS - outlet.inside) / room;
            return much;
        }

        private void bubble(BlockPos at) { ((ServerLevel) level).sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 1, 0.4, 0.2, 0.4, 0.02); }

        /** The highest block of water turns into steam. */
        private void boil() {
            BlockPos top = water.stream().filter(pos -> wet(level, pos)).max(Comparator.comparingInt(BlockPos::getY)).orElse(null);
            if (top == null) return;
            BlockState state = level.getBlockState(top);
            level.setBlock(top, state.hasProperty(WATERLOGGED) ? state.setValue(WATERLOGGED, false) : Blocks.AIR.defaultBlockState(), QUIET);
            water = water.stream().filter(pos -> !pos.equals(top)).toList();
            dry.add(top);
            Plumbing.puff(level, top.getCenter(), new Vec3(0, 1, 0), 10);
            Plumbing.hiss(level, top, 0.8f);
        }

        /** Water that comes in fills up what has boiled away, from below. */
        private void fill() {
            if (dry.isEmpty()) return;
            for (Inlet inlet : inlets) {
                refill += inlet.inside;
                inlet.inside = 0;
            }
            if (refill < BLOCK) return;
            refill -= BLOCK;
            BlockPos low = dry.stream().min(Comparator.comparingInt(BlockPos::getY)).orElseThrow();
            dry.remove(low);
            BlockState state = level.getBlockState(low);
            if (state.hasProperty(WATERLOGGED)) level.setBlock(low, state.setValue(WATERLOGGED, true), QUIET);
            else if (state.isAir()) level.setBlock(low, Blocks.WATER.defaultBlockState(), QUIET);
        }

        /** All its water goes up in steam at once, and takes the fuel and what stands close by with it. Some of the fuel stays behind, molten. */
        private void melt(Map<BlockPos, Bundle> fuel) {
            ServerLevel server = (ServerLevel) level;
            Vec3 center = around.getCenter();
            for (BlockPos pos : water) {
                BlockState state = level.getBlockState(pos);
                level.setBlock(pos, state.hasProperty(WATERLOGGED) ? state.setValue(WATERLOGGED, false) : Blocks.AIR.defaultBlockState(), QUIET);
            }
            int low = fuel.keySet().stream().mapToInt(BlockPos::getY).min().orElse(0);
            fuel.forEach((pos, bundle) -> {
                bundle.rods.clear();
                level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            });
            server.explode(null, center.x, center.y, center.z, BLAST, true, Level.ExplosionInteraction.BLOCK);
            fuel.keySet().stream().filter(pos -> pos.getY() == low && level.getBlockState(pos).canBeReplaced()).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.MAGMA_BLOCK.defaultBlockState()));
            dry.clear();
            pool.set(Pool.COLD);
        }

        @Override public PowerSpec flow(String port) { return PowerSpec.source((long) Math.min(Plumbing.FLOW, inside)); }

        @Override
        public void flowed(String port, PowerResult result) {
            moved = result.supplied();
            inside -= moved;
        }

        private Outlet leader() { return first != null && level.getBlockEntity(first) instanceof Outlet outlet ? outlet : this; }

        /** Degrees of the hottest fuel and of the water, watts of heat, and how much of the water is there, in percent. */
        @Override
        protected String state() {
            return report.of(() -> {
                Outlet all = leader();
                return String.format(Locale.ROOT, "%.0f %.0f %.0f %d", all.hottest, all.pool.temperature(), all.heat, all.full());
            });
        }

        private int full() { return water.isEmpty() ? 0 : 100 * water.size() / (water.size() + dry.size()); }

        @Override
        public String reading() {
            Outlet all = leader();
            if (!trouble.isEmpty()) return trouble;
            return String.format(Locale.ROOT, "fuel at %.0f degrees, water at %.0f, %,.0f W of heat, lets out %s", all.hottest, all.pool.temperature(), all.heat, Plumbing.liters(moved)) + (all.dry.isEmpty() ? "" : ", water " + all.full() + "%") + (all.inlets.isEmpty() ? ", no inlet" : "") + (all.hottest > Fuel.DRY_OUT ? ", TOO HOT" : "");
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putDouble("water", pool.temperature());
            tag.putDouble("refill", refill);
            tag.putLongArray("dry", dry.stream().mapToLong(pos -> pos.subtract(worldPosition).asLong()).toArray());
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            pool.set(tag.contains("water") ? tag.getDouble("water") : Pool.COLD);
            refill = tag.getDouble("refill");
            dry.clear();
            Arrays.stream(tag.getLongArray("dry")).mapToObj(BlockPos::of).map(worldPosition::offset).forEach(dry::add);
        }
    }

    /** Hot water from a reactor boils other water, which is what goes to the turbines. The two never mix. */
    static final class SteamGenerator extends MachineBlockEntity {
        private static final double WATER = 500_000, ROOM = 500_000, HOLDS = 2 * Plumbing.FLOW;
        private final Report report = new Report(this);
        private double hot, cold, water, steam, boiled;

        SteamGenerator(BlockPos pos, BlockState state) { super(pos, state); }

        @Override
        protected void run(Outbox outbox) {
            boiled = Math.max(0, Math.min(Math.min(hot, HOLDS - cold), Math.min(water, ROOM - steam)));
            hot -= boiled;
            cold += boiled;
            water -= boiled;
            steam += boiled;
            if (boiled > 0) changed();
            if (level.getGameTime() % Machines.TICKS == 0) active(boiled > 1);
        }

        @Override
        public PowerSpec flow(String port) {
            return switch (port) {
                case "hot" -> PowerSpec.load((long) Math.min(Plumbing.FLOW, HOLDS - hot), 0);
                case "cooled" -> PowerSpec.source((long) Math.min(Plumbing.FLOW, cold));
                case "water" -> PowerSpec.load((long) (WATER - water), 0).underPressure();
                default -> PowerSpec.source((long) steam);
            };
        }

        @Override
        public void flowed(String port, PowerResult result) {
            switch (port) {
                case "hot" -> hot += result.received();
                case "cooled" -> cold -= result.supplied();
                case "water" -> water += result.received();
                default -> steam -= result.supplied();
            }
        }

        @Override public Set<String> settingNames() { return Set.of(NAME, "water"); }

        /** Liters of steam a second, and steam and water in percent. */
        @Override protected String state() { return report.of(() -> String.format(Locale.ROOT, "%.0f %.0f %.0f", Steam.liters(boiled), 100 * steam / ROOM, 100 * water / WATER)); }
        @Override public String reading() { return String.format(Locale.ROOT, "boils %s, water %.0f%%, steam %.0f%%", Plumbing.liters(boiled), 100 * water / WATER, 100 * steam / ROOM) + (hot < 1 ? ", no hot water" : ""); }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putDouble("hot", hot);
            tag.putDouble("cold", cold);
            tag.putDouble("liters", water);
            tag.putDouble("steam", steam);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            hot = Math.clamp(tag.getDouble("hot"), 0, HOLDS);
            cold = Math.clamp(tag.getDouble("cold"), 0, HOLDS);
            water = tag.contains("liters") ? Math.clamp(tag.getDouble("liters"), 0, WATER) : WATER * Math.clamp(setting("water", 0), 0, 100) / 100;
            steam = Math.clamp(tag.getDouble("steam"), 0, ROOM);
        }
    }
}
