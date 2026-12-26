package subvoid.mod.content;

import it.unimi.dsi.fastutil.HashCommon;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.api.Frame;
import subvoid.sim.hardware.Housing;
import subvoid.sim.shell.Lodestar;

/** A computer that joins the networks on its four ports. It has no screen, so people log in to it from another computer. */
public final class Router extends ComputerMachine {
    public static final List<String> PORTS = List.of("1", "2", "3", "4");
    /** Chunks between places of one kind. Addresses of those further apart than sixteen times this can be the same. */
    private static final int REGION = 28, REGIONS = 16;
    /** Third numbers of addresses below this are for places that the world makes. */
    private static final int OWN = 16;

    Router(BlockPos pos, BlockState state) {
        super(pos, state, Housing.ROUTER);
        computer.router(PORTS, this::emit);
    }

    /** The second number of all addresses around here. */
    public static int region(BlockPos pos) {
        ChunkPos chunk = new ChunkPos(pos);
        return Math.floorMod(Math.floorDiv(chunk.x, REGION), REGIONS) * REGIONS + Math.floorMod(Math.floorDiv(chunk.z, REGION), REGIONS);
    }

    /** A number with four digits that hardly anything else nearby has. */
    static int number(BlockPos pos) { return 1000 + Math.floorMod(HashCommon.mix(pos.asLong()), 9000); }

    @Override
    Map<String, String> usual() {
        StringBuilder text = new StringBuilder("# The place, if others should find it by name\n# place " + "base-" + number(worldPosition) + "\n# Each port, its address and the name of its network\n");
        int from = OWN + number(worldPosition) % ((256 - OWN) / PORTS.size()) * PORTS.size();
        for (int i = 0; i < PORTS.size(); i++) text.append(PORTS.get(i)).append(" 10.").append(region(worldPosition)).append('.').append(from + i).append(".1/24 net").append(from + i).append('\n');
        return setting(NAME).isEmpty() ? Map.of(Lodestar.SUBNETS, text.toString(), Lodestar.NAME, "router-" + number(worldPosition) + "\n") : Map.of(Lodestar.SUBNETS, text.toString());
    }

    @Override public void receive(String port, Frame frame) { computer.heard(port, frame); }

    @Override protected void report(Outbox outbox, String port, Frame frame) { PORTS.forEach(each -> outbox.send(each, frame)); }
}
