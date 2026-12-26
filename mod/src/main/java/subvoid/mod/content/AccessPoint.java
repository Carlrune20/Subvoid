package subvoid.mod.content;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Frame;
import subvoid.api.Machine;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.Radio;
import subvoid.mod.Convert;
import subvoid.mod.wiring.LevelNetwork;
import subvoid.sim.shell.Computer;

/** Lets computers with a radio card onto the network that it is wired to, if they know its name and its key. */
public final class AccessPoint extends MachineBlockEntity {
    private static final int RANGE = 32, CHECK_TICKS = 10, REPAIR_TICKS = 200;
    private static final long DEMAND = 15_000;
    private static final String NETWORK = "network", KEY = "key";

    private boolean powered, clear = true;
    private int damaged;

    AccessPoint(BlockPos pos, BlockState state) { super(pos, state); }

    @Override public Set<String> settingNames() { return Set.of(NAME, NETWORK, KEY); }
    @Override public Radio radio() { return active() ? new Radio(0, RANGE, network(), setting(KEY), true) : null; }
    @Override protected String state() { return active() ? network() : "0"; }
    @Override public PowerSpec power(String port) { return port.equals("power") ? PowerSpec.load(DEMAND, 1) : PowerSpec.NONE; }

    /** The name of its wireless network. */
    private String network() { return setting(NETWORK).isEmpty() ? "wifi-" + Router.number(worldPosition) : setting(NETWORK); }

    /** Takes a new name and a new key. */
    @Override
    public void receive(String port, Frame frame) {
        String[] words = frame.body().strip().split("\\s+");
        if (!frame.topic().equals(Frame.SET) || !frame.to().equals(address()) || words.length > 2 || !words[0].matches("[A-Za-z][A-Za-z0-9_-]{0,23}")) return;
        configure(NETWORK, words[0]);
        configure(KEY, words.length > 1 ? words[1] : "");
    }

    @Override
    public void powered(String port, PowerResult result) {
        if (!port.equals("power")) return;
        powered = result.received() * 2 >= DEMAND;
        boolean on = powered && clear && damaged == 0;
        if (on == active()) return;
        active(on);
        rejoin();
    }

    @Override
    protected void run(Outbox outbox) {
        if (damaged > 0) damaged--;
        if (level.getGameTime() % CHECK_TICKS == 0) clear = !Devices.jammed((ServerLevel) level, worldPosition);
    }

    @Override public void pulse(double strength) { damaged = REPAIR_TICKS; }

    @Override
    public String reading() { return "network " + network() + ", " + (setting(KEY).isEmpty() ? "open" : "locked") + ", " + (!powered ? "no power" : damaged > 0 ? "knocked out" : clear ? "working" : "jammed"); }

    /**
     * Tells a computer which access points its radio hears, and returns what the radio should do. A data wire goes before a wireless network,
     * so that nobody joins two networks by accident.
     *
     * @param channel what it does without a wireless network
     */
    static @Nullable Radio wireless(ServerLevel level, BlockKey at, Computer computer, Radio channel) {
        var bus = LevelNetwork.of(level).bus;
        List<Computer.Station> stations = new ArrayList<>();
        String[] wanted = computer.wifi();
        String linked = "";
        boolean wired = wanted != null && bus.plugged(at).containsKey("data");
        for (Machine machine : bus.machines()) {
            if (!(machine instanceof AccessPoint point) || !point.active()) continue;
            int distance = (int) Math.sqrt(point.worldPosition.distSqr(Convert.pos(at)));
            if (distance > Math.min(RANGE, channel.range())) continue;
            stations.add(new Computer.Station(point.network(), !point.setting(KEY).isEmpty(), distance));
            if (wanted != null && !wired && point.network().equals(wanted[0]) && point.setting(KEY).equals(wanted[1])) linked = wanted[0];
        }
        stations.sort(Comparator.comparingInt(Computer.Station::distance));
        computer.stations(stations, linked);
        return wanted == null ? channel : wired ? null : new Radio(0, channel.range(), wanted[0], wanted[1], false);
    }
}
