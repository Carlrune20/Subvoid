package subvoid.dev;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;
import subvoid.mod.content.CellBank;
import subvoid.mod.content.CellCaseItem;
import subvoid.mod.content.CellMenu;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.PowerCell;
import subvoid.mod.content.PowerCellItem;

/** Lithium cells, energy and lapotron crystals, their field cases, and the blocks that hold them. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class CellTests {
    private static final BlockPos GENERATOR = new BlockPos(2, 2, 2), BANK = new BlockPos(6, 2, 2), LAMP = new BlockPos(10, 3, 2);
    private static final long WIRE = 2_000_000, MAH = 43_200;

    private CellTests() {}

    private static Block bank(int number) { return Content.CELL_BANKS.get(number).get(); }

    private static MachineBlockEntity machine(GameTestHelper t, BlockPos at) { return BusTests.machine(t, at); }

    private static ItemStack full(PowerCell kind) { return PowerCellItem.full(Content.cell(kind).getItem()); }

    private static long energy(ItemStack cell) { return cell.getOrDefault(Content.ENERGY, 0L); }

    private static long energy(List<ItemStack> cells) { return cells.stream().mapToLong(CellTests::energy).sum(); }

    private static List<ItemStack> inside(GameTestHelper t) {
        var cells = ((CellBank) machine(t, BANK)).cells();
        return IntStream.range(0, cells.getContainerSize()).mapToObj(cells::getItem).toList();
    }

    private static FakePlayer player(GameTestHelper t, ItemStack held) {
        FakePlayer player = FakePlayerFactory.get(t.getLevel(), new GameProfile(UUID.randomUUID(), "tester"));
        player.setPos(t.absoluteVec(LAMP.getCenter().add(0, 0, 2)));
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        return player;
    }

    private static void plug(GameTestHelper t, FakePlayer player, BlockPos at, boolean sneaks) {
        BlockPos pos = t.absolutePos(at);
        player.setShiftKeyDown(sneaks);
        player.getMainHandItem().onItemUseFirst(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false)));
        player.setShiftKeyDown(false);
    }

    /** Four cells go in by hand, charge from a generator, light a lamp without it, and drop with their charge. */
    @GameTest(template = "empty")
    public static void cellsInABlockWorkAsABattery(GameTestHelper t) {
        BusTests.generator(t);
        BusTests.floor(t);
        t.setBlock(BANK, bank(1));
        BusTests.onWall(t, LAMP, Content.LAMP.get());
        BusTests.connect(t, GENERATOR, "power", BANK, "power", WIRE);
        BusTests.connect(t, BANK, "power", LAMP, "power", WIRE);
        FakePlayer player = player(t, ItemStack.EMPTY);
        long[] before = new long[1];
        t.startSequence().thenExecute(() -> {
            t.assertTrue(!machine(t, BANK).accepts(Content.cell(PowerCell.LAPOTRON)), "It takes the other kind");
            for (int i = 0; i < 4; i++) BusTests.click(t, player, BANK, t.absolutePos(BANK).getCenter(), Direction.NORTH, Content.cell(PowerCell.ENERGY));
            t.assertTrue(player.getMainHandItem().isEmpty(), "The last cell is still in the hand");
            t.assertTrue(!machine(t, BANK).accepts(Content.cell(PowerCell.ENERGY)), "It takes a fifth cell");
        }).thenIdle(40).thenExecute(() -> {
            // 440 W are left over from the lamp, for about 40 ticks.
            long now = energy(inside(t));
            t.assertTrue(now > 700_000 && now < 1_000_000, "It holds " + now + " mJ, " + machine(t, BANK).reading());
            t.assertTrue(machine(t, BANK).getModelData().get(CellBank.SHOWN).filled() == 0b1111 && machine(t, BANK).getModelData().get(CellBank.SHOWN).charged() != 0, "It does not show its cells");
            machine(t, GENERATOR).use();
        }).thenIdle(2).thenExecute(() -> before[0] = energy(inside(t))).thenIdle(20).thenExecute(() -> {
            BusTests.active(t, LAMP, true);
            t.assertTrue(before[0] - energy(inside(t)) == 60_000, "A second of light took " + (before[0] - energy(inside(t))) + " mJ");
            before[0] = energy(inside(t));
            t.getLevel().destroyBlock(t.absolutePos(BANK), true);
        }).thenIdle(2).thenExecute(() -> {
            List<ItemStack> dropped = t.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(t.absolutePos(BANK)).inflate(3)).stream().map(ItemEntity::getItem).filter(stack -> stack.getItem() instanceof PowerCellItem).toList();
            t.assertTrue(dropped.size() == 4 && energy(dropped) == before[0], "It dropped " + dropped + " with " + energy(dropped) + " of " + before[0] + " mJ");
        }).thenSucceed();
    }

    /** The battery of older worlds becomes a power rig with its charge, and its item and that of the old cell have new names. */
    @GameTest(template = "empty")
    public static void oldBatteriesBecomePowerRigs(GameTestHelper t) {
        t.assertTrue(BuiltInRegistries.BLOCK.get(Subvoid.id("battery")) == Content.POWER_RIG.get(), "The old block is gone");
        t.assertTrue(BuiltInRegistries.ITEM.get(Subvoid.id("battery")) == Content.POWER_RIG.asItem() && BuiltInRegistries.ITEM.get(Subvoid.id("battery_cell")) == Content.cell(PowerCell.LITHIUM).getItem(), "An old item is gone");
        t.setBlock(BANK, Content.POWER_RIG.get());
        MachineBlockEntity rig = machine(t, BANK);
        var registries = t.getLevel().registryAccess();
        var saved = rig.saveWithFullMetadata(registries);
        saved.remove("Items");
        saved.putLong("stored", 4_000 * MAH);
        rig.loadWithComponents(saved, registries);
        t.assertTrue(rig.reading().equals("4,000 of 8,000 mAh, 0 W, 4 of 4 cells"), rig.reading());
        t.succeed();
    }

    /** Sites say what is in a block, and it stays there when the world is saved. */
    @GameTest(template = "empty")
    public static void sitesFillBlocksWithCells(GameTestHelper t) {
        t.setBlock(BANK, bank(4));
        MachineBlockEntity bank = machine(t, BANK);
        bank.configure("cells", "7");
        bank.configure("charge", "50");
        var registries = t.getLevel().registryAccess();
        var saved = bank.saveWithFullMetadata(registries);
        saved.remove("Items");
        bank.loadWithComponents(saved, registries);
        t.assertTrue(bank.reading().equals("700,000 of 1,400,000 mAh, 0 W, 7 of 9 cells"), bank.reading());
        ((CellBank) bank).cells().removeItemNoUpdate(2);
        bank.loadWithComponents(bank.saveWithFullMetadata(registries), registries);
        t.assertTrue(bank.reading().equals("600,000 of 1,200,000 mAh, 0 W, 6 of 9 cells") && inside(t).get(2).isEmpty() && !inside(t).get(6).isEmpty(), "Loaded again: " + bank.reading());
        t.succeed();
    }

    /** The battery of a place that nobody has found keeps its charge, and loses it once someone opens it or puts a cable on its wires. */
    @GameTest(template = "empty")
    public static void sealedBatteriesLastUntilSomeoneTouchesThem(GameTestHelper t) {
        BusTests.floor(t);
        t.setBlock(BANK, Content.POWER_RIG.get());
        BusTests.onWall(t, LAMP, Content.LAMP.get());
        MachineBlockEntity bank = machine(t, BANK);
        var registries = t.getLevel().registryAccess();
        Runnable seal = () -> {
            for (var setting : Map.of("cells", "4", "charge", "50", "sealed", "true").entrySet()) bank.configure(setting.getKey(), setting.getValue());
            var saved = bank.saveWithFullMetadata(registries);
            saved.remove("Items");
            saved.remove("sealed");
            bank.loadWithComponents(saved, registries);
            bank.loadWithComponents(bank.saveWithFullMetadata(registries), registries);
        };
        seal.run();
        BusTests.connect(t, BANK, "power", LAMP, "power", WIRE);
        long full = 4_000 * MAH;
        FakePlayer player = player(t, Content.cell(PowerCell.ENERGY));
        t.startSequence().thenIdle(40).thenExecute(() -> {
            BusTests.active(t, LAMP, true);
            t.assertTrue(energy(inside(t)) == full, "It lost charge: " + bank.reading());
            plug(t, player, LAMP, false);
        }).thenIdle(20).thenExecute(() -> {
            t.assertTrue(energy(inside(t)) < full, "Someone gets power from it without end: " + bank.reading());
            plug(t, player, LAMP, false);
            seal.run();
        }).thenIdle(20).thenExecute(() -> {
            t.assertTrue(energy(inside(t)) == full, "It lost charge again: " + bank.reading());
            bank.use(player);
        }).thenIdle(20).thenExecute(() -> t.assertTrue(energy(inside(t)) < full, "It is still sealed: " + bank.reading())).thenSucceed();
    }

    /** A cell in the hand charges at any machine with power, until its owner walks away. */
    @GameTest(template = "empty")
    public static void cellChargesOnACable(GameTestHelper t) {
        BusTests.generator(t);
        ItemStack cell = Content.cell(PowerCell.LAPOTRON);
        FakePlayer player = player(t, cell);
        player.setPos(t.absoluteVec(GENERATOR.getCenter().add(0, 0, 2)));
        long[] before = new long[1];
        t.startSequence().thenExecute(() -> plug(t, player, GENERATOR, false)).thenIdle(20).thenExecute(() -> {
            t.assertTrue(energy(cell) >= 450_000 && energy(cell) <= 525_000, "After a second at 500 W it holds " + energy(cell) + " mJ");
            player.setPos(player.position().add(0, 0, 9));
        }).thenIdle(2).thenExecute(() -> before[0] = energy(cell)).thenIdle(10).thenExecute(() -> {
            t.assertTrue(energy(cell) == before[0], "It charges without its cable");
            player.setPos(player.position().add(0, 0, -9));
            plug(t, player, GENERATOR, false);
        }).thenIdle(5).thenExecute(() -> {
            t.assertTrue(energy(cell) > before[0], "It did not plug in again");
            plug(t, player, GENERATOR, false);
            before[0] = energy(cell);
        }).thenIdle(5).thenExecute(() -> t.assertTrue(energy(cell) == before[0], "A second click did not take out the cable")).thenSucceed();
    }

    /** A field case in the hand lights a lamp that has no other power. */
    @GameTest(template = "empty")
    public static void fieldCasePowersALamp(GameTestHelper t) {
        BusTests.floor(t);
        BusTests.onWall(t, LAMP, Content.LAMP.get());
        ItemStack held = Content.cellCase(PowerCell.ENERGY);
        CellCaseItem.cells(held, List.of(Content.cell(PowerCell.ENERGY), full(PowerCell.ENERGY), ItemStack.EMPTY, full(PowerCell.ENERGY)));
        FakePlayer player = player(t, held);
        t.assertTrue(CellCaseItem.shown(held).equals(new PowerCell.Shown(0b1011, 0b1010, 3)), "It shows " + CellCaseItem.shown(held));
        t.startSequence().thenExecute(() -> plug(t, player, LAMP, true)).thenIdle(20).thenExecute(() -> {
            BusTests.active(t, LAMP, true);
            long used = 40_000 * MAH - energy(CellCaseItem.cells(held));
            t.assertTrue(used >= 54_000 && used <= 63_000, "A second of light took " + used + " mJ");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }).thenIdle(3).thenExecute(() -> BusTests.active(t, LAMP, false)).thenSucceed();
    }

    /** Someone opens a case, fills it, and cannot put the case somewhere else in the meantime. */
    @GameTest(template = "empty")
    public static void fieldCaseOpensInTheHand(GameTestHelper t) {
        // Fake players do not open anything by themselves.
        FakePlayer player = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "tester")) {
            @Override
            public OptionalInt openMenu(MenuProvider provider, Consumer<RegistryFriendlyByteBuf> extra) {
                containerMenu = provider.createMenu(1, getInventory(), this);
                return OptionalInt.of(1);
            }
        };
        ItemStack held = Content.cellCase(PowerCell.LAPOTRON);
        player.getInventory().selected = 2;
        player.getInventory().setItem(2, held);
        for (int i = 0; i < 5; i++) player.getInventory().setItem(9 + i, full(PowerCell.LAPOTRON));
        player.getInventory().setItem(14, full(PowerCell.ENERGY));
        held.use(t.getLevel(), player, InteractionHand.MAIN_HAND);
        t.assertTrue(player.containerMenu instanceof CellMenu, "It did not open");
        CellMenu menu = (CellMenu) player.containerMenu;
        for (int slot : new int[] {4, 5, 6, 7, 8, 9}) menu.clicked(slot, 0, ClickType.QUICK_MOVE, player);
        t.assertTrue(menu.charge().equals("800,000") && energy(CellCaseItem.cells(held)) == 800_000 * MAH, "It holds " + menu.charge());
        t.assertTrue(player.getInventory().getItem(14).is(Content.cell(PowerCell.ENERGY).getItem()) && !player.getInventory().getItem(13).isEmpty(), "Too much went in");
        menu.clicked(0, 0, ClickType.PICKUP, player);
        t.assertTrue(energy(CellCaseItem.cells(held)) == 600_000 * MAH && energy(menu.getCarried()) == 200_000 * MAH, "A cell did not come out");
        // By a click, by a number key over an empty place, and by throwing it
        int own = 4 + 27 + 2;
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(own, 0, ClickType.PICKUP, player);
        menu.clicked(4 + 20, 2, ClickType.SWAP, player);
        menu.clicked(own, 1, ClickType.THROW, player);
        menu.clicked(own, 0, ClickType.QUICK_MOVE, player);
        t.assertTrue(player.getInventory().getItem(2) == held && menu.getCarried().isEmpty(), "The case moved");
        player.getInventory().selected = 3;
        t.assertTrue(!menu.stillValid(player), "It stays open in the pocket");
        t.succeed();
    }
}
