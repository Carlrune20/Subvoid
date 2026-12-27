package subvoid.dev;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.api.BlockKey;
import subvoid.mod.Subvoid;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.ScreenView;
import subvoid.mod.content.Terminal;
import subvoid.mod.wiring.SitePlacer;
import subvoid.sim.hardware.Housing;
import subvoid.sim.hardware.Socket;
import subvoid.sim.shell.Disk;

/** The test hall, built from the editor's file. Every part has to work where it should and fail where it should. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class HallTests {
    /** Ticks that a whole tour of the hall may take. */
    private static final int TOUR = 2000;
    private static final BlockKey TERMINAL_HDD = new BlockKey(25, 3, 1), TERMINAL_TAPE = new BlockKey(27, 3, 1), TERMINAL_SSD = new BlockKey(29, 3, 1);
    private static final BlockKey ELEVATOR = new BlockKey(44, 12, 5), DOOR = new BlockKey(23, 5, 5), DOORWAY = new BlockKey(23, 2, 5), BIG_DOOR = new BlockKey(48, 12, 5), SWING_DOOR = new BlockKey(22, 12, 4);
    private static final BlockKey DESKTOP = new BlockKey(25, 3, 10), DESKTOP_SCREEN = new BlockKey(25, 4, 10), RACK = new BlockKey(31, 2, 10), RUGGED = new BlockKey(33, 3, 10), PROGRAMMER = new BlockKey(26, 3, 10), LISTENER = new BlockKey(28, 4, 1);
    private static final BlockKey BARRIER_VALVE = new BlockKey(5, 10, 10), VALVE = new BlockKey(23, 4, 10), WINCH = new BlockKey(44, 10, 8);

    private HallTests() {}

    @GameTest(template = "empty_hall", timeoutTicks = TOUR)
    public static void hallFacingNorth(GameTestHelper t) throws IOException { new Hall(t, Rotation.NONE, new BlockPos(1, 0, 1)).tour(); }

    @GameTest(template = "empty_hall", timeoutTicks = TOUR)
    public static void hallTurnedOnce(GameTestHelper t) throws IOException { new Hall(t, Rotation.CLOCKWISE_90, new BlockPos(13, 0, 1)).tour(); }

    private static final class Hall {
        private final GameTestHelper t;
        private final Level level;
        private final Rotation rotation;
        private final BlockPos origin;
        /** What someone turns by hand at the moment, or null. */
        private BlockKey crank;
        /** Whether whoever turns it sneaks. */
        private boolean back;
        private final List<Entity> pigs = new ArrayList<>();

        Hall(GameTestHelper t, Rotation rotation, BlockPos corner) throws IOException {
            this.t = t;
            this.rotation = rotation;
            level = t.getLevel();
            origin = t.absolutePos(corner);
            SitePlacer.place(t.getLevel(), SiteTests.site("test-hall"), origin, rotation);
            // The halls can end up side by side, and must not hear each other's radios.
            for (BlockKey radio : List.of(new BlockKey(35, 4, 1), new BlockKey(35, 4, 10), RACK, RUGGED, LISTENER)) machine(radio).configure("channel", String.valueOf(2 + rotation.ordinal()));
        }

        void tour() {
            t.onEachTick(() -> { if (crank != null && t.getTick() % 4 == 0) {
                Player player = FakePlayerFactory.getMinecraft(t.getLevel());
                player.setShiftKeyDown(back);
                machine(crank).use(player);
            } });
            GameTestSequence s = t.startSequence().thenIdle(60);
            check(s, "Ceiling light", new BlockKey(36, 6, 5), r -> r.equals("40 W of 40 W, white, 4000 lm"));
            check(s, "Battery", new BlockKey(2, 2, 1), r -> r.contains("of 8,000 mAh"));
            check(s, "Empty generator", new BlockKey(7, 2, 1), r -> r.equals("off, no fuel"));
            check(s, "Lamp without power", new BlockKey(7, 4, 1), r -> r.equals("0 W of 60 W, white"));
            check(s, "Emergency light", new BlockKey(8, 4, 1), r -> r.startsWith("on"));
            check(s, "Lamp", new BlockKey(10, 4, 1), r -> r.equals("60 W of 60 W, white, 6000 lm"));
            check(s, "Breaker", new BlockKey(14, 4, 1), r -> r.startsWith("tripped"));
            check(s, "Lamp behind the breaker", new BlockKey(12, 4, 1), r -> r.equals("0 W of 60 W, white"));
            check(s, "Main breaker", new BlockKey(5, 5, 1), r -> r.startsWith("closed"));
            check(s, "Browned out motor", new BlockKey(4, 2, 9), r -> r.startsWith("250 W of 400 W, 180 rpm"));
            check(s, "Fan around the corner", new BlockKey(6, 2, 7), r -> r.matches("-?180 rpm.*turning"));
            check(s, "Overloaded fan", new BlockKey(15, 2, 9), r -> r.endsWith("stalled"));
            check(s, "Cogwheel at a diagonal", new BlockKey(25, 11, 2), r -> r.startsWith(spin(-360)));
            check(s, "Fan on cogwheels", new BlockKey(27, 10, 3), r -> r.startsWith(spin(-180)));
            check(s, "Fan at the end of a chain", new BlockKey(28, 12, 5), r -> r.startsWith(spin(135)));
            check(s, "Fan in front of the nine-shaft gearbox", new BlockKey(31, 10, 6), r -> r.startsWith(spin(90)));
            check(s, "Fan behind the gearshift", new BlockKey(39, 10, 5), r -> r.startsWith(spin(180)));
            check(s, "Terminal", TERMINAL_HDD, r -> r.equals("waiting"));
            check(s, "Terminal without power", new BlockKey(31, 3, 1), r -> r.equals("no power"));
            check(s, "Door", DOOR, r -> r.startsWith("closed"));
            wait(s, "Radio lamp", new BlockKey(37, 4, 10), r -> r.equals("60 W of 60 W, white, 6000 lm"));

            check(s, "Terminal that installs its system", new BlockKey(23, 3, 1), r -> r.equals("running"));
            check(s, "CD drive", new BlockKey(31, 3, 10), r -> r.equals("CD archive"));

            // Computers made of parts. The nine screens of the rack work as one.
            check(s, "Desktop", DESKTOP, r -> r.equals("waiting"));
            check(s, "Rugged computer", RUGGED, r -> r.equals("waiting"));
            check(s, "Rack", RACK, r -> r.equals("running") || r.equals("waiting"));
            check(s, "Display wall", new BlockKey(29, 4, 10), r -> r.equals("3 by 3, 80 by 40 letters, tty1"));
            check(s, "Screen", DESKTOP_SCREEN, r -> r.equals("1 by 1, 48 by 24 letters, tty1"));
            check(s, "Keyboard", new BlockKey(25, 3, 9), r -> r.equals("belongs to desktop"));
            check(s, "Keyboard of the rack", new BlockKey(29, 3, 9), r -> r.equals("belongs to rack"));
            s.thenExecute(() -> computer(DESKTOP).act(ComputerMachine.Action.TYPE, "clear; echo $((6 * 7)); ls /dev | grep rack"));
            s.thenWaitUntil(() -> t.assertTrue(shown(DESKTOP_SCREEN).contains("42") && shown(DESKTOP_SCREEN).contains("rack"), "The desktop shows " + shown(DESKTOP_SCREEN)));
            // The wall shows every machine. The desktop looks around on a terminal, and leaves again.
            s.thenWaitUntil(() -> {
                String shown = String.join("|", shown(new BlockKey(29, 4, 10)));
                t.assertTrue(shown.contains("Gear case") && shown.contains("Elevator, floor") && !shown.contains("silent"), "The rack shows " + shown);
            });
            s.thenExecute(() -> computer(DESKTOP).act(ComputerMachine.Action.TYPE, "ssh terminal_b"));
            s.thenWaitUntil(() -> t.assertTrue("admin@terminal_b:~$ ".equals(((ScreenView.Source) machine(DESKTOP_SCREEN)).view().prompt()), "The desktop shows " + shown(DESKTOP_SCREEN)));
            s.thenExecute(() -> computer(DESKTOP).act(ComputerMachine.Action.TYPE, "name > /tmp/x; cat /tmp/x"));
            s.thenWaitUntil(() -> t.assertTrue(shown(DESKTOP_SCREEN).contains("terminal_b"), "The desktop shows " + shown(DESKTOP_SCREEN)));
            s.thenExecute(() -> computer(DESKTOP).act(ComputerMachine.Action.TYPE, "exit"));
            s.thenWaitUntil(() -> t.assertTrue(shown(DESKTOP_SCREEN).contains("Left terminal_b"), "The desktop shows " + shown(DESKTOP_SCREEN)));

            // Microcontrollers: a blank one, one that says nothing about itself, one with a radio, and one that the desktop flashes.
            check(s, "Blank microcontroller", new BlockKey(24, 4, 1), r -> r.equals("waiting, blank"));
            check(s, "Locked microcontroller", new BlockKey(26, 4, 1), r -> r.equals("running"));
            wait(s, "Microcontroller with a radio", LISTENER, r -> r.equals("running: lamp 1"));
            check(s, "Programmer", PROGRAMMER, r -> r.equals("military chip, blank"));
            s.thenExecute(() -> computer(DESKTOP).act(ComputerMachine.Action.TYPE, "flash -l patrol.sh /dev/prog0"));
            wait(s, "Programmer after the desktop used it", PROGRAMMER, r -> r.matches("military chip, [0-9]+ bytes, locked"));

            // Software from a CD.
            s.thenExecute(() -> computer(TERMINAL_SSD).act(ComputerMachine.Action.TYPE, "pkg install radar; radar"));
            s.thenWaitUntil(() -> t.assertTrue(String.join("|", terminal(TERMINAL_SSD).current().lines()).matches("RADAR.*sensor_a.*sensor_b.*"), "The terminal shows " + terminal(TERMINAL_SSD).current().lines()));
            s.thenExecute(() -> computer(TERMINAL_SSD).act(ComputerMachine.Action.INTERRUPT, ""));
            int memory = Housing.DESKTOP.places.indexOf(Socket.MEMORY);
            ItemStack[] taken = new ItemStack[1];
            s.thenExecute(() -> taken[0] = computer(DESKTOP).parts().removeItemNoUpdate(memory)).thenExecute(() -> computer(DESKTOP).parts().setChanged()).thenIdle(12);
            check(s, "Desktop without memory", DESKTOP, r -> r.equals("no memory"));
            check(s, "Its screen", DESKTOP_SCREEN, r -> r.equals("1 by 1, off"));
            s.thenExecute(() -> computer(DESKTOP).parts().setItem(memory, taken[0])).thenIdle(12);
            check(s, "Desktop with its memory back", DESKTOP, r -> r.equals("waiting"));
            s.thenExecute(() -> computer(DESKTOP).toggle()).thenIdle(12);
            check(s, "Desktop switched off", DESKTOP, r -> r.equals("switched off"));
            s.thenExecute(() -> computer(DESKTOP).toggle());

            // The rack saves what is left of a scratched CD in the drive on top of it.
            s.thenExecute(() -> computer(RACK).act(ComputerMachine.Action.INTERRUPT, "")).thenExecute(() -> computer(RACK).act(ComputerMachine.Action.TYPE, "clear; cat /media/archive/log; recover /media/archive/log /home"));
            s.thenWaitUntil(() -> {
                String shown = String.join("|", shown(new BlockKey(29, 4, 10)));
                t.assertTrue(shown.contains("log: is scratched") && shown.contains("% saved  /home/log"), "The rack shows " + shown);
            });

            for (int x = 17; x <= 20; x++) check(s, "Lamp on colored wires", new BlockKey(x, 4, 1), r -> r.equals("60 W of 60 W, white, 6000 lm"));

            // The door slides open for a pig, but not into another one. It waits for the first, and closes behind it.
            s.thenExecute(() -> pig(new BlockKey(20, 2, 5))).thenExecute(() -> pig(new BlockKey(23, 2, 8)));
            wait(s, "Door with a pig in its way", DOOR, r -> r.startsWith("moving") && r.contains("in the way"));
            s.thenExecute(() -> pigs.removeLast().discard());
            wait(s, "Door for a pig", DOOR, r -> r.startsWith("open"));
            s.thenExecute(() -> {
                t.assertTrue(level.getBlockState(world(DOORWAY)).isAir(), "The door is still in the doorway");
                t.assertTrue(level.getBlockState(world(new BlockKey(23, 2, 8))).is(Content.DOOR_PANEL.get()), "The door did not turn back into blocks");
                pigs.getFirst().setPos(world(DOORWAY).getBottomCenter());
            }).thenIdle(80);
            check(s, "Door with a pig in it", DOOR, r -> r.startsWith("open"));
            s.thenExecute(this::removePigs);
            wait(s, "Door after the pig", DOOR, r -> r.startsWith("closed"));

            // A terminal reads its disk and gives orders. The door without a motor stays closed.
            s.thenExecute(() -> terminal(TERMINAL_TAPE).act(Terminal.Action.TYPE, "grep -c disk /media/tape/notes; echo 2 > /dev/elevator"));
            s.thenWaitUntil(() -> t.assertTrue(terminal(TERMINAL_TAPE).current().lines().contains("2"), "The terminal shows " + terminal(TERMINAL_TAPE).current().lines()));
            wait(s, "Door without a motor", new BlockKey(21, 4, 10), r -> r.startsWith("closed, 0 rpm"));

            // Someone opens that door with the valve wheel behind it.
            s.thenExecute(() -> {
                crank = VALVE;
                back = true;
            });
            wait(s, "Door that a valve wheel opens", new BlockKey(21, 4, 10), r -> r.startsWith("open"));
            s.thenExecute(() -> {
                crank = null;
                back = false;
            });

            // The same terminal shifts gears. The clutch slips while the brake holds, so the motor keeps turning.
            s.thenExecute(() -> terminal(TERMINAL_TAPE).act(Terminal.Action.TYPE, "clear; echo 1 > /dev/gearshift; sleep 1; cat /dev/gearshift /dev/gears"));
            wait(s, "Fan in reverse", new BlockKey(39, 10, 5), r -> r.startsWith(spin(-180)));
            s.thenWaitUntil(() -> t.assertTrue(terminal(TERMINAL_TAPE).current().lines().containsAll(List.of("1", "90 20")), "The terminal shows " + terminal(TERMINAL_TAPE).current().lines()));
            s.thenExecute(() -> terminal(TERMINAL_TAPE).act(Terminal.Action.TYPE, "echo 1 > /dev/brake"));
            wait(s, "Clutch", new BlockKey(39, 10, 3), r -> r.startsWith("slipping, " + spin(-180)));
            check(s, "Motor behind it", new BlockKey(39, 10, 1), r -> r.contains("180 rpm, 0 of 3,600 su"));
            check(s, "Fan that the brake holds", new BlockKey(39, 10, 5), r -> r.startsWith("0 rpm"));
            s.thenExecute(() -> terminal(TERMINAL_TAPE).act(Terminal.Action.TYPE, "echo 0 > /dev/brake; echo 0 > /dev/gearshift"));
            wait(s, "Fan forward again", new BlockKey(39, 10, 5), r -> r.startsWith(spin(180)));

            // By now the small cogwheel that slows a motor down for the second time, against a brake, has lost its teeth.
            wait(s, "Cogwheel that takes too much", new BlockKey(36, 11, 3), r -> r.endsWith("basic small cogwheel without teeth"));
            wait(s, "Its motor, which is free", new BlockKey(35, 10, 1), r -> r.contains("180 rpm, 0 of 3,600 su"));

            // The elevator goes up, and comes back with three pigs but not with four.
            wait(s, "Elevator upstairs", ELEVATOR, r -> r.startsWith("at height " + (origin.getY() + 8)));
            s.thenExecute(() -> { for (int z = 4; z < 7; z++) pig(new BlockKey(43, 9, z)); }).thenExecute(() -> pig(new BlockKey(44, 9, 5))).thenIdle(5)
                    .thenExecute(() -> machine(new BlockKey(42, 3, 1)).use()).thenIdle(40);
            check(s, "Elevator with four pigs", ELEVATOR, r -> r.startsWith("moving") && r.endsWith("stalled"));
            s.thenExecute(() -> pigs.removeLast().discard());
            wait(s, "Elevator with three pigs", ELEVATOR, r -> r.startsWith("at height " + (origin.getY() + 1) + ","));
            s.thenExecute(() -> {
                for (Entity pig : pigs) t.assertTrue(Math.abs(pig.getY() - origin.getY() - 2) < 0.01, "A pig arrived at " + (pig.getY() - origin.getY()));
                t.assertTrue(level.getBlockState(world(new BlockKey(45, 1, 6))).is(Content.STEEL_PLATE.get()), "The car did not turn back into blocks");
                t.assertTrue(level.getBlockState(world(new BlockKey(45, 8, 6))).isAir(), "The car left blocks upstairs");
                t.assertTrue(machine(new BlockKey(44, 3, 5)).address().equals("car_light"), "The light in the car lost its name");
                removePigs();
            });

            // The power upstairs fails. Someone lifts the car a little with the winch, and it settles when the power is back.
            s.thenExecute(() -> machine(new BlockKey(46, 9, 10)).use()).thenIdle(3).thenExecute(() -> {
                crank = WINCH;
                back = true;
            });
            wait(s, "Elevator on the winch", ELEVATOR, r -> r.startsWith("moving"));
            s.thenIdle(30).thenExecute(() -> {
                crank = null;
                back = false;
                machine(new BlockKey(46, 9, 10)).use();
            });
            wait(s, "Elevator after the power cut", ELEVATOR, r -> r.matches("at height " + (origin.getY() + 1) + ",.*180 rpm.*|at height " + (origin.getY() + 2) + ",.*180 rpm.*"));
            s.thenExecute(() -> machine(new BlockKey(42, 3, 1)).use());
            wait(s, "Elevator back at its floor", ELEVATOR, r -> r.startsWith("at height " + (origin.getY() + 1) + ","));

            check(s, "Light in the car, which came along with its wire", new BlockKey(44, 3, 5), r -> r.equals("40 W of 40 W, white, 4000 lm"));

            // The big door stops above a pig, closes once it is gone, and is made of its own blocks again.
            s.thenExecute(() -> machine(new BlockKey(52, 3, 10)).use());
            wait(s, "Big door", BIG_DOOR, r -> r.startsWith("at height " + (origin.getY() + 8)));
            s.thenExecute(() -> {
                for (int z = 3; z < 8; z++) for (int y = 2; y < 12; y++)
                    t.assertTrue(level.getBlockState(world(new BlockKey(48, y, z))).isAir() == y < 8, "The open door is wrong at height " + y);
                pig(new BlockKey(48, 2, 4));
                machine(new BlockKey(52, 3, 10)).use();
            });
            s.thenIdle(120);
            check(s, "Big door above a pig", BIG_DOOR, r -> r.startsWith("moving") && r.contains("in the way"));
            s.thenExecute(this::removePigs);
            wait(s, "Big door after the pig", BIG_DOOR, r -> r.startsWith("at height " + (origin.getY() + 2)));
            s.thenExecute(() -> t.assertTrue(level.getBlockState(world(new BlockKey(48, 2, 3))).is(Content.STEEL_PLATE.get()), "The big door is not closed"));

            // The door on its bearing opens into the room, the microcontroller turns the dish, and someone lifts the barrier.
            s.thenExecute(() -> machine(new BlockKey(21, 10, 8)).use()).thenExecute(() -> {
                crank = BARRIER_VALVE;
                back = true;
            });
            wait(s, "Swinging door", SWING_DOOR, r -> r.startsWith("at -90 degrees"));
            wait(s, "Barrier", new BlockKey(4, 10, 9), r -> r.startsWith("at 90 degrees"));
            s.thenWaitUntil(() -> {
                for (BlockKey steel : List.of(new BlockKey(21, 10, 4), new BlockKey(20, 9, 4), new BlockKey(4, 12, 8)))
                    t.assertTrue(level.getBlockState(world(steel)).is(Content.STEEL_PLATE.get()), "Nothing turned to " + steel);
                t.assertTrue(level.getBlockState(world(new BlockKey(22, 10, 5))).isAir(), "The doorway is not free");
            });
            s.thenExecute(() -> crank = null);
            wait(s, "Dish to one side", new BlockKey(10, 9, 5), r -> r.matches("at 12[0-7] degrees.* 0 rpm.*"));
            wait(s, "Dish to the other side", new BlockKey(10, 9, 5), r -> r.matches("at -12[0-7] degrees.* 0 rpm.*"));

            // The jammer cuts the radio link, so the lamp no longer hears its switch.
            s.thenExecute(() -> machine(new BlockKey(39, 3, 1)).use());
            wait(s, "Jammed antenna", new BlockKey(35, 4, 1), r -> r.endsWith("jammed"));
            s.thenExecute(() -> machine(new BlockKey(36, 3, 1)).use()).thenIdle(30);
            check(s, "Lamp while jammed", new BlockKey(37, 4, 10), r -> r.equals("60 W of 60 W, white, 6000 lm"));
            s.thenExecute(() -> machine(new BlockKey(39, 3, 1)).use());
            wait(s, "Lamp after jamming", new BlockKey(37, 4, 10), r -> r.equals("switched off"));

            // A pulse damages the hard disk and the solid state disk, but not the tape.
            s.thenExecute(() -> terminal(TERMINAL_HDD).act(Terminal.Action.TYPE, "echo 1 > /dev/emp"));
            s.thenWaitUntil(() -> t.assertTrue(level.getBlockState(world(new BlockKey(32, 3, 1))).isAir(), "The EMP charge is still there")).thenIdle(5);
            check(s, "Antenna after the pulse", new BlockKey(35, 4, 1), r -> r.endsWith("knocked out"));
            s.thenExecute(() -> {
                t.assertTrue(damaged(TERMINAL_HDD, Disk.Kind.HDD), "The hard disk survived");
                t.assertTrue(damaged(TERMINAL_SSD, Disk.Kind.SSD), "The solid state disk survived");
                t.assertTrue(!damaged(TERMINAL_TAPE, Disk.Kind.TAPE), "The tape was damaged");
            }).thenSucceed();
        }

        private boolean damaged(BlockKey at, Disk.Kind kind) {
            Disk disk = computer(at).disks().stream().filter(d -> d.kind == kind).findFirst().orElseThrow();
            return disk.contents().values().stream().anyMatch(text -> text != null && text.indexOf(Disk.LOST) >= 0);
        }

        /** The speed of a shaft that runs from north to south. Speeds count around the axes of the world, so a turned site turns some around. */
        private String spin(int rpm) { return (rotation == Rotation.NONE ? rpm : -rpm) + " rpm"; }

        private void check(GameTestSequence s, String what, BlockKey at, Predicate<String> expected) { s.thenExecute(() -> expect(what, at, expected)); }

        private void wait(GameTestSequence s, String what, BlockKey at, Predicate<String> expected) { s.thenWaitUntil(() -> expect(what, at, expected)); }

        private void expect(String what, BlockKey at, Predicate<String> expected) {
            String reading = machine(at).reading();
            t.assertTrue(expected.test(reading), what + ": " + reading);
        }

        private BlockPos world(BlockKey at) { return SiteTests.world(at, rotation.ordinal(), origin); }

        private MachineBlockEntity machine(BlockKey at) { return (MachineBlockEntity) level.getBlockEntity(world(at)); }

        private ComputerMachine computer(BlockKey at) { return (ComputerMachine) machine(at); }

        private List<String> shown(BlockKey screen) { return ((ScreenView.Source) machine(screen)).view().lines(); }

        private Terminal terminal(BlockKey at) { return (Terminal) machine(at); }

        private void pig(BlockKey at) {
            Pig pig = new Pig(EntityType.PIG, level);
            pig.goalSelector.removeAllGoals(goal -> true);
            pig.setPos(world(at).getBottomCenter());
            level.addFreshEntity(pig);
            pigs.add(pig);
        }

        private void removePigs() {
            pigs.forEach(Entity::discard);
            pigs.clear();
        }
    }
}
