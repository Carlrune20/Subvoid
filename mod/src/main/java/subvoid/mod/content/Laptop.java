package subvoid.mod.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import subvoid.api.Port;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.sim.hardware.Housing;
import subvoid.sim.hardware.Part;
import subvoid.sim.shell.Disk;

/** A computer that people fold up and take along, with everything that is in it. Its battery carries it for a while without a wire. */
public final class Laptop extends AllInOne {
    /** What the battery holds, in milliwatts times ticks: 800 mAh. That is about 20 minutes of work with the usual parts. */
    static final int FULL = (int) (800 * PowerCell.MAH * Machines.TICKS);
    private static final int CHARGE_POWER = 30_000;
    /** What part of its power it uses while it is closed and has nothing to do. */
    private static final int ASLEEP = 10;

    public static final class LaptopBlock extends MachineBlock.Facing {
        public static final BooleanProperty OPEN = BlockStateProperties.OPEN;

        private static final VoxelShape CLOSED = Block.box(1, 0, 1, 15, 4.5, 15);

        public LaptopBlock(Properties properties, Factory factory, Port... ports) {
            super(properties, factory, new AABB(1, 0, 1, 15, 12, 16), ports);
            registerDefaultState(defaultBlockState().setValue(OPEN, true));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(OPEN);
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return state.getValue(OPEN) ? super.getShape(state, level, pos, context) : CLOSED; }
    }

    /** Shows what is left in the battery. */
    public static final class LaptopItem extends BlockItem {
        private static final int BAR = 13, BAR_COLOR = 0x6FCF7C;

        LaptopItem(Block block, Properties properties) { super(block, properties.stacksTo(1)); }

        @Override public boolean isBarVisible(ItemStack stack) { return stack.getOrDefault(Content.CHARGE, FULL) < FULL; }
        @Override public int getBarWidth(ItemStack stack) { return Math.round((float) BAR * stack.getOrDefault(Content.CHARGE, FULL) / FULL); }
        @Override public int getBarColor(ItemStack stack) { return BAR_COLOR; }
    }

    private int charge = FULL;
    private long received;

    Laptop(BlockPos pos, BlockState state) { super(pos, state, Housing.LAPTOP, Part.BASIC_PROCESSOR, Part.BASIC_MEMORY); }

    public boolean open() { return getBlockState().getValue(LaptopBlock.OPEN); }

    public int charge() { return charge; }

    @Override int color() { return Terminal.Phosphor.GREEN.color; }

    @Override boolean visible() { return open(); }

    @Override Disk.Kind boot() { return Disk.Kind.SSD; }

    /** A click opens the lid, and then the screen, on the client. Who sneaks closes it, and gets to the parts when it is closed. */
    @Override
    public void use(Player player) {
        boolean sneaks = player.isSecondaryUseActive();
        if (open() != sneaks) {
            if (sneaks) super.use(player);
            return;
        }
        level.setBlock(worldPosition, getBlockState().setValue(LaptopBlock.OPEN, !sneaks), Block.UPDATE_CLIENTS);
        level.playSound(null, worldPosition, sneaks ? SoundEvents.WOODEN_BUTTON_CLICK_OFF : SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.3f, 1.4f);
        redraw();
    }

    // Power

    @Override public PowerSpec power(String port) { return port.equals("power") ? PowerSpec.load(rig.demand() + (charge < FULL ? CHARGE_POWER : 0), 1) : PowerSpec.NONE; }

    @Override public void powered(String port, PowerResult result) { if (port.equals("power")) received = result.received(); }

    @Override
    protected void run(Outbox outbox) {
        long needed = rig.demand(), from = Math.min(received, needed), missing = (needed - from) / (!open() && !computer.busy() ? ASLEEP : 1);
        boolean enough = charge >= missing && charge > 0 || missing == 0;
        int before = charge;
        charge = Math.clamp(charge - missing + received - from, 0, FULL);
        rig.powered(enough ? needed : from);
        // Without a wire nobody tells it that nothing came
        received = 0;
        if (charge != before) setChanged();
        super.run(outbox);
    }

    @Override public String reading() { return super.reading() + ", battery " + PowerCell.mah(charge / Machines.TICKS, FULL / Machines.TICKS); }

    // On and off the item

    /** Everything in it comes along. */
    @Override protected void broken() { if (level instanceof ServerLevel server) Directory.of(server).forget(worldPosition); }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        charge = Math.clamp(input.getOrDefault(Content.CHARGE, FULL), 0, FULL);
        ItemContainerContents inside = input.get(DataComponents.CONTAINER);
        if (inside != null) refill(inside);
        else outfit();
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        components.set(DataComponents.CONTAINER, contents());
        components.set(Content.CHARGE, charge);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("charge", charge);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        charge = tag.contains("charge") ? tag.getInt("charge") : FULL;
        super.loadAdditional(tag, registries);
    }
}
