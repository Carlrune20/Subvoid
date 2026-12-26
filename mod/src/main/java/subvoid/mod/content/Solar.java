package subvoid.mod.content;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Frame;
import subvoid.api.Port;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.mod.arms.MeleeItem;
import subvoid.mod.sky.Skies;
import subvoid.sim.sky.Sun;

/** Power from the sun: a table of panels that turns on a foot, and a sensor that knows where the sun is. */
public final class Solar {
    /** Panels on a table, side by side and one above the other. */
    public static final int WIDE = 3, HIGH = 2, PLACES = WIDE * HIGH;
    /** The side of a panel, and how high above the floor the middle of the table is, in pixels. */
    public static final double PANEL = 15, MIDDLE = 27.5;
    private static final int LOOK_TICKS = 20;

    private Solar() {}

    /** The machine in a place, also if only its table is there. */
    static @Nullable MachineBlockEntity at(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return level.getBlockEntity(state.getBlock() instanceof Table ? Table.foot(state, pos) : pos) instanceof MachineBlockEntity machine ? machine : null;
    }

    private static String whole(double degrees) { return String.valueOf(Math.round(degrees) % 360); }

    /** Turns the table by itself, by hand or as a computer says. It needs no power for that. */
    public static final class Array extends Machines.Lasting {
        private static final long PEAK = 50_000;
        /** Degrees a tick, and for a click. */
        private static final double SPEED = 0.6;
        private static final int CLICK = 15;
        /** How far a shadow can reach, in blocks. */
        private static final double FAR = 48;
        /** For time that nobody saw: how many moments to look at, and how strong the sun usually is. */
        private static final int MOMENTS = 24;
        private static final double USUAL = 0.75;

        private int panels;
        /** It began to turn from one bearing to the other at that time of the world. */
        private double from = 180, goal = 180;
        private long since;
        /** What it can give now, and what it gave on average while it was away, in milliwatts. */
        private long output, away;
        private long supplied;
        private double lit;
        private String told = "";

        Array(BlockPos pos, BlockState state) { super(pos, state); }

        public int panels() { return panels; }

        /** Where its table looks, in degrees from north over east. */
        public double bearing(double time) {
            double way = Sun.turn(from, goal), gone = Math.max(0, time - since) * SPEED;
            return (from + Math.copySign(Math.min(Math.abs(way), gone), way) + 360) % 360;
        }

        private double bearing() { return bearing(level.getGameTime()); }

        private void turn(double to) {
            from = bearing();
            since = level.getGameTime();
            goal = to;
            changed();
            sync();
        }

        // People and computers

        @Override public boolean usable() { return true; }

        @Override
        public void use(Player player) {
            double to = (Math.rint(goal / CLICK) * CLICK + (player.isSecondaryUseActive() ? -CLICK : CLICK) + 360) % 360;
            turn(to);
            player.displayClientMessage(Component.translatable("subvoid.solar.turns", whole(to)), true);
        }

        /** A bearing. A wall switch only says 0 or 1, which means nothing here. */
        @Override
        public void receive(String port, Frame frame) {
            if (!frame.topic().equals(Frame.SET) || !frame.body().matches("[0-9]{1,3}")) return;
            int to = Integer.parseInt(frame.body());
            if (to > 1 && to <= 360 && to % 360 != goal) turn(to % 360);
        }

        @Override public boolean accepts(ItemStack stack) { return stack.is(Content.SOLAR_PANEL) && panels < PLACES; }

        @Override
        public void insert(Player player, ItemStack stack) {
            stack.consume(1, player);
            panels(panels + 1);
        }

        /** Someone takes a panel off with a wrench. */
        private void take(Player player) {
            if (panels == 0) return;
            panels(panels - 1);
            player.getInventory().placeItemBackInInventory(Content.SOLAR_PANEL.toStack());
        }

        private void panels(int count) {
            panels = count;
            look();
            changed();
            sync();
        }

        @Override protected void broken() {
            Table.places(worldPosition).forEach((pos, state) -> { if (level.getBlockState(pos) == state) level.removeBlock(pos, false); });
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), Content.SOLAR_PANEL.toStack(panels));
        }

        // Light

        @Override
        protected void run(Outbox outbox) {
            if ((level.getGameTime() + worldPosition.hashCode()) % LOOK_TICKS != 0 && !told.isEmpty()) return;
            // Sites and commands only bring the foot
            Table.places(worldPosition).forEach((pos, state) -> { if (level.isLoaded(pos) && level.getBlockState(pos).isAir()) level.setBlock(pos, state, Block.UPDATE_CLIENTS); });
            look();
            told = whole(bearing()) + " " + output / 1000;
        }

        /** Whole watts, so that the wires have little to work out again. */
        private void look() {
            Sun.Way sun = Skies.sun(level.getTimeOfDay(1));
            lit = panels == 0 || sun.y() <= 0 ? 0 : IntStream.range(0, panels).filter(place -> sees(place, sun)).count() / (double) panels;
            output = Math.round(panels * PEAK * Skies.sunlight(level) * Sun.light(sun, bearing(), lit) / 1000) * 1000;
            active(output > 0);
        }

        /** Whether nothing stands between a panel and the sun. */
        private boolean sees(int place, Sun.Way sun) {
            Sun.Way out = Sun.facing(bearing());
            double turned = Math.toRadians(bearing()), across = (place % WIDE - (WIDE - 1) / 2.0) * PANEL / 16, up = ((HIGH - 1) / 2.0 - place / WIDE) * PANEL / 16;
            // Up along the table, and to the right of someone who looks the way it does
            Vec3 rise = new Vec3(-Math.sin(turned) * Math.cos(Sun.LEAN), Math.sin(Sun.LEAN), Math.cos(turned) * Math.cos(Sun.LEAN)), side = new Vec3(Math.cos(turned), 0, Math.sin(turned));
            Vec3 start = Vec3.atBottomCenterOf(worldPosition).add(0, MIDDLE / 16, 0).add(side.scale(across)).add(rise.scale(up)).add(out.x() * 0.1, out.y() * 0.1, out.z() * 0.1);
            Vec3 end = start.add(sun.x() * FAR, sun.y() * FAR, sun.z() * FAR);
            return BlockGetter.traverseBlocks(start, end, level, (world, pos) -> {
                if (!world.isLoaded(pos)) return null;
                BlockState state = world.getBlockState(pos);
                boolean table = state.getBlock() instanceof Table;
                if (state.isAir() || !table && state.getLightBlock(world, pos) == 0 || pos.equals(worldPosition) || table && Table.foot(state, pos).equals(worldPosition)) return null;
                return state.getShape(world, pos).clip(start, end, pos) == null ? null : false;
            }, world -> true);
        }

        /** Nobody was here to see the sun go by. This takes the times that passed, a usual sky and the bearing that the table has now. */
        @Override
        public void onLoad() {
            super.onLoad();
            if (owed() == 0) return;
            double light = 0, now = level.getDayTime();
            for (int i = 0; i < MOMENTS; i++) light += Sun.light(Skies.sun(level.dimensionType().timeOfDay((long) (now - owed() * (i + 0.5) / MOMENTS))), goal, 1) / MOMENTS;
            away = Math.round(panels * PEAK * USUAL * light / 1000) * 1000;
        }

        @Override public PowerSpec power(String port) { return port.equals("power") ? PowerSpec.source(owed() > 0 ? away : output) : PowerSpec.NONE; }
        @Override public void powered(String port, PowerResult result) { if (port.equals("power")) supplied = result.supplied(); }

        @Override protected String state() { return told; }

        @Override
        public String reading() {
            Sun.Way sun = Skies.sun(level.getTimeOfDay(1));
            if (panels == 0) return "no panels, faces " + whole(bearing()) + " degrees";
            String sky = sun.y() <= 0 ? "night" : "sun at " + whole(sun.bearing()) + (lit == 1 ? "" : lit == 0 ? ", in the shade" : ", partly in the shade");
            return Machines.watts(supplied) + " of " + Machines.watts(output) + ", " + panels + (panels == 1 ? " panel" : " panels") + ", faces " + whole(bearing()) + ", " + sky;
        }

        // Saving

        @Override public Set<String> settingNames() { return Set.of(NAME, "panels", "bearing"); }

        private void write(CompoundTag tag) {
            tag.putInt("panels", panels);
            tag.putDouble("from", from);
            tag.putDouble("goal", goal);
            tag.putLong("since", since);
        }

        private void read(CompoundTag tag) {
            panels = Math.clamp(tag.getInt("panels"), 0, PLACES);
            from = tag.getDouble("from");
            goal = tag.getDouble("goal");
            since = tag.getLong("since");
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            write(tag);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            if (tag.contains("panels")) read(tag);
            else {
                panels = Math.clamp(setting("panels", 0), 0, PLACES);
                from = goal = Math.floorMod(setting("bearing", 180), 360);
            }
        }

        @Override protected void writeClient(CompoundTag tag) { write(tag); }
        @Override protected void readClient(CompoundTag tag) { read(tag); }
    }

    /** The foot of a table, which needs free space above it. */
    static final class ArrayBlock extends MachineBlock.Facing {
        ArrayBlock(Properties properties, Port... ports) { super(properties, Array::new, new AABB(1, 0, 1, 15, 16, 15), ports); }

        @Override
        public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
            Level level = context.getLevel();
            boolean free = Table.places(context.getClickedPos()).keySet().stream().allMatch(pos -> level.isInWorldBounds(pos) && level.getBlockState(pos).canBeReplaced());
            if (!free && level.isClientSide && context.getPlayer() != null) context.getPlayer().displayClientMessage(Component.translatable("subvoid.solar.room"), true);
            return free ? super.getStateForPlacement(context) : null;
        }

        @Override
        protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState before, boolean moved) {
            super.onPlace(state, level, pos, before, moved);
            if (!before.is(this)) Table.places(pos).forEach((at, part) -> { if (level.getBlockState(at).canBeReplaced()) level.setBlock(at, part, Block.UPDATE_ALL); });
        }
    }

    /** The space that a table turns in. It cannot be seen, and is as solid as what is drawn there. */
    public static final class Table extends Block {
        private static final IntegerProperty X = IntegerProperty.create("x", 0, 2), Y = IntegerProperty.create("y", 0, 1), Z = IntegerProperty.create("z", 0, 2);
        /** Shapes are made of columns this wide in pixels, for bearings this far apart. */
        private static final int COLUMN = 4, STEP = 5;
        private static final double THICK = 2.5;
        /** What is left to hit if the foot is gone. */
        private static final VoxelShape LOST = box(6, 6, 6, 10, 10, 10);
        private static final Map<Integer, VoxelShape> SHAPES = new ConcurrentHashMap<>();

        Table(Properties properties) { super(properties.noOcclusion().dynamicShape().noLootTable().pushReaction(PushReaction.BLOCK)); }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(X, Y, Z); }

        /** All parts of a table by where they are. */
        static Map<BlockPos, BlockState> places(BlockPos foot) {
            Map<BlockPos, BlockState> all = new LinkedHashMap<>();
            for (int x = 0; x < 3; x++) for (int y = 0; y < 2; y++) for (int z = 0; z < 3; z++)
                all.put(foot.offset(x - 1, y + 1, z - 1), Content.SOLAR_TABLE.get().defaultBlockState().setValue(X, x).setValue(Y, y).setValue(Z, z));
            return all;
        }

        static BlockPos foot(BlockState state, BlockPos pos) { return pos.offset(1 - state.getValue(X), -1 - state.getValue(Y), 1 - state.getValue(Z)); }

        private static @Nullable Array array(BlockGetter level, BlockState state, BlockPos pos) { return level.getBlockEntity(foot(state, pos)) instanceof Array array ? array : null; }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            Array array = array(level, state, pos);
            if (array == null || array.getLevel() == null) return LOST;
            int turned = (int) Math.round(array.bearing() / STEP) % (360 / STEP);
            return SHAPES.computeIfAbsent(((turned * 3 + state.getValue(X)) * 2 + state.getValue(Y)) * 3 + state.getValue(Z), key -> shape(turned * STEP, state.getValue(X), state.getValue(Y), state.getValue(Z)));
        }

        /** The part of a leaning table that is in one of the blocks, as steps. */
        private static VoxelShape shape(double bearing, int x, int y, int z) {
            double cos = Math.cos(Math.toRadians(bearing)), sin = Math.sin(Math.toRadians(bearing)), wide = WIDE * PANEL / 2, deep = HIGH * PANEL / 2 * Math.cos(Sun.LEAN);
            VoxelShape shape = Shapes.empty();
            for (int i = 0; i < 16; i += COLUMN) for (int j = 0; j < 16; j += COLUMN) {
                double px = (x - 1) * 16 + i + COLUMN / 2.0 - 8, pz = (z - 1) * 16 + j + COLUMN / 2.0 - 8;
                // How far to the side, and how far to the front, where it is low
                double side = px * cos + pz * sin, front = px * sin - pz * cos;
                if (Math.abs(side) > wide || Math.abs(front) > deep) continue;
                double top = MIDDLE - 16 - y * 16 - front * Math.tan(Sun.LEAN) + THICK, bottom = Math.max(0, top - 2 * THICK);
                if (top > 0 && bottom < 16) shape = Shapes.or(shape, box(i, bottom, j, i + COLUMN, Math.min(16, top), j + COLUMN));
            }
            if (x == 1 && z == 1 && y == 0) shape = Shapes.or(shape, box(6, 0, 6, 10, 10, 10));
            return shape.optimize();
        }

        @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
        @Override protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) { return true; }
        @Override protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) { return 1; }
        @Override protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) { return Shapes.empty(); }
        @Override public ItemStack getCloneItemStack(BlockState state, HitResult hit, LevelReader level, BlockPos pos, Player player) { return Content.SOLAR_ARRAY.toStack(); }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            Array array = array(level, state, pos);
            if (array == null) return InteractionResult.PASS;
            if (!level.isClientSide) array.use(player);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            Array array = array(level, state, pos);
            boolean wrench = MeleeItem.wrench(stack);
            if (array == null || !wrench && !array.accepts(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide) {
                if (wrench) array.take(player);
                else array.insert(player, stack);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
            if (!level.isClientSide && player.isCreative() && array(level, state, pos) != null) level.destroyBlock(foot(state, pos), false, player);
            return super.playerWillDestroy(level, pos, state, player);
        }

        /** A table without one of its parts comes down. */
        @Override
        protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
            super.onRemove(state, level, pos, next, moved);
            if (!next.is(this) && array(level, state, pos) != null && level.getBlockState(foot(state, pos)).is(Content.SOLAR_ARRAY)) level.destroyBlock(foot(state, pos), true);
        }
    }

    /** Tells computers where the sun is and how bright it is. It runs on the light itself. */
    static final class Sensor extends MachineBlockEntity {
        /** Where the sun comes up. */
        private static final int EAST = 90;
        private String told = "";

        Sensor(BlockPos pos, BlockState state) { super(pos, state); }

        @Override
        protected void run(Outbox outbox) {
            if (level.getGameTime() % LOOK_TICKS != 0 && !told.isEmpty()) return;
            Sun.Way sun = Skies.sun(level.getTimeOfDay(1));
            boolean day = sun.y() > 0;
            told = (day ? whole(sun.bearing()) : EAST) + " " + (day ? Math.round(100 * Skies.sunlight(level)) : 0);
            active(day);
        }

        @Override protected String state() { return told; }

        @Override
        public String reading() {
            String[] both = told.split(" ");
            return active() ? "sun at " + both[0] + " degrees, " + both[1] + "% bright" : String.format(Locale.ROOT, "night, the sun comes up at %d degrees", EAST);
        }
    }
}
