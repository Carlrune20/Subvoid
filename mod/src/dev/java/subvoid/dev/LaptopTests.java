package subvoid.dev;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Building;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Content;
import subvoid.mod.content.Laptop;
import subvoid.mod.content.Locker;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.NoteItem;
import subvoid.mod.content.Panes;
import subvoid.mod.content.StorageCrate;
import subvoid.mod.content.Structures;

/** Laptops, and desks for them. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class LaptopTests {
    private static final BlockPos GENERATOR = new BlockPos(2, 2, 2), AT = new BlockPos(5, 2, 2);

    private LaptopTests() {}

    private static FakePlayer player(GameTestHelper t, ItemStack held) {
        FakePlayer player = FakePlayerFactory.get(t.getLevel(), new GameProfile(UUID.randomUUID(), "tester"));
        player.setPos(t.absoluteVec(AT.getCenter().add(0, 0, 2)));
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        return player;
    }

    private static void place(GameTestHelper t, ItemStack stack) {
        BlockPos below = t.absolutePos(AT.below());
        stack.useOn(new UseOnContext(player(t, stack), InteractionHand.MAIN_HAND, new BlockHitResult(below.getCenter(), Direction.UP, below, false)));
    }

    private static Laptop laptop(GameTestHelper t) { return t.<Laptop>getBlockEntity(AT); }

    private static void says(GameTestHelper t, String words) { t.assertTrue(String.join("|", laptop(t).current().lines()).contains(words), "It shows " + laptop(t).current().lines() + ", " + laptop(t).reading()); }

    /** It works without a wire, and its files, its parts and its battery come along. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void aLaptopKeepsItsFilesOnTheWay(GameTestHelper t) {
        BusTests.floor(t);
        place(t, Content.LAPTOP.toStack());
        int[] charge = new int[1];
        t.startSequence().thenWaitUntil(() -> t.assertTrue(laptop(t).waits(), laptop(t).reading()))
                .thenExecute(() -> laptop(t).act(ComputerMachine.Action.TYPE, "echo remember > /home/note; echo done")).thenIdle(40)
                .thenExecute(() -> { charge[0] = laptop(t).charge(); t.getLevel().destroyBlock(t.absolutePos(AT), true); }).thenIdle(2)
                .thenExecute(() -> {
                    List<ItemEntity> dropped = t.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(t.absolutePos(AT)).inflate(3));
                    t.assertTrue(dropped.size() == 1 && dropped.getFirst().getItem().has(DataComponents.CONTAINER), "It dropped " + dropped);
                    ItemStack stack = dropped.getFirst().getItem().copy();
                    dropped.getFirst().discard();
                    place(t, stack);
                    t.assertTrue(charge[0] < 691_000_000 && Math.abs(laptop(t).charge() - charge[0]) < 1_000_000, "The battery had " + charge[0] + " and has " + laptop(t).charge());
                }).thenWaitUntil(() -> t.assertTrue(laptop(t).waits(), laptop(t).reading()))
                .thenExecute(() -> laptop(t).act(ComputerMachine.Action.TYPE, "clear; cat /home/note")).thenWaitUntil(() -> says(t, "remember")).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aLaptopChargesAndFolds(GameTestHelper t) {
        BusTests.floor(t);
        t.setBlock(GENERATOR, Content.GENERATOR.get().defaultBlockState().setValue(MachineBlock.ACTIVE, true));
        ItemStack stack = Content.LAPTOP.toStack();
        stack.set(Content.CHARGE, 0);
        place(t, stack);
        t.startSequence().thenIdle(30).thenExecute(() -> t.assertTrue(laptop(t).reading().startsWith("no power"), laptop(t).reading()))
                .thenExecute(() -> BusTests.connect(t, GENERATOR, "power", AT, "power", 2_000_000))
                .thenWaitUntil(() -> t.assertTrue(laptop(t).waits() && laptop(t).charge() > 1_000_000, laptop(t).reading()))
                .thenExecute(() -> {
                    FakePlayer player = player(t, ItemStack.EMPTY);
                    player.setShiftKeyDown(true);
                    laptop(t).use(player);
                    t.assertTrue(!laptop(t).open() && !laptop(t).current().on(), "It is still open");
                    player.setShiftKeyDown(false);
                    laptop(t).use(player);
                    t.assertTrue(laptop(t).open() && laptop(t).current().on(), "It did not open");
                }).thenSucceed();
    }

    /** Legs only stand at the ends of a row. */
    /** Papers with passwords lie in them, among the loot. */
    @GameTest(template = "empty")
    public static void officeLockersHoldPapers(GameTestHelper t) {
        t.setBlock(AT, Building.OFFICE_LOCKER.get());
        StorageCrate locker = (StorageCrate) t.getBlockEntity(AT);
        CompoundTag tag = new CompoundTag(), settings = new CompoundTag();
        settings.putString(Locker.NOTE, "The code is 1234");
        tag.put("settings", settings);
        tag.putString(RandomizableContainer.LOOT_TABLE_TAG, Subvoid.id("places/locker").toString());
        locker.loadWithComponents(tag, t.getLevel().registryAccess());
        locker.loadWithComponents(locker.saveWithoutMetadata(t.getLevel().registryAccess()), t.getLevel().registryAccess());
        t.assertValueEqual(IntStream.range(0, locker.getContainerSize()).mapToObj(locker::getItem).filter(stack -> NoteItem.text(stack).equals("The code is 1234")).count(), 1L, "papers");
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void desksJoin(GameTestHelper t) {
        BlockState desk = Building.DESK.get().defaultBlockState();
        t.setBlock(AT, desk);
        t.setBlock(AT.east(), desk);
        t.setBlock(AT.west(), Building.DESK_DRAWERS.get());
        t.assertBlockProperty(AT, Structures.Desk.LEFT, true);
        t.assertBlockProperty(AT, Structures.Desk.RIGHT, true);
        t.setBlock(AT.east(), desk.setValue(Structures.Turned.FACING, Direction.SOUTH));
        t.assertBlockProperty(AT, Structures.Desk.LEFT, false);
        t.succeed();
    }

    /** An office window breaks at once, glass with wire in it after a few bullets, and a viewport never. */
    @GameTest(template = "empty")
    public static void bulletsBreakWindows(GameTestHelper t) {
        t.setBlock(AT, Building.OFFICE_WINDOW.get());
        shoot(t);
        t.assertBlockPresent(Blocks.AIR, AT);
        t.setBlock(AT, Building.WIRE_GLASS.get());
        shoot(t);
        t.assertBlockPresent(Building.WIRE_GLASS.get(), AT);
        shoot(t);
        shoot(t);
        t.assertBlockPresent(Blocks.AIR, AT);
        t.setBlock(AT, Building.VIEWPORT.get());
        for (int i = 0; i < 9; i++) shoot(t);
        t.assertBlockPresent(Building.VIEWPORT.get(), AT);
        t.succeed();
    }

    private static void shoot(GameTestHelper t) { Panes.shot(t.getLevel(), t.absolutePos(AT), Direction.NORTH, 25); }
}
