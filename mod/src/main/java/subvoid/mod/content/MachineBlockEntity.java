package subvoid.mod.content;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.world.AuxiliaryLightManager;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Bus;
import subvoid.api.Frame;
import subvoid.api.Machine;
import subvoid.api.Port;
import subvoid.api.Side;
import subvoid.mod.Convert;
import subvoid.mod.wiring.LevelNetwork;
import subvoid.mod.wiring.Wiring;
import subvoid.sim.BusNetwork;

/** Connects one machine to its world's bus network while its chunk is loaded. */
public abstract class MachineBlockEntity extends BlockEntity implements Machine {
    /** The setting that names a machine on its data network. */
    public static final String NAME = "name";
    private static final String WIRES = "wires";
    private static final int REPORT_TICKS = 20;

    private List<Port> ports;
    /** The side of the ports that people move, as if it faced north, or null for the places that its block gives them. */
    private @Nullable Side side;
    private final String dataPort;
    /** Chosen by whoever built the place, such as a name or a radio channel. */
    private final Map<String, String> settings = new TreeMap<>();
    private String reported = "";
    private int wait;
    /** How each shaft turns, by its port. */
    private final Map<String, Turn> turns = new HashMap<>();

    /** An angle in degrees, about the positive axis, that a shaft has at one moment of the world's clock. It turns on from there. */
    private record Turn(double angle, double rpm, long when) {
        double at(double time) { return angle + rpm * BusNetwork.DEGREES * (time - when); }
    }

    protected MachineBlockEntity(BlockPos pos, BlockState state) {
        super(Content.MACHINE.get(), pos, state);
        ports = ((MachineBlock) state.getBlock()).ports(state);
        dataPort = ports.stream().filter(p -> p.bus() == Bus.DATA).map(Port::name).findFirst().orElse(null);
    }

    @Override
    public final List<Port> ports() { return ports; }

    // Where its wires end, if people can choose

    /** The side that its placer sees best, if a wire can get there. */
    final void placed(LivingEntity placer) {
        Outlets outlets = block().outlets();
        if (outlets == null) return;
        List<Side> seen = Arrays.stream(Direction.orderedByNearest(placer)).map(look -> outlets.side(block(), getBlockState(), look.getOpposite())).filter(Objects::nonNull).toList();
        lead(seen.stream().filter(to -> moved(to).stream().allMatch(port -> Wiring.free(level, port.cell(Convert.key(worldPosition))))).findFirst().orElse(seen.getFirst()));
        changed();
        if (!level.isClientSide) sync();
    }

    private MachineBlock block() { return (MachineBlock) getBlockState().getBlock(); }

    /** Moves its ports, or puts them back where its block has them. They keep their names. */
    private void lead(@Nullable Side to) {
        side = to;
        List<Port> moved = to == null ? List.of() : moved(to);
        ports = block().ports(getBlockState()).stream().map(port -> moved.stream().filter(other -> other.name().equals(port.name())).findFirst().orElse(port)).toList();
        rejoin();
    }

    private List<Port> moved(Side to) { return block().led(getBlockState(), to); }

    /** Where a wrench at this point would lead the wires: to that side, or to the one across if they are there. */
    private Side chosen(Vec3 point) {
        Side near = block().outlets().nearest(block(), getBlockState(), point.subtract(worldPosition.getCenter()));
        return near == side ? near.opposite() : near;
    }

    /** Whether a wrench can move its ports. */
    final boolean leads() { return block().outlets() != null; }

    /** The ports that a click with a wrench would move, in their new places. */
    public final List<Port> preview(Vec3 point) { return leads() && !damaged() ? moved(chosen(point)) : List.of(); }

    /** Moves the ports as {@link #preview} shows, and their wires follow. */
    final void lead(Player player, Vec3 point) {
        Side before = side, after = chosen(point);
        boolean moved = Wiring.follow((ServerLevel) level, worldPosition, () -> lead(after), () -> lead(before));
        player.displayClientMessage(Component.translatable(moved ? "subvoid.ports.moved" : "subvoid.ports.stuck"), true);
        if (!moved) return;
        changed();
        sync();
    }

    private void writeSide(CompoundTag tag) { if (side != null) tag.putString(WIRES, side.name().toLowerCase(Locale.ROOT)); }

    private void readSide(CompoundTag tag) {
        if (!leads()) return;
        String name = tag.getString(WIRES);
        lead(block().outlets().sides.stream().filter(to -> to.name().equalsIgnoreCase(name)).findFirst().orElse(null));
    }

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

    /** Changes a setting that says nothing about its wires. */
    final void note(String name, String value) {
        settings.put(name, value);
        setChanged();
    }

    /** Takes out all settings whose names start with this. */
    final Map<String, String> take(String prefix) {
        Map<String, String> taken = new TreeMap<>(settings);
        taken.keySet().removeIf(name -> !name.startsWith(prefix));
        taken.keySet().forEach(settings::remove);
        return taken;
    }

    /** Like other blocks, it sleeps where no player is near. If it went on there, it would look at the world and so keep its chunk loaded forever. */
    @Override
    public final boolean awake() { return level.shouldTickBlocksAt(worldPosition); }

    @Override
    public final void control(Outbox outbox) {
        run(outbox);
        String state = state();
        if (dataPort == null || state == null || wait-- > 0 && state.equals(reported)) return;
        // They take turns from their second report on, or a large network would lose most of them
        wait = reported.isEmpty() ? ThreadLocalRandom.current().nextInt(REPORT_TICKS) : REPORT_TICKS - 1;
        reported = state;
        report(outbox, dataPort, new Frame(address(), Frame.EVERYONE, Frame.STATE, kind() + " " + state));
    }

    /** Tells the machines on its network how it is doing. */
    protected void report(Outbox outbox, String port, Frame frame) { outbox.send(port, frame); }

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

    // Glass

    /** Its glass, if bullets can break it. */
    @Nullable Glass glass() { return null; }

    /** Whether its glass is broken, so that nobody can see or use what is behind it. */
    public final boolean shattered() { return glass() != null && glass().broken(); }

    /** Whether a wrench has to repair its glass. */
    final boolean damaged() { return glass() != null && glass().damaged(); }

    /**
     * A bullet hits it. Only the server calls this.
     *
     * @param face the side of the block where the bullet goes in
     * @param power what the bullet gets through, like the breach tier of materials
     * @param damage what it would do to a person
     */
    public final void shot(Direction face, int power, double damage) { if (glass() != null) glass().shot(face, power, damage); }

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
        if (lights == null || lights.getLightAt(worldPosition) == light) return;
        lights.setLightAt(worldPosition, light);
        if (level instanceof ServerLevel server) FreshLight.changed(server, worldPosition);
    }

    /** Marks the chunk to be saved, without telling the blocks around it. */
    protected final void changed() {
        if (level instanceof ServerLevel server) {
            // Unlike other ways to get a chunk, this one does not keep it loaded
            LevelChunk chunk = server.getChunkSource().getChunkNow(worldPosition.getX() >> 4, worldPosition.getZ() >> 4);
            if (chunk != null) chunk.setUnsaved(true);
        }
    }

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

    // Turning

    /** Clients turn shafts on by themselves, so they only have to hear about changes. */
    @Override
    public final void turned(String port, double rpm, double angle) {
        // Entities move by this result in the next tick.
        long when = level.getGameTime() + 1;
        Turn known = turns.get(port);
        if (known != null && known.rpm == rpm && Math.abs(known.at(when) - angle) < 0.01) return;
        turns.put(port, new Turn(angle, rpm, when));
        if (known != null || rpm != 0 || angle != 0) sync();
    }

    /** The angle to draw a shaft at, which counts on past a full turn. */
    public final double angle(String port, float partialTick) {
        Turn turn = turns.get(port);
        return turn == null ? 0 : turn.at(level.getGameTime() + partialTick - 1);
    }

    // Saving, and what clients need to draw it

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        CompoundTag saved = new CompoundTag();
        settings.forEach(saved::putString);
        if (!saved.isEmpty()) tag.put("settings", saved);
        writeSide(tag);
        if (glass() != null) glass().save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        settings.clear();
        CompoundTag saved = tag.getCompound("settings");
        for (String name : saved.getAllKeys()) settings.put(name, saved.getString(name));
        readSide(tag);
        if (glass() != null) glass().load(tag);
        rejoin();
    }

    protected void writeClient(CompoundTag tag) {}

    protected void readClient(CompoundTag tag) {}

    protected final void sync() { level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS); }

    @Override
    public final CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        CompoundTag shafts = new CompoundTag();
        turns.forEach((port, turn) -> {
            CompoundTag shaft = new CompoundTag();
            shaft.putDouble("angle", turn.angle);
            shaft.putDouble("rpm", turn.rpm);
            shaft.putLong("when", turn.when);
            shafts.put(port, shaft);
        });
        if (!shafts.isEmpty()) tag.put("turns", shafts);
        writeSide(tag);
        writeClient(tag);
        return tag;
    }

    @Override
    public final Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public final void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) { read(tag); }

    @Override
    public final void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider registries) { read(packet.getTag()); }

    private void read(CompoundTag tag) {
        turns.clear();
        CompoundTag shafts = tag.getCompound("turns");
        for (String port : shafts.getAllKeys()) {
            CompoundTag shaft = shafts.getCompound(port);
            turns.put(port, new Turn(shaft.getDouble("angle"), shaft.getDouble("rpm"), shaft.getLong("when")));
        }
        readSide(tag);
        readClient(tag);
    }
}
