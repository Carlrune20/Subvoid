package subvoid.mod.content;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Bus;
import subvoid.api.Cell;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.blueprint.WireRouter;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Wiring;

/**
 * Places wires. Click a machine to start, any surfaces to bend around, and another machine to finish. Click the air to
 * choose whether the next part hangs in the air or lies on surfaces. Sneak and click a
 * machine to remove its wires, or anything else to take back the last bend or cancel. Hit a wire to remove it, or
 * anything while a wire is unfinished to give that up.
 */
public final class WireSpoolItem extends Item {
    /**
     * A wire that a player has begun.
     *
     * @param hang whether the next part hangs in the air
     */
    public record Draft(ResourceKey<Level> dimension, Bus bus, PortKey start, List<WireRouter.Stop> stops, boolean hang) {
        public List<WireRouter.Stop> with(Cell stop) { return Stream.concat(stops.stream(), Stream.of(new WireRouter.Stop(stop, hang))).toList(); }

        private Draft to(List<WireRouter.Stop> stops) { return new Draft(dimension, bus, start, stops, hang); }
    }

    /** Unfinished wires by player. They are lost on restart, which is harmless. */
    private static final Map<UUID, Draft> DRAFTS = new HashMap<>();
    /** The unfinished wire of the player at this computer, for what it shows. */
    public static @Nullable Draft mine;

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
        if (context.getLevel() instanceof ServerLevel) player.displayClientMessage(click(DRAFTS.get(player.getUUID()), draft -> DRAFTS.put(player.getUUID(), draft), player, context), true);
        else click(mine, draft -> mine = draft, player, context);
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    /** Clicks the air. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Draft draft = level.isClientSide ? mine : DRAFTS.get(player.getUUID());
        if (draft == null || !fits(draft, level)) return InteractionResultHolder.pass(stack);
        Draft now = new Draft(draft.dimension, draft.bus, draft.start, draft.stops, !draft.hang);
        if (level.isClientSide) mine = now;
        else {
            DRAFTS.put(player.getUUID(), now);
            player.displayClientMessage(message(now.hang ? "hang" : "lie"), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Both sides follow what the player does, but only the server changes the world. */
    private Component click(@Nullable Draft draft, Consumer<Draft> keep, Player player, UseOnContext context) {
        Level level = context.getLevel();
        PortKey port = nearestPort(level, context.getClickedPos(), context.getClickLocation());
        if (player.isSecondaryUseActive()) {
            if (port != null) return message("cut", level instanceof ServerLevel server ? Wiring.cutAt(server, context.getClickedPos(), port.port()) : 0);
            boolean bent = draft != null && !draft.stops.isEmpty();
            keep.accept(bent ? draft.to(draft.stops.subList(0, draft.stops.size() - 1)) : null);
            return message(bent ? "unbent" : "cancelled");
        }
        if (draft == null || !fits(draft, level)) {
            if (port == null) return message("no_port");
            keep.accept(new Draft(level.dimension(), bus, port, List.of(), false));
            return message("started");
        }
        if (port == null) {
            keep.accept(draft.to(draft.with(onSurface(context.getClickLocation(), context.getClickedFace()))));
            return message("bend");
        }
        Wiring.Outcome outcome = level instanceof ServerLevel server ? Wiring.connect(server, draft.start, port, draft.stops, draft.hang, BuiltInRegistries.ITEM.getKey(this).toString(), capacity)
                : Wiring.plan(level, draft.start, port, draft.stops, draft.hang).outcome();
        if (outcome == Wiring.Outcome.CONNECTED) {
            if (level instanceof ServerLevel server) for (PortKey end : List.of(draft.start, port)) CellBank.touch(server, end);
            keep.accept(null);
        }
        return message(outcome.key);
    }

    static void giveUp(Player player) { if (DRAFTS.remove(player.getUUID()) != null) player.displayClientMessage(message("cancelled"), true); }

    /** Whether a click with this spool goes on with the draft. */
    public boolean fits(Draft draft, Level level) { return draft.bus == bus && draft.dimension.equals(level.dimension()); }

    /** The cell in front of a point on a surface. */
    public static Cell onSurface(Vec3 point, Direction face) {
        Vec3 out = point.add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5 / Cell.PER_BLOCK));
        return new Cell(cell(out.x), cell(out.y), cell(out.z));
    }

    /** The port that a click on a machine means, or null if none of them takes this wire. */
    public @Nullable PortKey nearestPort(Level level, BlockPos pos, Vec3 point) {
        if (!(level.getBlockEntity(pos) instanceof MachineBlockEntity machine)) return null;
        PortKey nearest = null;
        double best = Double.MAX_VALUE;
        for (Port port : machine.ports()) {
            if (port.bus() != bus) continue;
            Cell cell = port.cell(Convert.key(pos));
            double distance = point.distanceToSqr(
                    (cell.x() + 0.5) / Cell.PER_BLOCK, (cell.y() + 0.5) / Cell.PER_BLOCK, (cell.z() + 0.5) / Cell.PER_BLOCK);
            if (distance >= best) continue;
            best = distance;
            nearest = new PortKey(Convert.key(pos), port.name());
        }
        return nearest;
    }

    private static int cell(double coordinate) { return (int) Math.floor(coordinate * Cell.PER_BLOCK); }

    private static Component message(String key, Object... values) { return Component.translatable("subvoid.wire." + key, values); }
}
