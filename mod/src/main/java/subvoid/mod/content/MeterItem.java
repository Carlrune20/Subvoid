package subvoid.mod.content;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Cell;
import subvoid.api.CellBox;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.Wire;
import subvoid.mod.Convert;
import subvoid.mod.wiring.LevelNetwork;
import subvoid.mod.wiring.Wiring;

/** Says what the machine, the pin or the wire is doing that its holder looks at. */
public final class MeterItem extends Item {
    private static final int LOOK_TICKS = 2;
    /** How far beside the cube in front of a port a look still means the port, in blocks. */
    private static final double NEAR = 0.01;
    /** What each player was told last. */
    private static final Map<UUID, List<String>> TOLD = new HashMap<>();

    public MeterItem(Properties properties) { super(properties); }

    /** Runs before the block reacts, so a click with the meter does not flip a switch. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        return context.getLevel().getBlockEntity(context.getClickedPos()) instanceof MachineBlockEntity ? InteractionResult.sidedSuccess(context.getLevel().isClientSide) : InteractionResult.PASS;
    }

    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % LOOK_TICKS != 0) return;
        List<String> lines = tells(player.getMainHandItem()) ? measure(player) : List.of();
        if (lines.equals(TOLD.getOrDefault(player.getUUID(), List.of()))) return;
        TOLD.put(player.getUUID(), lines);
        PacketDistributor.sendToPlayer(player, new MeterView(lines));
    }

    /** Whoever comes back has heard nothing yet. */
    @SubscribeEvent
    static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) { TOLD.remove(event.getEntity().getUUID()); }

    /** Whether the display says something about what its holder looks at. For a wire that is only the port it would go to. */
    public static boolean tells(ItemStack tool) { return tool.getItem() instanceof MeterItem || tool.getItem() instanceof WireSpoolItem; }

    /** What the meter or the wire in a player's hand says, in lines. */
    public static List<String> measure(Player player) {
        ServerLevel level = (ServerLevel) player.level();
        Vec3 eye = player.getEyePosition();
        BlockHitResult hit = player.pick(player.blockInteractionRange(), 1, false) instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK ? block : null;
        MachineBlockEntity machine = hit != null && level.getBlockEntity(hit.getBlockPos()) instanceof MachineBlockEntity found ? found : null;
        Port port = machine == null ? null : aim(player.getMainHandItem(), machine, eye, hit.getLocation());
        // A wire covers the pin that it ends at.
        if (port != null) return pin(level, machine, port);
        if (!(player.getMainHandItem().getItem() instanceof MeterItem)) return List.of();
        Vec3 look = player.getLookAngle();
        Wiring.Seen seen = Wiring.seen(level, eye, hit != null ? hit.getLocation().add(look.scale(Wiring.MARGIN)) : eye.add(look.scale(player.blockInteractionRange())));
        if (seen != null) return wire(level, seen.wire());
        return machine == null ? List.of() : List.of(title(machine), machine.reading());
    }

    /** The port whose cube, in front of a machine, is the first on a line of sight to that machine, or null. */
    public static @Nullable Port port(MachineBlockEntity machine, Vec3 eye, Vec3 hit) {
        Port nearest = null;
        double best = Double.MAX_VALUE;
        Vec3 end = hit.add(hit.subtract(eye).normalize().scale(Wiring.MARGIN));
        for (Port port : machine.ports()) {
            if (port.bus().touches()) continue;
            Cell cell = port.cell(Convert.key(machine.getBlockPos()));
            Vec3 point = Wiring.blocks(CellBox.between(cell, cell)).inflate(NEAR).clip(eye, end).orElse(null);
            if (point == null || point.distanceTo(eye) >= best) continue;
            best = point.distanceTo(eye);
            nearest = port;
        }
        return nearest;
    }

    /** The port that someone means who looks at a machine: the one that a click with a wire would take, or the one in front of a meter. */
    public static @Nullable Port aim(ItemStack tool, MachineBlockEntity machine, Vec3 eye, Vec3 hit) {
        if (!(tool.getItem() instanceof WireSpoolItem spool)) return tool.getItem() instanceof MeterItem ? port(machine, eye, hit) : null;
        PortKey port = spool.nearestPort(machine.getLevel(), machine.getBlockPos(), hit);
        return port == null ? null : machine.ports().stream().filter(p -> p.name().equals(port.port())).findFirst().orElse(null);
    }

    private static List<String> pin(ServerLevel level, MachineBlockEntity machine, Port port) {
        List<String> lines = new ArrayList<>(List.of(title(machine)));
        String[] number = port.name().split("\\.");
        lines.add(machine instanceof DataSwitch ? "Face " + number[0] + ", pin " + number[1] : name(port.bus()) + " pin");
        List<BlockKey> there = LevelNetwork.of(level).bus.plugged(Convert.key(machine.getBlockPos())).getOrDefault(port.name(), List.of());
        lines.add(there.isEmpty() ? "Nothing connected" : "To " + there.stream().map(at -> title(level, at)).collect(Collectors.joining(", ")));
        String sent = machine instanceof DataSwitch box ? box.sent(port.name()) : null;
        if (sent != null) lines.add("Last sent: " + sent);
        else if (!(machine instanceof DataSwitch)) lines.add(machine.reading());
        return lines;
    }

    private static List<String> wire(ServerLevel level, Wire wire) {
        String most = wire.bus() == Bus.POWER ? "Up to " + Machines.watts(wire.capacity()) : "Up to " + wire.capacity() + " bytes a tick";
        return List.of(spool(wire), title(level, wire.a()) + " to " + title(level, wire.b()), most);
    }

    private static String spool(Wire wire) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(wire.type())).getDescription().getString(); }

    private static String name(Bus bus) {
        return switch (bus) {
            case POWER -> "Power";
            case DATA -> "Data";
            case USB -> "USB";
            case ROTATION -> "Shaft";
            case WATER -> "Water";
            case STEAM -> "Steam";
        };
    }

    private static String title(Level level, PortKey end) { return end.port().isEmpty() ? "a loose end" : title(level, end.block()); }

    private static String title(Level level, BlockKey at) {
        BlockPos pos = Convert.pos(at);
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof MachineBlockEntity machine ? title(machine) : "something far away";
    }

    /** What a machine is, and its name on the network if someone gave it one. */
    private static String title(MachineBlockEntity machine) {
        String kind = machine.getBlockState().getBlock().getName().getString(), name = machine.address();
        return name.contains(",") ? kind : kind + " \"" + name + "\"";
    }
}
