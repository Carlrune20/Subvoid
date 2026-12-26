package subvoid.mod.content;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import subvoid.api.Machine;
import subvoid.api.PortKey;
import subvoid.mod.Convert;
import subvoid.mod.wiring.LevelNetwork;

/** The machines that people without a player can work, and what they are good for. */
public final class Controls {
    public enum Kind { LIGHT, DOOR, BREAKER, LANTERN }

    /** @param on whether it is on now. A breaker that has tripped is off */
    public record Control(MachineBlockEntity machine, Kind kind, boolean on) {
        public BlockPos at() { return machine.getBlockPos(); }

        public void use() {
            if (machine instanceof Lights.Light light) light.tell(light.glow().on() ? "0" : "1");
            else machine.use();
        }
    }

    private Controls() {}

    /** All of them within reach, the closest first. A switch counts as what it is wired to. */
    public static List<Control> near(ServerLevel level, Vec3 center, double reach) {
        List<Control> found = new ArrayList<>();
        LevelNetwork network = LevelNetwork.of(level);
        network.near(center, reach, (machine, strength) -> {
            switch (machine) {
                case Machines.Switch wall -> {
                    List<Machine> worked = network.bus.connected(new PortKey(Convert.key(wall.getBlockPos()), "data")).stream().map(network.bus::machine).filter(other -> wall.setting("target").isEmpty() || other.address().equals(wall.setting("target"))).toList();
                    if (worked.stream().anyMatch(other -> other instanceof Doors.Drive || other instanceof Shifting.Gearshift)) found.add(new Control(wall, Kind.DOOR, wall.active()));
                    else if (worked.stream().anyMatch(Lights.Light.class::isInstance)) found.add(new Control(wall, Kind.LIGHT, wall.active()));
                }
                case Machines.Breaker breaker -> { if (breaker.tripped()) found.add(new Control(breaker, Kind.BREAKER, false)); }
                case Lights.Lantern lantern -> found.add(new Control(lantern, Kind.LANTERN, lantern.glow().on()));
                default -> {}
            }
        });
        found.sort((a, b) -> Double.compare(a.at().distToCenterSqr(center), b.at().distToCenterSqr(center)));
        return found;
    }

    /** Computers where someone is logged in and nothing runs, the closest first. */
    public static List<ComputerMachine> computers(ServerLevel level, Vec3 center, double reach) {
        List<ComputerMachine> found = new ArrayList<>();
        LevelNetwork.of(level).near(center, reach, (machine, strength) -> { if (machine instanceof ComputerMachine computer && computer.waits()) found.add(computer); });
        found.sort((a, b) -> Double.compare(a.getBlockPos().distToCenterSqr(center), b.getBlockPos().distToCenterSqr(center)));
        return found;
    }
}
