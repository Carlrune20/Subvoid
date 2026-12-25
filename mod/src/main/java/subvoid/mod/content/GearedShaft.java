package subvoid.mod.content;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Chain;
import subvoid.api.Gear;
import subvoid.api.Join;
import subvoid.api.RotationResult;
import subvoid.api.Side;
import subvoid.mod.Convert;

/** A bare shaft. It can carry one cogwheel, which turns those on the shafts around it, or one end of a chain. A cogwheel can also stand here on an axle of its own. */
public final class GearedShaft extends Machines.Turning {
    /** A short sound. */
    record Sound(SoundEvent event, float volume, float pitch) {
        void play(MachineBlockEntity at) { at.getLevel().playSound(null, at.getBlockPos(), event, SoundSource.BLOCKS, volume, pitch); }
    }

    static final Sound CLINK = new Sound(SoundEvents.CHAIN_PLACE, 0.8f, 1.2f);
    private static final Sound GRIND = new Sound(SoundEvents.GRINDSTONE_USE, 0.4f, 0.6f), BREAK = new Sound(SoundEvents.ANVIL_LAND, 0.4f, 1.6f);
    private static final int GRIND_TICKS = 15, CHAIN_TICKS = 20;
    private static final String CHAIN = "chain";
    /** How far apart the places are where a chain looks for something in its way, in blocks. */
    private static final double STEP = 0.2;

    private LooseGear gear;
    /** Whether the axle belongs to the wheel, and goes where it goes. */
    private boolean own;
    /** The way to the shaft at the other end of the chain, or null if there is none. */
    private @Nullable BlockPos chain;

    GearedShaft(BlockPos pos, BlockState state) { super(pos, state); }

    /** The gear on it, or null. */
    public LooseGear gear() { return gear; }

    public @Nullable BlockPos chain() { return chain; }

    /** Whether there is room for a cogwheel or a chain. */
    boolean bare() { return gear == null && chain == null; }

    /** Whether there is no shaft here, only a wheel on its own axle. */
    boolean own() { return own; }

    Direction.Axis axis() { return getBlockState().getValue(MachineBlock.Shaft.AXIS); }

    /** Someone put a wheel here, without a shaft. */
    void start(LooseGear wheel) {
        own = true;
        gear = wheel;
        setChanged();
        rejoin();
    }

    /** Wears a gear in a machine for one tick. Returns whether it just lost its last teeth. */
    static boolean wear(MachineBlockEntity machine, LooseGear gear, double torque) {
        if (!gear.strain(torque)) return false;
        machine.changed();
        if (gear.stripped()) BREAK.play(machine);
        else if (machine.getLevel().getGameTime() % GRIND_TICKS == 0) GRIND.play(machine);
        Vec3 at = machine.getBlockPos().getCenter();
        ((ServerLevel) machine.getLevel()).sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 2, 0.3, 0.3, 0.3, 0.1);
        return gear.stripped();
    }

    // Chains

    /** What keeps a chain from starting here, or nothing. The words are the ends of messages. */
    public static String fault(Level level, BlockPos at) {
        if (!(level.getBlockEntity(at) instanceof GearedShaft shaft)) return "no_shaft";
        return shaft.bare() ? "" : "taken";
    }

    /** What keeps a chain from going from one of these shafts to the other, or nothing. */
    public static String fault(Level level, BlockPos from, BlockPos to) {
        for (BlockPos at : List.of(from, to)) if (!fault(level, at).isEmpty()) return fault(level, at);
        Direction.Axis axis = ((GearedShaft) level.getBlockEntity(from)).axis();
        BlockPos way = to.subtract(from);
        if (((GearedShaft) level.getBlockEntity(to)).axis() != axis || way.get(axis) != 0) return "not_parallel";
        if (!Chain.fits(side(axis), Convert.key(way))) return "too_far";
        return clear(level, from, way, axis) ? "" : "blocked";
    }

    private static Side side(Direction.Axis axis) { return Convert.side(Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE)); }

    /** Whether nothing solid is in the way of either half of a chain. */
    private static boolean clear(Level level, BlockPos from, BlockPos way, Direction.Axis axis) {
        Vec3 along = Vec3.atLowerCornerOf(way), out = along.normalize().cross(Vec3.atLowerCornerOf(Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE).getNormal())).scale(Chain.RADIUS);
        int steps = (int) Math.ceil(along.length() / STEP);
        for (int i = 0; i <= steps; i++) for (Vec3 half : List.of(out, out.reverse())) {
            Vec3 point = from.getCenter().add(along.scale((double) i / steps)).add(half);
            BlockPos at = BlockPos.containing(point);
            if (at.equals(from) || at.equals(from.offset(way)) || !level.isLoaded(at)) continue;
            Vec3 inside = point.subtract(Vec3.atLowerCornerOf(at));
            if (level.getBlockState(at).getCollisionShape(level, at).toAabbs().stream().anyMatch(box -> box.contains(inside))) return false;
        }
        return true;
    }

    /** Puts a chain on two shafts that have room for it. */
    public static void tie(Level level, BlockPos from, BlockPos to) {
        if (!(level.getBlockEntity(from) instanceof GearedShaft a) || !(level.getBlockEntity(to) instanceof GearedShaft b)) return;
        a.chain(to.subtract(from));
        b.chain(from.subtract(to));
        CLINK.play(b);
    }

    private void chain(@Nullable BlockPos way) {
        chain = way;
        setChanged();
        rejoin();
        sync();
    }

    /** The shaft at the other end, or null if it is gone or not there at the moment. */
    private @Nullable GearedShaft partner() {
        return chain != null && level.isLoaded(worldPosition.offset(chain)) && level.getBlockEntity(worldPosition.offset(chain)) instanceof GearedShaft other && other.chain != null
                && other.chain.offset(chain).equals(BlockPos.ZERO) ? other : null;
    }

    /** Takes the chain off both ends. */
    private void untie() {
        GearedShaft other = partner();
        if (other != null) other.chain(null);
        CLINK.play(this);
        chain(null);
    }

    /** Whether this is the end that looks after the chain, and draws it. */
    public boolean first() { return chain != null && chain.compareTo(BlockPos.ZERO) > 0; }

    /** Snaps if something came in its way. */
    private void inspect() {
        if (chain == null || level.getGameTime() % CHAIN_TICKS != 0 || !level.isLoaded(worldPosition.offset(chain))) return;
        if (partner() == null) chain(null);
        else if (first() && !clear(level, worldPosition, chain, axis())) {
            untie();
            Block.popResource(level, worldPosition, Content.CHAIN.toStack());
        }
    }

    /** Whether a chain ties it to a shaft that is not among these blocks. */
    static boolean tied(Level level, BlockPos at, Collection<BlockPos> blocks) { return level.getBlockEntity(at) instanceof GearedShaft shaft && shaft.chain != null && !blocks.contains(at.offset(shaft.chain)); }

    /** What a shaft remembers, after a turn. See {@link Turn}. */
    static CompoundTag turned(CompoundTag data, Direction axis, int quarters) {
        if (!data.contains(CHAIN)) return data;
        CompoundTag turned = data.copy();
        turned.putLong(CHAIN, Turn.block(BlockPos.of(data.getLong(CHAIN)), axis, quarters).asLong());
        return turned;
    }

    @Override public @Nullable BlockKey chained() { return chain == null ? null : Convert.key(chain); }

    // People

    @Override public boolean usable(Player player, Vec3 point) { return !bare() && player.getMainHandItem().isEmpty(); }

    @Override
    public void use(Player player) {
        if (chain != null) {
            untie();
            player.getInventory().placeItemBackInInventory(Content.CHAIN.toStack());
            return;
        }
        ItemStack taken = gear.stack();
        hold(null);
        player.getInventory().placeItemBackInInventory(taken);
        if (own) level.removeBlock(worldPosition, false);
    }

    @Override public boolean accepts(ItemStack stack) { return bare() && Toothed.cogwheel(stack); }

    @Override
    public void insert(Player player, ItemStack stack) {
        LooseGear next = LooseGear.of(stack);
        if (!CogwheelItem.room(level, worldPosition, axis(), next.gear)) {
            player.displayClientMessage(Component.translatable("subvoid.gear.too_close"), true);
            return;
        }
        stack.consume(1, player);
        hold(next);
    }

    private void hold(LooseGear next) {
        gear = next;
        CLINK.play(this);
        setChanged();
        rejoin();
        sync();
    }

    @Override
    protected void broken() {
        if (gear != null) Block.popResource(level, worldPosition, gear.stack());
        if (chain == null) return;
        GearedShaft other = partner();
        if (other != null) other.chain(null);
        Block.popResource(level, worldPosition, Content.CHAIN.toStack());
    }

    // Turning

    @Override public List<Join> joins() { return List.of(Join.direct("a", "b")); }
    @Override public int teeth() { return gear == null ? 0 : gear.teeth(); }
    @Override public void rotated(String port, RotationResult result) { if (port.equals("b")) turning(result); }

    @Override
    public void meshed(double torque) {
        if (gear == null || !wear(this, gear, torque)) return;
        rejoin();
        sync();
    }

    @Override
    protected void run(Outbox outbox) {
        inspect();
        if (setting("gear").isEmpty()) return;
        try {
            hold(new LooseGear(Gear.cogwheel(take("gear").get("gear")), 0));
        } catch (IllegalArgumentException e) {
            // The block editor warns about these.
        }
    }

    @Override public String reading() { return super.reading() + (gear == null ? "" : ", " + gear.reading()) + (chain == null ? "" : ", on a chain"); }

    // Saving, and what clients need to draw it

    @Override public Set<String> settingNames() { return Set.of("gear", CHAIN); }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        write(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        read(tag);
        super.loadAdditional(tag, registries);
    }

    @Override
    protected void writeClient(CompoundTag tag) {
        super.writeClient(tag);
        write(tag);
    }

    @Override
    protected void readClient(CompoundTag tag) {
        super.readClient(tag);
        read(tag);
    }

    private void write(CompoundTag tag) {
        if (gear != null) tag.put("held", gear.save());
        if (own) tag.putBoolean("own", true);
        if (chain != null) tag.putLong(CHAIN, chain.asLong());
    }

    private void read(CompoundTag tag) {
        gear = LooseGear.load(tag.getCompound("held"));
        if (gear != null) gear = gear.big();
        own = tag.getBoolean("own");
        chain = tag.contains(CHAIN) ? BlockPos.of(tag.getLong(CHAIN)) : null;
    }
}
