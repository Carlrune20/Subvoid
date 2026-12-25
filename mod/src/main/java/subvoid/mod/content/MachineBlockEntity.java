package subvoid.mod.content;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.world.AuxiliaryLightManager;
import subvoid.api.Bus;
import subvoid.api.Frame;
import subvoid.api.Machine;
import subvoid.api.Port;
import subvoid.mod.Convert;
import subvoid.mod.wiring.LevelNetwork;

/** Connects one machine to its world's bus network while its chunk is loaded. */
public abstract class MachineBlockEntity extends BlockEntity implements Machine {
    /** The setting that names a machine on its data network. */
    public static final String NAME = "name";
    private static final int REPORT_TICKS = 20;

    private final List<Port> ports;
    private final String dataPort;
    /** Chosen by whoever built the place, such as a name or a radio channel. */
    private final Map<String, String> settings = new TreeMap<>();
    private String reported = "";
    private int wait;

    protected MachineBlockEntity(BlockPos pos, BlockState state) {
        super(Content.MACHINE.get(), pos, state);
        ports = ((MachineBlock) state.getBlock()).ports(state);
        dataPort = ports.stream().filter(p -> p.bus() == Bus.DATA).map(Port::name).findFirst().orElse(null);
    }

    @Override
    public final List<Port> ports() { return ports; }

    @Override
    public String address() {
        return settings.getOrDefault(NAME, worldPosition.getX() + "," + worldPosition.getY() + "," + worldPosition.getZ());
    }

    /** One line for the meter. */
    public abstract String reading();

    /** What it tells the data network about itself, or null for nothing. */
    protected String state() { return active() ? "1" : "0"; }

    /** What other machines call it. */
    protected String kind() { return BuiltInRegistries.BLOCK.getKey(getBlockState().getBlock()).getPath(); }

    /** Names of the settings it understands. */
    public Set<String> settingNames() { return dataPort == null ? Set.of() : Set.of(NAME); }

    public final String setting(String name) { return settings.getOrDefault(name, ""); }

    public final int setting(String name, int otherwise) {
        try {
            return Integer.parseInt(setting(name));
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }

    /** Changes a setting, or clears it if empty. */
    public final void configure(String name, String value) {
        if (value.isEmpty()) settings.remove(name);
        else settings.put(name, value);
        setChanged();
        rejoin();
    }

    /** Takes out all settings whose names start with this. */
    final Map<String, String> take(String prefix) {
        Map<String, String> taken = new TreeMap<>(settings);
        taken.keySet().removeIf(name -> !name.startsWith(prefix));
        taken.keySet().forEach(settings::remove);
        return taken;
    }

    @Override
    public final void control(Outbox outbox) {
        run(outbox);
        String state = state();
        if (dataPort == null || state == null || wait-- > 0 && state.equals(reported)) return;
        wait = REPORT_TICKS - 1;
        reported = state;
        outbox.send(dataPort, new Frame(address(), Frame.EVERYONE, Frame.STATE, kind() + " " + state));
    }

    /** Works for one tick, after data has arrived and before power and rotation. */
    protected void run(Outbox outbox) {}

    // People and events

    /** Whether a player can work it by hand. */
    public boolean usable() { return false; }

    public void use() {}

    public void use(Player player) { use(); }

    /** Whether a player can put this item in. */
    public boolean accepts(ItemStack stack) { return false; }

    public void insert(Player player, ItemStack stack) {}

    // The same, for machines where it matters what part of them someone points at

    public boolean usable(Player player, Vec3 point) { return usable(); }

    public void use(Player player, Vec3 point) { use(player); }

    public boolean accepts(ItemStack stack, Player player, Vec3 point) { return accepts(stack); }

    public void insert(Player player, ItemStack stack, Vec3 point) { insert(player, stack); }

    /** Its block was broken. */
    protected void broken() {}

    /** Takes a blow. 0 is nothing and 1 is a blast right next to it. */
    public void shock(double strength) {}

    /** Takes an electromagnetic pulse, measured like {@link #shock}. */
    public void pulse(double strength) {}

    // Block state

    protected final boolean active() {
        return getBlockState().hasProperty(MachineBlock.ACTIVE) && getBlockState().getValue(MachineBlock.ACTIVE);
    }

    protected final void active(boolean active) {
        if (active != active()) level.setBlock(worldPosition, getBlockState().setValue(MachineBlock.ACTIVE, active), Block.UPDATE_CLIENTS);
    }

    /** Lights up the blocks around it, from 0 to 15. Its block has to be one that is {@link MachineBlock#dimmed}. */
    protected final void shine(int light) {
        if (level == null) return;
        AuxiliaryLightManager lights = level.getAuxLightManager(worldPosition);
        if (lights != null && lights.getLightAt(worldPosition) != light) lights.setLightAt(worldPosition, light);
    }

    /** Marks the chunk to be saved, without telling the blocks around it. */
    protected final void changed() { if (level != null) level.blockEntityChanged(worldPosition); }

    // Network

    @Override
    public void onLoad() {
        super.onLoad();
        rejoin();
    }

    /** Tells the network that its joins, name or radio have changed. */
    protected final void rejoin() { if (level instanceof ServerLevel server && !isRemoved()) LevelNetwork.of(server).bus.add(Convert.key(worldPosition), this); }

    @Override
    public void setRemoved() {
        super.setRemoved();
        leave();
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        leave();
    }

    private void leave() {
        if (level instanceof ServerLevel server) LevelNetwork.of(server).bus.remove(Convert.key(worldPosition), this);
    }

    // Saving, and what clients need to draw it

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        CompoundTag saved = new CompoundTag();
        settings.forEach(saved::putString);
        if (!saved.isEmpty()) tag.put("settings", saved);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        settings.clear();
        CompoundTag saved = tag.getCompound("settings");
        for (String name : saved.getAllKeys()) settings.put(name, saved.getString(name));
        rejoin();
    }

    protected void writeClient(CompoundTag tag) {}

    protected void readClient(CompoundTag tag) {}

    protected final void sync() { level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS); }

    @Override
    public final CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        writeClient(tag);
        return tag;
    }

    @Override
    public final Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public final void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) { readClient(tag); }

    @Override
    public final void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider registries) { readClient(packet.getTag()); }
}
