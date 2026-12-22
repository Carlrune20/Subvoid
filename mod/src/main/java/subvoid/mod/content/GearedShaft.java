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
import subvoid.api.Gear;
import subvoid.api.Join;
import subvoid.api.RotationResult;

/** A bare shaft. It can carry one loose gear, which turns the gears on the shafts beside it. */
public final class GearedShaft extends Machines.Turning {
    /** A short sound. */
    record Sound(SoundEvent event, float volume, float pitch) {
        void play(MachineBlockEntity at) { at.getLevel().playSound(null, at.getBlockPos(), event, SoundSource.BLOCKS, volume, pitch); }
    }

    static final Sound CLINK = new Sound(SoundEvents.CHAIN_PLACE, 0.8f, 1.2f);
    private static final Sound GRIND = new Sound(SoundEvents.GRINDSTONE_USE, 0.4f, 0.6f), BREAK = new Sound(SoundEvents.ANVIL_LAND, 0.4f, 1.6f);
    private static final int GRIND_TICKS = 15;

    private LooseGear gear;

    GearedShaft(BlockPos pos, BlockState state) { super(pos, state); }

    /** The gear on it, or null. */
    public LooseGear gear() { return gear; }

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

    // People

    @Override public boolean usable(Player player, Vec3 point) { return gear != null && player.getMainHandItem().isEmpty(); }

    @Override
    public void use(Player player) {
        player.getInventory().placeItemBackInInventory(gear.stack());
        hold(null);
    }

    @Override public boolean accepts(ItemStack stack) { return gear == null && stack.getItem() instanceof GearItem; }

    @Override
    public void insert(Player player, ItemStack stack) {
        LooseGear next = LooseGear.of(stack);
        Direction.Axis axis = getBlockState().getValue(MachineBlock.Shaft.AXIS);
        for (Direction side : Direction.values()) {
            if (side.getAxis() == axis || !(level.getBlockEntity(worldPosition.relative(side)) instanceof GearedShaft beside) || beside.gear == null) continue;
            if (beside.getBlockState().getValue(MachineBlock.Shaft.AXIS) != axis || beside.gear.gear.size().teeth + next.gear.size().teeth <= Gear.BESIDE) continue;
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

    @Override protected void broken() { if (gear != null) Block.popResource(level, worldPosition, gear.stack()); }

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
        if (setting("gear").isEmpty()) return;
        try {
            hold(new LooseGear(Gear.of(take("gear").get("gear")), 0));
        } catch (IllegalArgumentException e) {
            // The block editor warns about these.
        }
    }

    @Override public String reading() { return super.reading() + (gear == null ? "" : ", " + gear.reading()); }

    // Saving, and what clients need to draw it

    @Override public Set<String> settingNames() { return Set.of("gear"); }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (gear != null) tag.put("held", gear.save());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        gear = LooseGear.load(tag.getCompound("held"));
        super.loadAdditional(tag, registries);
    }

    @Override
    protected void writeClient(CompoundTag tag) {
        super.writeClient(tag);
        if (gear != null) tag.put("held", gear.save());
    }

    @Override
    protected void readClient(CompoundTag tag) {
        super.readClient(tag);
        gear = LooseGear.load(tag.getCompound("held"));
    }
}
