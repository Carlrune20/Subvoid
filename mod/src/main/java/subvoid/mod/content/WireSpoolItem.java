package subvoid.mod.content;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import subvoid.api.Bus;
import subvoid.api.Cell;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Wiring;

/**
 * Places wires. Click a machine to start, any surfaces to bend around, and another machine to finish. Sneak and click a
 * machine to remove its wires, or anything else to cancel.
 */
public final class WireSpoolItem extends Item {
    private record Draft(ResourceKey<Level> dimension, Bus bus, PortKey start, List<Cell> stops) {}

    /** Unfinished wires by player. They are lost on restart, which is harmless. */
    private static final Map<UUID, Draft> DRAFTS = new HashMap<>();

    public final Bus bus;
    public final long capacity;

    public WireSpoolItem(Properties properties, Bus bus, long capacity) {
        super(properties);
        this.bus = bus;
        this.capacity = capacity;
    }

    /** Runs before the block reacts, so wiring a switch does not flip it. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        if (context.getLevel() instanceof ServerLevel level) player.displayClientMessage(click(level, player, context), true);
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    private Component click(ServerLevel level, Player player, UseOnContext context) {
        PortKey port = nearestPort(level, context);
        if (player.isSecondaryUseActive()) {
            if (port != null) return message("cut", Wiring.cutAt(level, context.getClickedPos(), port.port()));
            DRAFTS.remove(player.getUUID());
            return message("cancelled");
        }
        Draft draft = DRAFTS.get(player.getUUID());
        if (draft == null || draft.bus != bus || !draft.dimension.equals(level.dimension())) {
            if (port == null) return message("no_port");
            DRAFTS.put(player.getUUID(), new Draft(level.dimension(), bus, port, List.of()));
            return message("started");
        }
        if (port == null) {
            Vec3 out = context.getClickLocation().add(Vec3.atLowerCornerOf(context.getClickedFace().getNormal()).scale(0.5 / Cell.PER_BLOCK));
            List<Cell> stops = new ArrayList<>(draft.stops);
            stops.add(new Cell(cell(out.x), cell(out.y), cell(out.z)));
            DRAFTS.put(player.getUUID(), new Draft(draft.dimension, bus, draft.start, List.copyOf(stops)));
            return message("bend");
        }
        Wiring.Outcome outcome = Wiring.connect(level, draft.start, port, draft.stops, BuiltInRegistries.ITEM.getKey(this).toString(), capacity);
        if (outcome == Wiring.Outcome.CONNECTED) DRAFTS.remove(player.getUUID());
        return message(outcome.key);
    }

    private PortKey nearestPort(ServerLevel level, UseOnContext context) {
        if (!(level.getBlockEntity(context.getClickedPos()) instanceof MachineBlockEntity machine)) return null;
        PortKey nearest = null;
        double best = Double.MAX_VALUE;
        for (Port port : machine.ports()) {
            if (port.bus() != bus) continue;
            Cell cell = port.cell(Convert.key(context.getClickedPos()));
            double distance = context.getClickLocation().distanceToSqr(
                    (cell.x() + 0.5) / Cell.PER_BLOCK, (cell.y() + 0.5) / Cell.PER_BLOCK, (cell.z() + 0.5) / Cell.PER_BLOCK);
            if (distance >= best) continue;
            best = distance;
            nearest = new PortKey(Convert.key(context.getClickedPos()), port.name());
        }
        return nearest;
    }

    private static int cell(double coordinate) { return (int) Math.floor(coordinate * Cell.PER_BLOCK); }

    private static Component message(String key, Object... values) { return Component.translatable("subvoid.wire." + key, values); }
}
