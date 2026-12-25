package subvoid.mod.content;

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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Chain;
import subvoid.api.Gear;
import subvoid.api.Join;
import subvoid.api.RotationResult;

/** A bare shaft. It can carry one cogwheel, which turns those on the shafts around it, directly or over a chain. A cogwheel can also stand here on an axle of its own. */
public final class GearedShaft extends Machines.Turning implements Chained {
    /** A short sound. */
    record Sound(SoundEvent event, float volume, float pitch) {
        void play(MachineBlockEntity at) { at.getLevel().playSound(null, at.getBlockPos(), event, SoundSource.BLOCKS, volume, pitch); }
    }

    static final Sound CLINK = new Sound(SoundEvents.CHAIN_PLACE, 0.8f, 1.2f);
    private static final Sound GRIND = new Sound(SoundEvents.GRINDSTONE_USE, 0.4f, 0.6f), BREAK = new Sound(SoundEvents.ANVIL_LAND, 0.4f, 1.6f);
    private static final int GRIND_TICKS = 15;

    private LooseGear gear;
    /** Whether the axle belongs to the wheel, and goes where it goes. */
    private boolean own;
    private final Chains chains = new Chains();

    GearedShaft(BlockPos pos, BlockState state) { super(pos, state); }

    /** The gear on it, or null. */
    public LooseGear gear() { return gear; }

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

    @Override public Chains chains() { return chains; }
    @Override public @Nullable LooseGear wheel(int number) { return number == 0 ? gear : null; }
    @Override public Vec3 hub(int number) { return new Vec3(0.5, 0.5, 0.5); }
    @Override public Direction.Axis axle(int number) { return axis(); }
    @Override public String port(int number) { return "a"; }
    @Override public int named(String name) { return name.isEmpty() ? 0 : -1; }
    @Override public double speed(int number) { return rpm(); }
    @Override public int pointed(Player player, Vec3 point) { return gear == null ? -1 : 0; }
    @Override public List<Chain.Link> links() { return Chains.links(this); }

    @Override
    public void rechained() {
        setChanged();
        rejoin();
        sync();
    }

    // People

    @Override public boolean usable(Player player, Vec3 point) { return gear != null && player.getMainHandItem().isEmpty(); }

    @Override
    public void use(Player player) {
        if (chains.on(0)) {
            Chains.untie(level, this, 0);
            CLINK.play(this);
            player.getInventory().placeItemBackInInventory(Content.CHAIN.toStack());
            return;
        }
        ItemStack taken = gear.stack();
        hold(null);
        player.getInventory().placeItemBackInInventory(taken);
        if (own) level.removeBlock(worldPosition, false);
    }

    @Override public boolean accepts(ItemStack stack) { return gear == null && Toothed.cogwheel(stack); }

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

    public void hold(LooseGear next) {
        gear = next;
        CLINK.play(this);
        setChanged();
        rejoin();
        sync();
    }

    @Override
    protected void broken() {
        if (gear != null) Block.popResource(level, worldPosition, gear.stack());
        Chains.drop(level, this);
    }

    // Turning

    @Override public List<Join> joins() { return List.of(Join.direct("a", "b")); }
    @Override public int teeth() { return gear == null ? 0 : gear.teeth(); }
    @Override public void rotated(String port, RotationResult result) { if (port.equals("b")) turning(result); }

    @Override
    public void meshed(String port, double torque) {
        if (gear == null || !wear(this, gear, torque)) return;
        rejoin();
        sync();
    }

    @Override
    protected void run(Outbox outbox) {
        if (!setting("gear").isEmpty()) try {
            hold(new LooseGear(Gear.cogwheel(take("gear").get("gear")), 0));
        } catch (IllegalArgumentException e) {
            // The block editor warns about these.
        }
        Chains.run(this);
    }

    @Override public String reading() { return super.reading() + (gear == null ? "" : ", " + gear.reading()) + (chains.on(0) ? ", on a chain" : ""); }

    // Saving, and what clients need to draw it

    @Override public Set<String> settingNames() { return Set.of("gear", Chains.SETTING); }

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
        chains.write(tag);
    }

    private void read(CompoundTag tag) {
        gear = LooseGear.load(tag.getCompound("held"));
        if (gear != null) gear = gear.big();
        own = tag.getBoolean("own");
        chains.read(tag);
    }
}
