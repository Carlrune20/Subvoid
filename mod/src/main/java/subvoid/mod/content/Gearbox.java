package subvoid.mod.content;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Bus;
import subvoid.api.Chain;
import subvoid.api.Flow;
import subvoid.api.Gear;
import subvoid.api.GearTrain;
import subvoid.api.Join;
import subvoid.api.Port;
import subvoid.api.RotationResult;
import subvoid.mod.Convert;

/**
 * An open gearbox that people fill themselves, first with shafts in the places they choose, and then with small gears on them. What is
 * in it decides how its ports turn each other.
 */
public abstract class Gearbox extends MachineBlockEntity implements Chained {
    /** Distance between two parallel shafts in here, in pixels. It makes the gears about a quarter the size of cogwheels. */
    public static final double SPACING = 4.3;

    /**
     * What someone points at.
     *
     * @param place for a shaft
     * @param gear where a gear is or would go
     */
    public record Pick(int place, int gear) {}

    private final Chains chains = new Chains();
    private final LooseGear[] gears;
    private final boolean[] shafts;
    private GearTrain train;
    private final Map<String, RotationResult> turning = new HashMap<>();
    private boolean loadChanged;
    private double[] torques, speeds = {};
    /** Shafts that only a chain reaches from outside. */
    private List<Port> inner = List.of();

    Gearbox(BlockPos pos, BlockState state, int places, int gears) {
        super(pos, state);
        this.gears = new LooseGear[gears];
        shafts = new boolean[places];
        torques = new double[gears];
    }

    /** How the ports turn each other with these gears. Those without teeth are left out. */
    abstract GearTrain train(Gear[] gears);

    abstract GearTrain.Layout parse(String text);

    /** Whether a gear fits here, beside those that are there. */
    abstract boolean room(Gear[] gears, int at, Gear.Size size);

    /** Which of the shafts that turn on their own carries a gear. */
    abstract int turns(int gear);

    /** The middle of a gear in pixels, with the block turned to face north. */
    abstract Vec3 middle(int gear);

    /** Whether the shaft in this place is part of the gearbox. */
    boolean fixed(int place) { return false; }

    /** The place whose shaft carries this gear. */
    public abstract int place(int gear);

    /** What a look falls on, or null. Both are in pixels, with the block turned to face north. The look goes on to a point on the surface of the block. */
    abstract @Nullable Pick pick(Vec3 from, Vec3 point);

    /** Where to draw a line around what someone points at, in pixels, with the block turned to face north. */
    public abstract AABB outline(Pick pick, boolean shaft);

    // What is in it

    public final int gears() { return gears.length; }

    /** The gear there, or null. */
    public final LooseGear gear(int at) { return gears[at]; }

    public final boolean shaft(int place) { return shafts[place] || fixed(place); }

    /** Speed of one of the shafts that turn on their own, around the axis of the world that it lies along. */
    public final double rpm(int shaft) { return shaft < speeds.length ? speeds[shaft] : 0; }

    private Gear[] kinds(boolean whole) { return Arrays.stream(gears).map(gear -> gear == null || whole && gear.stripped() ? null : gear.gear).toArray(Gear[]::new); }

    // People

    public final @Nullable Pick look(Vec3 eye, Vec3 point) { return pick(facingNorth(eye), facingNorth(point)); }

    /** A point near this block, in pixels from its corner, after it turns to face north. */
    private Vec3 facingNorth(Vec3 point) {
        BlockState state = getBlockState();
        Vec3 at = point.subtract(worldPosition.getCenter()).yRot((float) Math.toRadians(state.getValue(MachineBlock.Facing.FACING).toYRot() - 180));
        at = switch (state.getValue(MachineBlock.Mounted.FACE)) {
            case WALL -> at;
            case FLOOR -> new Vec3(at.x, at.z, -at.y);
            case CEILING -> new Vec3(at.x, -at.z, at.y);
        };
        return at.scale(16).add(8, 8, 8);
    }

    // Chains

    @Override public final Chains chains() { return chains; }
    @Override public final @Nullable LooseGear wheel(int number) { return number >= 0 && number < gears.length ? gears[number] : null; }
    @Override public final double speed(int number) { return rpm(turns(number)); }
    @Override public final List<Chain.Link> links() { return Chains.links(this); }
    @Override public final List<Port> inner() { return inner; }

    /** The other way around from {@link #facingNorth}. */
    @Override
    public final Vec3 hub(int number) {
        BlockState state = getBlockState();
        Vec3 at = middle(number).subtract(8, 8, 8).scale(1 / 16.0);
        at = switch (state.getValue(MachineBlock.Mounted.FACE)) {
            case WALL -> at;
            case FLOOR -> new Vec3(at.x, -at.z, at.y);
            case CEILING -> new Vec3(at.x, at.z, -at.y);
        };
        return at.yRot((float) Math.toRadians(180 - state.getValue(MachineBlock.Facing.FACING).toYRot())).add(0.5, 0.5, 0.5);
    }

    @Override
    public final int pointed(Player player, Vec3 point) {
        Pick pick = look(player.getEyePosition(), point);
        return pick == null ? -1 : taken(pick);
    }

    @Override
    public final void rechained() {
        reach();
        solve();
        setChanged();
        rejoin();
        sync();
    }

    /** Finds the shafts that a chain reaches, and forgets how the others turned. */
    private void reach() {
        Set<String> open = ports().stream().map(Port::name).collect(Collectors.toSet());
        inner = IntStream.range(0, gears.length).filter(chains::on).boxed().filter(gear -> !open.contains(port(gear))).collect(Collectors.toMap(this::port, gear -> gear, (a, b) -> a, TreeMap::new)).entrySet().stream()
                .map(entry -> new Port(entry.getKey(), Bus.ROTATION, Flow.BOTH, Convert.side(Direction.fromAxisAndDirection(axle(entry.getValue()), Direction.AxisDirection.POSITIVE)), 3, 3, 0)).toList();
        turning.keySet().removeIf(port -> !open.contains(port) && inner.stream().noneMatch(shaft -> shaft.name().equals(port)));
    }

    /** Which gear an empty hand takes: the one that someone points at, or else the last on that shaft. -1 if there is none. */
    public final int taken(Pick pick) {
        if (gears[pick.gear] != null) return pick.gear;
        for (int i = gears.length - 1; i >= 0; i--) if (gears[i] != null && place(i) == pick.place) return i;
        return -1;
    }

    @Override
    public final boolean usable(Player player, Vec3 point) {
        Pick pick = player.getMainHandItem().isEmpty() ? look(player.getEyePosition(), point) : null;
        return pick != null && (taken(pick) >= 0 || shafts[pick.place]);
    }

    /** Takes out a gear, or a shaft without any. */
    @Override
    public final void use(Player player, Vec3 point) {
        Pick pick = look(player.getEyePosition(), point);
        if (pick == null) return;
        int gear = taken(pick);
        ItemStack out;
        if (gear >= 0 && chains.on(gear)) {
            Chains.untie(level, this, gear);
            out = Content.CHAIN.toStack();
        } else if (gear >= 0) {
            out = gears[gear].stack();
            gears[gear] = null;
        } else if (shafts[pick.place]) {
            out = Content.SHAFT.toStack();
            shafts[pick.place] = false;
        } else return;
        player.getInventory().placeItemBackInInventory(out);
        rearranged();
    }

    @Override
    public final boolean accepts(ItemStack stack, Player player, Vec3 point) {
        boolean shaft = stack.is(Content.SHAFT.asItem());
        Pick pick = shaft || Toothed.small(stack) ? look(player.getEyePosition(), point) : null;
        return pick != null && !(shaft && shaft(pick.place));
    }

    @Override
    public final void insert(Player player, ItemStack stack, Vec3 point) {
        Pick pick = look(player.getEyePosition(), point);
        if (pick == null) return;
        if (stack.is(Content.SHAFT.asItem())) {
            if (shaft(pick.place)) return;
            shafts[pick.place] = true;
        } else {
            LooseGear gear = LooseGear.of(stack);
            int at = shaft(pick.place) ? spot(pick, gear.gear.size()) : -1;
            if (at < 0) {
                player.displayClientMessage(Component.translatable(shaft(pick.place) ? "subvoid.gear.no_room" : "subvoid.gear.no_shaft"), true);
                return;
            }
            gears[at] = gear;
        }
        stack.consume(1, player);
        rearranged();
    }

    /** Where a gear goes that someone puts on a shaft: where they point, or else anywhere on that shaft. -1 if it does not fit. */
    private int spot(Pick pick, Gear.Size size) {
        Gear[] kinds = kinds(false);
        if (room(kinds, pick.gear, size)) return pick.gear;
        for (int i = 0; i < gears.length; i++) if (place(i) == pick.place && room(kinds, i, size)) return i;
        return -1;
    }

    private void rearranged() {
        // A new gear can be in the way of a chain.
        Chains.inspect(level, this);
        solve();
        GearedShaft.CLINK.play(this);
        setChanged();
        rejoin();
        sync();
    }

    private void solve() {
        train = train(kinds(true));
        loadChanged = true;
    }

    private GearTrain train() {
        if (train == null) solve();
        return train;
    }

    @Override
    protected final void broken() {
        Chains.drop(level, this);
        for (LooseGear gear : gears) if (gear != null) Block.popResource(level, worldPosition, gear.stack());
        for (boolean shaft : shafts) if (shaft) Block.popResource(level, worldPosition, Content.SHAFT.toStack());
    }

    // Turning

    @Override public final List<Join> joins() { return train().joins(); }

    @Override
    public final void rotated(String port, RotationResult result) { if (!Objects.equals(turning.put(port, result), result)) loadChanged = true; }

    final RotationResult turning(String port) { return turning.getOrDefault(port, RotationResult.IDLE); }

    @Override
    protected final void run(Outbox outbox) {
        if (!setting("gears").isEmpty()) setUp(take("gears").get("gears"));
        Chains.run(this);
        train();
        if (loadChanged) {
            loadChanged = false;
            torques = train.torques(port -> turning(port).torque());
            double[] before = speeds;
            speeds = train.speeds(port -> turning(port).rpm());
            if (!Arrays.equals(before, speeds)) sync();
        }
        boolean broke = false;
        for (int i = 0; i < gears.length; i++) if (gears[i] != null && torques[i] > 0) broke |= GearedShaft.wear(this, gears[i], torques[i]);
        if (broke) stripped();
    }

    private void stripped() {
        solve();
        rejoin();
        sync();
    }

    /** A chain pulls at the teeth too. */
    @Override
    public final void meshed(String port, double torque) {
        boolean broke = false;
        for (int i = 0; i < gears.length; i++) if (gears[i] != null && chains.on(i) && port(i).equals(port)) broke |= GearedShaft.wear(this, gears[i], torque);
        if (broke) stripped();
    }

    private void setUp(String text) {
        GearTrain.Layout wanted;
        try {
            wanted = parse(text);
        } catch (IllegalArgumentException e) {
            // The block editor warns about these.
            return;
        }
        for (int i = 0; i < shafts.length; i++) shafts[i] = wanted.shafts()[i] && !fixed(i);
        for (int i = 0; i < gears.length; i++) gears[i] = wanted.gears()[i] == null ? null : new LooseGear(wanted.gears()[i], 0);
        rearranged();
    }

    /** How its ports turn, for the meter. */
    @Override
    public final String reading() {
        StringBuilder text = new StringBuilder();
        double load = 0;
        for (String port : ports().stream().filter(port -> port.bus() == Bus.ROTATION).map(Port::name).toList()) {
            RotationResult result = turning(port);
            load = Math.max(load, result.effort());
            if (result.rpm() != 0) text.append(String.format(Locale.ROOT, "%s %.0f rpm, ", port, result.rpm()));
        }
        text.append(String.format(Locale.ROOT, "%.0f%% load", load * 100));
        for (LooseGear gear : gears) if (gear != null && gear.stripped()) return text + ", " + gear.reading();
        return text.toString();
    }

    // Saving, and what clients need to draw it

    @Override public Set<String> settingNames() { return Set.of(NAME, "gears", Chains.SETTING); }

    @Override
    protected final void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        write(tag);
    }

    @Override
    protected final void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        read(tag);
        super.loadAdditional(tag, registries);
    }

    private static String key(int gear) { return "gear" + gear; }

    private void write(CompoundTag tag) {
        int places = 0;
        for (int i = 0; i < shafts.length; i++) if (shafts[i]) places |= 1 << i;
        tag.putInt("shafts", places);
        for (int i = 0; i < gears.length; i++) if (gears[i] != null) tag.put(key(i), gears[i].save());
        chains.write(tag);
    }

    private void read(CompoundTag tag) {
        for (int i = 0; i < shafts.length; i++) shafts[i] = (tag.getInt("shafts") >> i & 1) != 0;
        for (int i = 0; i < gears.length; i++) {
            gears[i] = LooseGear.load(tag.getCompound(key(i)));
            // Gear cases from before people could choose the shafts had one in every place.
            if (gears[i] == null) gears[i] = LooseGear.load(tag.getCompound("pin" + i / 2 + "_" + i % 2));
            if (gears[i] != null && !fixed(place(i))) shafts[place(i)] = true;
        }
        chains.read(tag);
        reach();
        solve();
    }

    @Override
    protected final void writeClient(CompoundTag tag) {
        write(tag);
        for (int i = 0; i < speeds.length; i++) if (speeds[i] != 0) tag.putDouble("rpm" + i, speeds[i]);
    }

    @Override
    protected final void readClient(CompoundTag tag) {
        read(tag);
        speeds = new double[train.shafts()];
        for (int i = 0; i < speeds.length; i++) speeds[i] = tag.getDouble("rpm" + i);
    }

    /** Where its open front really looks. */
    public final Direction front() { return Bearing.front(getBlockState()); }
}
