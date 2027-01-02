package subvoid.mod.places;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import subvoid.mod.content.Content;
import subvoid.mod.content.Directory;
import subvoid.mod.content.Dish;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Router;
import subvoid.sim.net.Address;
import subvoid.sim.net.Ip;
import subvoid.sim.net.Net;
import subvoid.sim.net.Subnet;
import subvoid.sim.shell.Computer;
import subvoid.sim.shell.Lodestar;

/** Looks up which computers the world will make in places where nobody was yet, so that a dish can reach them. */
final class Survey {
    private static final String FILE = "/";
    /** Chunks between two places where it looks. */
    private static final int REACH = Directory.RANGE / 16;

    private record Machine(BlockPos pos, BlockState state, CompoundTag settings, int level) {}

    private Survey() {}

    /** Looks at one more place within reach of a dish, or of those that pass on what they hear to it, if there is one that it did not look at yet. */
    static void next(ServerLevel level, BlockPos dish) {
        Directory directory = Directory.of(level);
        if (!next(level, directory, dish)) directory.reached(dish, each -> true).stream().anyMatch(each -> next(level, directory, each));
    }

    /** Returns whether there was one. */
    private static boolean next(ServerLevel level, Directory directory, BlockPos dish) {
        var state = level.getChunkSource().getGeneratorState();
        ChunkPos here = new ChunkPos(dish);
        for (Holder<StructureSet> set : state.possibleStructureSets()) {
            if (!(set.value().placement() instanceof RandomSpreadStructurePlacement placement) || set.value().structures().stream().noneMatch(entry -> entry.structure().value() instanceof Compound || entry.structure().value() instanceof Warehouse)) continue;
            int step = placement.spacing();
            for (int x = -REACH; x <= REACH + step; x += step) for (int z = -REACH; z <= REACH + step; z += step) {
                ChunkPos chunk = placement.getPotentialStructureChunk(state.getLevelSeed(), here.x + x, here.z + z);
                if (chunk.getChessboardDistance(here) > REACH || !placement.isStructureChunk(state, chunk.x, chunk.z) || !directory.survey(chunk.toLong())) continue;
                // Asked from here, the server would wait for the answer
                CompletableFuture.supplyAsync(() -> level.getChunkSource().getChunkFuture(chunk.x, chunk.z, ChunkStatus.STRUCTURE_STARTS, true), Util.backgroundExecutor()).thenCompose(found -> found)
                        .thenAcceptAsync(found -> found.ifSuccess(there -> there.getAllStarts().values().forEach(start -> note(level, directory, start.getPieces()))), level.getServer());
                return true;
            }
        }
        return false;
    }

    /** Writes down what one building has. What someone saw there since is left as it is. */
    static void note(ServerLevel world, Directory directory, List<StructurePiece> pieces) {
        List<Machine> machines = new ArrayList<>();
        for (StructurePiece piece : pieces) if (piece instanceof PartPiece part) part.machines(world, (pos, state, settings, level) -> machines.add(new Machine(pos, state, settings, level)));
        Map<Integer, Subnet> nets = new TreeMap<>();
        List<Net.Route> routes = new ArrayList<>();
        for (Machine machine : machines) {
            if (!machine.state.is(Content.ROUTER.get())) continue;
            Net net = new Net((port, frame) -> {}, frame -> {});
            net.router(Router.PORTS);
            net.subnets(machine.settings.getString(FILE + Lodestar.SUBNETS));
            Address own = net.address(Router.PORTS.getFirst());
            if (own == null) continue;
            nets.put(machine.level, own.subnet());
            routes.add(new Net.Route(own.subnet(), machine.level + 1, "", "", net.area(0), net.place()));
            if (!directory.knows(machine.pos)) directory.guard(machine.pos, List.of(own.subnet()), machine.settings.getString(FILE + Lodestar.FIREWALL));
        }
        Set<Ip> taken = new HashSet<>();
        for (Machine machine : machines) {
            String name = machine.settings.getString(MachineBlockEntity.NAME);
            Subnet net = nets.get(machine.level);
            if (name.isEmpty() || net == null || directory.knows(machine.pos) || !Directory.computer(machine.state)) continue;
            Address chosen = Address.parse(machine.settings.getString(FILE + Lodestar.ADDRESS).strip());
            Ip ip = chosen != null ? chosen.ip() : Net.free(net, name, each -> !taken.contains(each) && !each.equals(net.first().plus(1)));
            if (ip == null) continue;
            taken.add(ip);
            Map<String, String> shared = new HashMap<>();
            String folder = FILE + Lodestar.SHARE + "/";
            for (String key : machine.settings.getAllKeys()) if (key.startsWith(folder)) shared.put(key.substring(folder.length()), machine.settings.getString(key));
            directory.host(machine.pos, name, ip, Directory.system(machine.state), new TreeMap<>(shared), Computer.mailboxes(machine.settings.getString(FILE + Lodestar.USERS)));
        }
        for (Machine machine : machines) if (machine.state.is(Content.DISH.get()) && !directory.knows(machine.pos)) directory.dish(machine.pos, machine.settings.getString(Dish.NETWORK), routes);
    }
}
