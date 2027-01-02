package subvoid.dev;

import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredBlock;
import subvoid.mod.Subvoid;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Content;
import subvoid.mod.content.Directory;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.Terminal;
import subvoid.sim.net.Ip;
import subvoid.sim.net.Net;
import subvoid.sim.net.Subnet;

/** Computers on several networks, joined by routers, access points and dishes. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class NetworkTests {
    private static final BlockPos GENERATOR = new BlockPos(2, 2, 2), ROUTER = new BlockPos(8, 2, 6), FAR_ROUTER = new BlockPos(12, 2, 6), DESK = new BlockPos(4, 2, 12), LAB = new BlockPos(11, 2, 12),
            DISH = new BlockPos(8, 2, 2), FAR_DISH = new BlockPos(13, 2, 2);
    private static final long DATA = 256;

    private NetworkTests() {}

    private static void machine(GameTestHelper t, BlockPos at, DeferredBlock<MachineBlock> block, String... settings) {
        BlockState state = ((Block) block.get()).defaultBlockState().setValue(MachineBlock.Facing.FACING, Direction.NORTH);
        t.setBlock(at, state.hasProperty(MachineBlock.Mounted.FACE) ? state.setValue(MachineBlock.Mounted.FACE, AttachFace.FLOOR) : state);
        BusTests.machine(t, at).loadWithComponents(BusTests.settings(settings), t.getLevel().registryAccess());
        BusTests.connect(t, GENERATOR, "power", at, "power", 2_000_000);
    }

    private static void start(GameTestHelper t) {
        BusTests.floor(t);
        t.setBlock(GENERATOR, Content.GENERATOR.get().defaultBlockState().setValue(MachineBlock.ACTIVE, true));
    }

    private static void run(GameTestHelper t, BlockPos at, String line) { ((ComputerMachine) BusTests.machine(t, at)).act(ComputerMachine.Action.TYPE, line); }

    private static String shown(GameTestHelper t, BlockPos at) { return String.join("|", ((Terminal) BusTests.machine(t, at)).current().lines()); }

    /** Whether someone could type there, and the last words are these. */
    private static void says(GameTestHelper t, BlockPos at, String words) { t.assertTrue(((ComputerMachine) BusTests.machine(t, at)).waits() && shown(t, at).contains(words), "It shows " + shown(t, at)); }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void routerJoinsTwoNetworks(GameTestHelper t) {
        start(t);
        machine(t, ROUTER, Content.ROUTER, "name", "hub", "/etc/network", "1 10.1.1.1/24 office\n2 10.1.2.1/24 lab\n", "/etc/firewall", "deny office lab ssh\n");
        machine(t, DESK, Content.TERMINAL, "name", "desk");
        machine(t, LAB, Content.TERMINAL, "name", "bench", "/share/plan", "dig here\n");
        BusTests.connect(t, ROUTER, "1", DESK, "data", DATA);
        BusTests.connect(t, ROUTER, "2", LAB, "data", DATA);
        t.startSequence().thenIdle(100).thenExecute(() -> run(t, DESK, "clear; ping bench.lab")).thenWaitUntil(() -> says(t, DESK, "ticks"))
                .thenExecute(() -> run(t, DESK, "clear; fetch bench.lab plan; cat plan")).thenWaitUntil(() -> says(t, DESK, "dig here"))
                .thenExecute(() -> run(t, DESK, "clear; mail bench.lab hello; echo sent")).thenWaitUntil(() -> says(t, DESK, "sent"))
                .thenExecute(() -> run(t, LAB, "clear; mail")).thenWaitUntil(() -> says(t, LAB, "desk"))
                // The router has a shell of its own, and its rules hold.
                .thenExecute(() -> run(t, DESK, "clear; ssh hub cat /etc/leases")).thenWaitUntil(() -> says(t, DESK, "bench"))
                .thenExecute(() -> run(t, DESK, "clear; ssh bench.lab; echo over")).thenWaitUntil(() -> says(t, DESK, "over"))
                .thenExecute(() -> t.assertTrue(shown(t, DESK).contains("bench.lab"), "The firewall let it through: " + shown(t, DESK))).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void accessPointTakesThoseWithTheKey(GameTestHelper t) {
        start(t);
        BlockPos point = new BlockPos(13, 2, 10);
        machine(t, ROUTER, Content.ROUTER, "name", "hub", "/etc/network", "1 10.1.1.1/24 office\n");
        machine(t, point, Content.ACCESS_POINT, "name", "roof", "network", "LAB-3", "key", "secret");
        machine(t, DESK, Content.TERMINAL, "name", "desk", "parts", "basic_processor basic_memory basic_radio");
        BusTests.connect(t, ROUTER, "1", point, "data", DATA);
        t.startSequence().thenIdle(100).thenExecute(() -> t.assertTrue(BusTests.machine(t, point).reading().endsWith("working") && BusTests.machine(t, DESK).radio() != null, BusTests.machine(t, point).reading() + ", the radio of the terminal: " + BusTests.machine(t, DESK).radio())).thenExecute(() -> run(t, DESK, "wifi")).thenWaitUntil(() -> says(t, DESK, "LAB-3"))
                .thenExecute(() -> run(t, DESK, "wifi join LAB-3 wrong")).thenIdle(100).thenExecute(() -> run(t, DESK, "clear; ip")).thenIdle(20)
                .thenExecute(() -> t.assertTrue(!shown(t, DESK).contains("10.1.1."), "It got in with the wrong key: " + shown(t, DESK)))
                .thenExecute(() -> run(t, DESK, "wifi join LAB-3 secret")).thenIdle(100).thenExecute(() -> run(t, DESK, "clear; ip")).thenWaitUntil(() -> says(t, DESK, "10.1.1."))
                .thenExecute(() -> run(t, DESK, "clear; echo 'NEW other' > /dev/roof")).thenIdle(60)
                .thenExecute(() -> t.assertTrue(BusTests.machine(t, point).reading().startsWith("network NEW, locked"), BusTests.machine(t, point).reading())).thenSucceed();
    }

    /** One dish links to another, and the other place is far away and not loaded. */
    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void dishesLinkPlaces(GameTestHelper t) {
        start(t);
        machine(t, ROUTER, Content.ROUTER, "name", "hub", "/etc/network", "place home\n1 10.1.1.1/24 office\n");
        machine(t, FAR_ROUTER, Content.ROUTER, "name", "other", "/etc/network", "place away\n1 10.2.1.1/24 lab\n");
        machine(t, DISH, Content.DISH);
        machine(t, FAR_DISH, Content.DISH);
        machine(t, DESK, Content.TERMINAL, "name", "desk");
        machine(t, LAB, Content.TERMINAL, "name", "bench");
        BusTests.connect(t, ROUTER, "1", DESK, "data", DATA);
        BusTests.connect(t, ROUTER, "4", DISH, "data", DATA);
        BusTests.connect(t, FAR_ROUTER, "1", LAB, "data", DATA);
        BusTests.connect(t, FAR_ROUTER, "4", FAR_DISH, "data", DATA);
        Directory directory = Directory.of(t.getLevel());
        BlockPos gone = t.absolutePos(DISH).offset(700, 0, 0);
        directory.dish(gone, "", List.of(Net.told("10.3.1.0/24 1 deep vault")));
        directory.host(gone.below(9), "watch", Ip.parse("10.3.1.9"), true, Map.of("log", "nobody came back\n"), List.of("admin"));
        directory.guard(gone.below(8), List.of(Subnet.parse("10.3.1.0/24")), "deny all deep ssh\n");
        t.startSequence().thenWaitUntil(() -> t.assertTrue(directory.behind(t.absolutePos(FAR_DISH)).stream().anyMatch(route -> route.place().equals("away")), "The world knows " + directory.behind(t.absolutePos(FAR_DISH)) + ", " + BusTests.machine(t, FAR_DISH).reading()))
                .thenIdle(200).thenExecute(() -> run(t, DESK, "networks")).thenIdle(100).thenExecute(() -> says(t, DESK, "vault"))
                .thenExecute(() -> run(t, DESK, "clear; ssh bench.lab.away cat /etc/name; ping bench.lab.away")).thenWaitUntil(() -> says(t, DESK, "ticks")).thenExecute(() -> says(t, DESK, "bench"))
                .thenExecute(() -> run(t, DESK, "clear; fetch watch.deep.vault log; cat log")).thenWaitUntil(() -> says(t, DESK, "nobody came back"))
                .thenExecute(() -> run(t, DESK, "clear; mail watch.deep.vault 'are you there'; echo sent")).thenWaitUntil(() -> says(t, DESK, "sent"))
                .thenExecute(() -> t.assertTrue(directory.save(new CompoundTag(), t.getLevel().registryAccess()).toString().contains("are you there"), "The letter is lost: " + shown(t, DESK))).thenSucceed();
    }

    /** Whoever knows the name of a network can join it, and its dishes pass on what comes from further away than one of them reaches. */
    @GameTest(template = "empty", batch = "dishes_join", timeoutTicks = 2400)
    public static void dishesJoinANetwork(GameTestHelper t) {
        start(t);
        machine(t, ROUTER, Content.ROUTER, "name", "hub", "/etc/network", "place den\n1 10.9.1.1/24 office\n");
        machine(t, DISH, Content.DISH);
        machine(t, DESK, Content.TERMINAL, "name", "desk");
        BusTests.connect(t, ROUTER, "1", DESK, "data", DATA);
        BusTests.connect(t, ROUTER, "4", DISH, "data", DATA);
        Directory directory = Directory.of(t.getLevel());
        BlockPos near = t.absolutePos(DISH).offset(0, 0, 900), far = near.offset(0, 0, 900);
        directory.dish(near, "Nyx-Test01", List.of(Net.told("10.4.1.0/24 1 deep cellar")));
        directory.dish(far, "Nyx-Test01", List.of(Net.told("10.5.1.0/24 1 deep attic")));
        t.startSequence().thenIdle(300).thenExecute(() -> run(t, DESK, "networks")).thenIdle(60)
                .thenExecute(() -> t.assertTrue(!shown(t, DESK).contains("cellar"), "It is on a network that it did not join: " + shown(t, DESK)))
                .thenExecute(() -> run(t, DESK, "clear; ssh hub \"echo Nyx-Test01 > /dev/dish0\""))
                .thenWaitUntil(() -> t.assertTrue(BusTests.machine(t, DISH).reading().startsWith("network Nyx-Test01, reaches 2"), BusTests.machine(t, DISH).reading() + " and " + shown(t, DESK))).thenIdle(200)
                .thenExecute(() -> run(t, DESK, "clear; networks")).thenWaitUntil(() -> says(t, DESK, "attic")).thenExecute(() -> says(t, DESK, "cellar")).thenSucceed();
    }
}
