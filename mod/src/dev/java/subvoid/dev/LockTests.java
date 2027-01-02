package subvoid.dev;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.api.Frame;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Building;
import subvoid.mod.content.Content;
import subvoid.mod.content.LockMenu;
import subvoid.mod.content.LockedBlock;
import subvoid.mod.content.Locker;
import subvoid.mod.content.Terminal;
import subvoid.sim.KeyLock;
import subvoid.sim.hardware.Chip;
import subvoid.sim.shell.Firmware;

/** Containers, and the ways into those that are locked. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class LockTests {
    /** In front of the player, who looks at its south side. */
    private static final BlockPos AT = BodyTests.PLACE.north(2), GENERATOR = new BlockPos(2, 2, 2);

    private LockTests() {}

    private static Locker put(GameTestHelper t, Block block, String... settings) {
        t.setBlock(AT, block.defaultBlockState().setValue(LockedBlock.FACING, Direction.SOUTH));
        Locker locker = t.getBlockEntity(AT);
        for (int i = 0; i < settings.length; i += 2) locker.configure(settings[i], settings[i + 1]);
        return locker;
    }

    private static Locker powered(GameTestHelper t, Block block, String... settings) {
        BusTests.floor(t);
        Locker locker = put(t, block, settings);
        BusTests.generator(t);
        BusTests.connect(t, GENERATOR, "power", AT, "power", 2_000_000);
        return locker;
    }

    private static ItemStack chip(Chip kind, String code) {
        ItemStack chip = Content.microcontroller(kind);
        if (!code.isEmpty()) chip.set(Content.FIRMWARE.get(), Firmware.of("code " + code + "\n", false));
        return chip;
    }

    /** Clicks on its front. @param across where, from the left of the player to the right */
    private static void click(GameTestHelper t, ServerPlayer player, ItemStack hand, double across, boolean sneak) {
        player.setItemInHand(InteractionHand.MAIN_HAND, hand);
        player.setShiftKeyDown(sneak);
        Vec3 point = t.absolutePos(AT).getCenter().add(across - 0.5, 0, 0.5);
        player.gameMode.useItemOn(player, t.getLevel(), hand, InteractionHand.MAIN_HAND, new BlockHitResult(point, Direction.SOUTH, t.absolutePos(AT), false));
        player.setShiftKeyDown(false);
    }

    private static void click(GameTestHelper t, ServerPlayer player, ItemStack hand) { click(t, player, hand, 0.5, false); }

    private static ItemStack tool(String name) { return new ItemStack(GunTests.item(name)); }

    /** Holds a tool on it for this long. */
    private static ItemStack hold(GameTestHelper t, ServerPlayer player, String tool, int ticks, boolean sneak) {
        ItemStack stack = tool(tool);
        Vec3 way = t.absoluteVec(AT.getCenter()).subtract(player.getEyePosition());
        player.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        player.setXRot((float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
        click(t, player, stack, 0.5, sneak);
        player.setShiftKeyDown(sneak);
        GunTests.pass(player, ticks);
        player.setShiftKeyDown(false);
        player.stopUsingItem();
        return stack;
    }

    private static void type(ServerPlayer player, String code) {
        for (char number : code.toCharArray()) player.containerMenu.clickMenuButton(player, number - '0');
        player.containerMenu.clickMenuButton(player, LockMenu.ENTER);
    }

    private static void shut(GameTestHelper t, Locker locker, boolean shut) { t.assertTrue(locker.shut() == shut, "It is " + locker.reading()); }

    private static void looks(GameTestHelper t, LockedBlock.Lock lock) { t.assertBlockProperty(AT, LockedBlock.LOCK, lock); }

    private static int fell(GameTestHelper t, Item item) {
        return t.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(t.absolutePos(AT)).inflate(2), e -> e.getItem().is(item)).stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    @GameTest(template = "empty")
    public static void cratesAndCasesOpen(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        for (var crate : Building.CRATES) {
            t.setBlock(AT, Blocks.AIR);
            t.setBlock(AT, crate.get());
            click(t, player, ItemStack.EMPTY);
            int size = crate == Building.AMMO_CASE || crate == Building.MEDICAL_CASE || crate == Building.DESK_DRAWERS ? 18 : 27;
            t.assertTrue(player.containerMenu instanceof ChestMenu menu && menu.getContainer().getContainerSize() == size, crate.getId() + " opens " + player.containerMenu);
            player.closeContainer();
        }
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void aBoltedLockerOpensToACrowbarAndAWeldingTool(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Locker locker = put(t, Content.BOLTED_LOCKER.get());
        locker.setItem(3, new ItemStack(Items.IRON_INGOT, 5));
        var level = t.getLevel();
        BlockPos pos = t.absolutePos(AT);
        t.startSequence().thenIdle(2).thenExecute(() -> {
            click(t, player, ItemStack.EMPTY);
            t.assertTrue(player.containerMenu instanceof ChestMenu, "It does not open");
            click(t, player, tool("wrench"));
            shut(t, locker, true);
            looks(t, LockedBlock.Lock.LOCKED);
            t.assertTrue(!player.containerMenu.stillValid(player), "Its menu stays open");
            player.closeContainer();
            click(t, player, ItemStack.EMPTY);
            t.assertTrue(player.containerMenu == player.inventoryMenu, "It opens although it is bolted");
            t.assertTrue(level.getBlockState(pos).getDestroyProgress(player, level, pos) == 0, "Someone can dig it up");
            var pipe = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.DOWN);
            t.assertTrue(pipe != null && pipe.getSlots() == 0, "A pipe gets in");
            hold(t, player, "crowbar", 40, false);
            shut(t, locker, true);
            hold(t, player, "crowbar", 52, false);
            shut(t, locker, false);
            looks(t, LockedBlock.Lock.NONE);
            t.assertTrue(pipe.getSlots() == 27 && pipe.extractItem(3, 5, true).getCount() == 5, "A pipe does not get in");
            click(t, player, tool("wrench"));
            hold(t, player, "welder", 70, false);
            shut(t, locker, true);
            ItemStack welder = hold(t, player, "welder", 85, false);
            shut(t, locker, false);
            t.assertTrue(welder.getDamageValue() == 5, "The welding tool lost " + welder.getDamageValue());
            t.destroyBlock(AT);
            t.assertTrue(fell(t, Items.IRON_INGOT) == 5, "Its contents are gone");
            BodyTests.leave(player);
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aLockIsFittedAndOpensToItsCode(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Locker locker = powered(t, Content.CAGE_LOCKER.get());
        t.startSequence().thenIdle(3).thenExecute(() -> {
            click(t, player, chip(Chip.BASIC, ""));
            t.assertTrue(player.getMainHandItem().isEmpty() && locker.fitted(), "It took no lock");
            looks(t, LockedBlock.Lock.DARK);
        }).thenIdle(5).thenExecute(() -> {
            looks(t, LockedBlock.Lock.OPEN);
            click(t, player, ItemStack.EMPTY, 0.5, true);
            t.assertTrue(player.containerMenu instanceof LockMenu menu && !menu.hasCode(), "It shows no keys");
            type(player, "123");
            t.assertTrue(player.containerMenu instanceof LockMenu menu && !menu.hasCode(), "It took a short code");
            type(player, "4821");
            t.assertTrue(player.containerMenu instanceof LockMenu menu && menu.hasCode() && menu.saved(), "It did not take the code");
            player.containerMenu.clickMenuButton(player, LockMenu.LOCK);
            shut(t, locker, true);
            click(t, player, ItemStack.EMPTY);
            type(player, "1111");
            t.assertTrue(player.containerMenu instanceof LockMenu menu && menu.wrong(), "It did not notice the wrong code");
            type(player, "4821");
            shut(t, locker, true);
        }).thenIdle(KeyLock.WAIT + 1).thenExecute(() -> {
            type(player, "4821");
            shut(t, locker, false);
            t.assertTrue(player.containerMenu instanceof ChestMenu, "It did not go on to the inside");
        }).thenIdle(60).thenExecute(() -> {
            shut(t, locker, false);
            player.closeContainer();
        }).thenIdle(45).thenExecute(() -> {
            // It locked itself after them. Without power it stays as it is.
            shut(t, locker, true);
            BusTests.machine(t, GENERATOR).use();
        }).thenIdle(3).thenExecute(() -> {
            looks(t, LockedBlock.Lock.DARK);
            click(t, player, ItemStack.EMPTY);
            t.assertTrue(player.containerMenu == player.inventoryMenu, "Its keys work without power");
            BodyTests.leave(player);
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void theNetworkOpensALock(GameTestHelper t) {
        Locker locker = powered(t, Content.LAB_FRIDGE.get(), "name", "fridge", "code", "77001");
        locker.setItem(0, new ItemStack(Items.IRON_INGOT));
        t.startSequence().thenIdle(8).thenExecute(() -> {
            shut(t, locker, true);
            BusTests.active(t, AT, true);
            t.assertBlockProperty(AT, LockedBlock.VIALS, 1);
            // A wall switch, a machine that sends 1, and the lock of someone else
            for (Frame frame : List.of(new Frame("a", Frame.EVERYONE, Frame.SET, "77001"), new Frame("a", "fridge", Frame.SET, "1"), new Frame("a", "other", Frame.SET, "77001"))) locker.receive("data", frame);
            shut(t, locker, true);
            locker.receive("data", new Frame("a", "fridge", Frame.SET, "77001"));
            shut(t, locker, false);
        }).thenIdle(60).thenExecute(() -> {
            shut(t, locker, false);
            locker.receive("data", new Frame("a", "fridge", Frame.SET, "0"));
            shut(t, locker, true);
            locker.receive("data", new Frame("a", "fridge", Frame.SET, "12345"));
            locker.receive("data", new Frame("a", "fridge", Frame.SET, "77001"));
            shut(t, locker, true);
        }).thenSucceed();
    }

    /** One terminal sends the code, and another on the same wires listens. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void someoneOnTheWireHearsTheCode(GameTestHelper t) {
        BusTests.floor(t);
        Locker locker = powered(t, Content.ARMORY_SAFE.get(), "name", "vault", "code", "4821");
        var guard = BusTests.terminal(t, new BlockPos(9, 2, 9), new CompoundTag());
        var thief = BusTests.terminal(t, new BlockPos(12, 2, 4), new CompoundTag());
        BusTests.connect(t, new BlockPos(9, 2, 9), "data", AT, "data", 256);
        BusTests.connect(t, new BlockPos(12, 2, 4), "data", AT, "data", 256);
        t.startSequence().thenIdle(60).thenExecute(() -> thief.act(Terminal.Action.TYPE, "tap")).thenIdle(10).thenExecute(() -> guard.act(Terminal.Action.TYPE, "echo 4821 > /dev/vault")).thenIdle(15).thenExecute(() -> {
            shut(t, locker, false);
            String screen = String.join("|", thief.current().lines());
            t.assertTrue(screen.contains("vault: 4821"), "The thief sees " + screen);
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aLockCanBeTornOffAndReplaced(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Locker locker = powered(t, Content.ARMORY_SAFE.get(), "code", "4821");
        Item industrial = Content.microcontroller(Chip.INDUSTRIAL).getItem();
        t.startSequence().thenIdle(3).thenExecute(() -> {
            shut(t, locker, true);
            hold(t, player, "crowbar", 52, false);
            t.assertTrue(!locker.fitted() && locker.shut(), "It is " + locker.reading());
            looks(t, LockedBlock.Lock.NONE);
            // Whoever has the chip can read the code on it.
            var chips = t.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(t.absolutePos(AT)).inflate(2), e -> e.getItem().is(industrial));
            t.assertTrue(chips.size() == 1 && KeyLock.code(chips.getFirst().getItem().get(Content.FIRMWARE.get()).script()).equals("4821"), "The chip is not there: " + chips);
            click(t, player, chip(Chip.BASIC, ""));
            t.assertTrue(!locker.fitted(), "A lock without a code went on");
            click(t, player, chip(Chip.BASIC, "1234"));
        }).thenIdle(3).thenExecute(() -> {
            click(t, player, ItemStack.EMPTY);
            type(player, "1234");
            shut(t, locker, false);
            player.closeContainer();
            // Someone who only opens it with a crowbar in their hand does no harm.
            hold(t, player, "crowbar", 52, false);
            t.assertTrue(locker.fitted(), "The lock came off");
            player.closeContainer();
            t.getLevel().destroyBlock(t.absolutePos(AT), true);
        }).thenIdle(1).thenExecute(() -> {
            // A safe has only one lock to give.
            ItemStack safe = t.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(t.absolutePos(AT)).inflate(2), e -> e.getItem().is(Content.ARMORY_SAFE.asItem())).getFirst().getItem();
            t.setBlock(AT.south(), Blocks.AIR);
            player.setItemInHand(InteractionHand.MAIN_HAND, safe.copy());
            player.gameMode.useItemOn(player, t.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(t.absolutePos(AT.below()).getCenter().add(0, 0.5, 0), Direction.UP, t.absolutePos(AT.below()), false));
        }).thenIdle(2).thenExecute(() -> {
            Locker again = t.getBlockEntity(AT);
            t.assertTrue(!again.fitted(), "It has another lock");
            BodyTests.leave(player);
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void aSafeTakesLongToCut(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        // Without power, and with a code
        Locker locker = put(t, Content.ARMORY_SAFE.get(), "code", "4821");
        t.startSequence().thenIdle(2).thenExecute(() -> {
            hold(t, player, "welder", 500, false);
            shut(t, locker, true);
            hold(t, player, "welder", 605, false);
            shut(t, locker, false);
            BodyTests.leave(player);
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void aPulseOpensAllButMilitaryLocks(GameTestHelper t) {
        Locker cage = put(t, Content.CAGE_LOCKER.get(), "code", "4821");
        BlockPos other = AT.east(3);
        t.setBlock(other, Content.ARMORY_SAFE.get());
        Locker safe = t.getBlockEntity(other);
        safe.configure("code", "4821");
        safe.configure("chip", "military");
        safe.configure("locked", "true");
        t.startSequence().thenIdle(2).thenExecute(() -> {
            shut(t, cage, true);
            shut(t, safe, true);
            for (Locker locker : List.of(cage, safe)) locker.pulse(1);
            shut(t, cage, false);
            shut(t, safe, true);
            // It comes back as it was saved.
            var saved = safe.saveWithFullMetadata(t.getLevel().registryAccess());
            t.setBlock(other, Blocks.AIR);
            t.setBlock(other, Content.ARMORY_SAFE.get());
            Locker again = t.getBlockEntity(other);
            again.loadWithComponents(saved, t.getLevel().registryAccess());
            shut(t, again, true);
            t.assertTrue(again.fitted(), "Its lock is gone");
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void aRackHoldsWeapons(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Locker rack = put(t, Content.WEAPON_RACK.get());
        t.startSequence().thenIdle(2).thenExecute(() -> {
            click(t, player, new ItemStack(Items.BREAD));
            t.assertTrue(rack.isEmpty() && player.getMainHandItem().is(Items.BREAD), "It took bread");
            // Guns stand where people point, or beside it.
            click(t, player, tool("kd_ar14"), 0.9, false);
            click(t, player, tool("combat_knife"), 0.9, false);
            t.assertTrue(rack.getItem(4).is(GunTests.item("kd_ar14")) && rack.getItem(3).is(GunTests.item("combat_knife")) && rack.shown().size() == 5, "It holds " + rack.shown());
            click(t, player, ItemStack.EMPTY, 0.9, false);
            t.assertTrue(player.getMainHandItem().is(GunTests.item("kd_ar14")) && rack.getItem(4).isEmpty(), "Nobody can take it");
            BodyTests.leave(player);
        }).thenSucceed();
    }

    /** A door with a lock beside it stays shut until the lock opens, and nobody gets around that by digging. */
    @GameTest(template = "empty")
    public static void aLockKeepsADoorShut(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        t.setBlock(AT.west(), Building.CONTAINER_DOOR.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
        Locker lock = powered(t, Content.DOOR_LOCK.get(), "code", "4821");
        BlockPos door = t.absolutePos(AT.west());
        var level = t.getLevel();
        Runnable push = () -> level.getBlockState(door).useWithoutItem(level, player, new BlockHitResult(door.getCenter(), Direction.SOUTH, door, false));
        t.startSequence().thenIdle(3).thenExecute(() -> {
            shut(t, lock, true);
            push.run();
            t.assertBlockProperty(AT.west(), BlockStateProperties.OPEN, false);
            t.assertTrue(level.getBlockState(door).getDestroyProgress(player, level, door) == 0, "Someone can dig up the door");
            click(t, player, ItemStack.EMPTY);
            type(player, "1111");
            shut(t, lock, true);
        }).thenIdle(KeyLock.WAIT + 1).thenExecute(() -> {
            type(player, "4821");
            shut(t, lock, false);
            t.assertBlockProperty(AT.west(), BlockStateProperties.OPEN, true);
            BodyTests.leave(player);
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void containersTurnAllTheWayAround(GameTestHelper t) {
        for (var holder : Content.LOCKERS)
            for (BlockState state : holder.get().getStateDefinition().getPossibleStates()) {
                BlockState turned = state;
                for (int i = 0; i < 4; i++) turned = turned.rotate(t.getLevel(), BlockPos.ZERO, Rotation.CLOCKWISE_90);
                t.assertTrue(turned == state, state + " became " + turned);
            }
        t.succeed();
    }
}
