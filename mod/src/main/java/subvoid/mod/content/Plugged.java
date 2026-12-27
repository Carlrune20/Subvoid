package subvoid.mod.content;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Cell;
import subvoid.api.Flow;
import subvoid.api.Machine;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.Side;
import subvoid.api.Wire;
import subvoid.mod.Convert;
import subvoid.mod.wiring.LevelNetwork;

/** A cell or a field case that someone carries, on a cable to a machine. It works like a battery on the wires of that machine until they walk away. */
public final class Plugged implements Machine {
    private static final double CABLE = 6;
    private static final long CAPACITY = 2_000_000;
    private static final List<Port> PORTS = List.of(new Port("power", Bus.POWER, Flow.BOTH, Side.UP, 3, 3, 1));

    /** Everyone has one cable. */
    private static final Map<UUID, Plugged> CABLES = new HashMap<>();

    private final ServerPlayer owner;
    private final ItemStack stack;
    private final MachineBlockEntity machine;
    private final ServerLevel level;
    /** Where it is on the network. */
    private final BlockKey at;
    private final Wire wire;

    private Plugged(ServerPlayer owner, ItemStack stack, MachineBlockEntity machine, Port port) {
        this.owner = owner;
        this.stack = stack;
        this.machine = machine;
        level = owner.serverLevel();
        // Machines have their own places on the network, so it takes a free one above the world, where nobody can build.
        BlockPos pos = machine.getBlockPos().atY(level.getMaxBuildHeight());
        while (LevelNetwork.of(level).bus.machine(Convert.key(pos)) != null) pos = pos.above();
        at = Convert.key(pos);
        wire = new Wire(UUID.randomUUID(), Content.POWER_WIRES.getFirst().getId().toString(), Bus.POWER, new PortKey(at, PORTS.getFirst().name()), new PortKey(Convert.key(machine.getBlockPos()), port.name()),
                CAPACITY, List.of(new Cell(0, 0, 0)));
    }

    /** Someone clicks a machine with something that holds charge. Clicking the same machine again takes out the cable. */
    static InteractionResult use(ItemStack stack, UseOnContext context) {
        if (!(context.getLevel().getBlockEntity(context.getClickedPos()) instanceof MachineBlockEntity machine)) return InteractionResult.PASS;
        Port port = Tablet.port(machine, Bus.POWER);
        // Cells of older worlds can still be in a stack. Those have to be taken apart first.
        if (port == null || stack.getCount() > 1) return InteractionResult.PASS;
        if (context.getPlayer() instanceof ServerPlayer player) {
            Plugged before = CABLES.get(player.getUUID());
            if (before != null) before.unplug();
            if (before == null || before.stack != stack || before.machine != machine) {
                Plugged now = new Plugged(player, stack, machine, port);
                CABLES.put(player.getUUID(), now);
                CellBank.touch(now.level, now.wire.b());
                LevelNetwork.of(now.level).bus.add(now.at, now);
                LevelNetwork.of(now.level).bus.add(now.wire);
                player.displayClientMessage(Component.translatable("subvoid.tablet.plugged", machine.getBlockState().getBlock().getName()), true);
            }
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    public static void onServerStopped(ServerStoppedEvent event) { CABLES.clear(); }

    private void unplug() {
        var bus = LevelNetwork.of(level).bus;
        bus.remove(wire.id());
        bus.remove(at, this);
        CABLES.remove(owner.getUUID(), this);
        owner.displayClientMessage(Component.translatable("subvoid.tablet.unplugged"), true);
    }

    private boolean holds() {
        return !owner.isRemoved() && owner.isAlive() && owner.level() == level && !machine.isRemoved() && owner.position().closerThan(machine.getBlockPos().getCenter(), CABLE)
                && owner.getInventory().items.stream().anyMatch(carried -> carried == stack);
    }

    /** What it works with now. An open case is out of use, because its owner moves the cells around. */
    private List<ItemStack> cells() {
        if (stack.getItem() instanceof PowerCellItem) return List.of(stack);
        return stack.getItem() instanceof CellCaseItem && !(owner.containerMenu instanceof CellMenu) ? CellCaseItem.cells(stack) : List.of();
    }

    @Override public List<Port> ports() { return PORTS; }
    @Override public void control(Outbox outbox) { if (!holds()) unplug(); }
    @Override public PowerSpec power(String port) { return PowerCell.power(cells()); }

    @Override
    public void powered(String port, PowerResult result) {
        List<ItemStack> cells = cells();
        if (result.charged() == 0 || cells.isEmpty()) return;
        PowerCell.flow(cells, result.charged());
        if (stack.getItem() instanceof CellCaseItem) CellCaseItem.cells(stack, cells);
    }
}
