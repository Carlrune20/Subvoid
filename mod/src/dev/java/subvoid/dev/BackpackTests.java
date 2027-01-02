package subvoid.dev;

import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;
import subvoid.mod.body.Backpacks;
import subvoid.mod.body.Body;
import subvoid.mod.body.LootBag;
import subvoid.mod.body.Pack;
import subvoid.mod.content.Content;

/** Backpacks: what fits, what they weigh, and that nothing gets lost or doubled. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class BackpackTests {
    private static final int FIRST = Backpacks.SLOT + 1;

    private BackpackTests() {}

    private static ItemStack small() { return Content.BACKPACKS.getFirst().toStack(); }

    private static ItemStack large() { return Content.BACKPACKS.getLast().toStack(); }

    private static ServerPlayer wearing(GameTestHelper t, ItemStack pack) {
        ServerPlayer player = BodyTests.player(t);
        Backpacks.pack(player).setItem(0, pack);
        return player;
    }

    private static void click(ServerPlayer player, int slot, ClickType type) { player.containerMenu.clicked(slot, 0, type, player); }

    /** Everything of one kind that someone has on them. */
    private static int count(ServerPlayer player, Item item) {
        Pack pack = Backpacks.pack(player);
        int count = player.getInventory().countItem(item);
        for (int i = 1; i <= Pack.MOST; i++) if (pack.getItem(i).is(item)) count += pack.getItem(i).getCount();
        return count;
    }

    private static void fill(ServerPlayer player) { for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.IRON_SWORD)); }

    @GameTest(template = "empty")
    public static void aBackpackIsPutOnAndSwapped(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        player.setItemInHand(InteractionHand.MAIN_HAND, small());
        player.gameMode.useItem(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
        Pack pack = Backpacks.pack(player);
        t.assertTrue(pack.slots() == 9 && player.getMainHandItem().isEmpty(), "It has " + pack.slots() + " slots, and " + player.getMainHandItem() + " is in the hand");
        pack.setItem(4, new ItemStack(Items.DIAMOND, 5));
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        t.assertTrue(Backpacks.seen(player).is(small().getItem()), "Nobody can see it");
        player.setItemInHand(InteractionHand.MAIN_HAND, large());
        player.gameMode.useItem(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
        t.assertTrue(pack.slots() == 27 && pack.used() == 0, "The other one has " + pack.used() + " things in it");
        player.gameMode.useItem(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
        t.assertTrue(pack.slots() == 9 && pack.getItem(4).getCount() == 5, "The diamonds are gone");
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void clicksMoveThingsInAndOut(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        t.assertTrue(player.inventoryMenu.slots.size() == FIRST + Pack.MOST, "The menu has " + player.inventoryMenu.slots.size() + " slots");
        int from = InventoryMenu.INV_SLOT_START;
        player.getInventory().setItem(9, small());
        click(player, from, ClickType.QUICK_MOVE);
        Pack pack = Backpacks.pack(player);
        t.assertTrue(pack.slots() == 9 && player.getInventory().getItem(9).isEmpty(), "Shift does not put it on");
        player.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 80));
        click(player, from, ClickType.QUICK_MOVE);
        player.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 80));
        click(player, from, ClickType.QUICK_MOVE);
        t.assertTrue(pack.getItem(1).getCount() == 128 && pack.getItem(2).getCount() == 32 && player.getInventory().isEmpty(), "Shift put in " + pack.getItem(1) + " and " + pack.getItem(2));
        // A backpack cannot hold another, nor more than it has slots
        player.inventoryMenu.setCarried(large());
        click(player, FIRST + 3, ClickType.PICKUP);
        t.assertTrue(pack.getItem(4).isEmpty() && !player.inventoryMenu.getCarried().isEmpty(), "There is a backpack in the backpack");
        player.inventoryMenu.setCarried(new ItemStack(Items.STICK, 3));
        click(player, FIRST + 9, ClickType.PICKUP);
        t.assertTrue(player.inventoryMenu.getCarried().getCount() == 3, "The tenth of nine slots took something");
        click(player, FIRST + 8, ClickType.PICKUP);
        t.assertTrue(pack.getItem(9).getCount() == 3 && player.inventoryMenu.getCarried().isEmpty(), "The ninth slot is " + pack.getItem(9));
        // Off with everything in it, and on again
        click(player, Backpacks.SLOT, ClickType.PICKUP);
        t.assertTrue(pack.isEmpty() && pack.used() == 0 && count(player, Items.DIAMOND) == 0, "Something stayed behind");
        click(player, Backpacks.SLOT, ClickType.PICKUP);
        t.assertTrue(count(player, Items.DIAMOND) == 160 && count(player, Items.STICK) == 3, "There are " + count(player, Items.DIAMOND) + " diamonds");
        click(player, FIRST, ClickType.QUICK_MOVE);
        t.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 128 && count(player, Items.DIAMOND) == 160, "Shift does not take it out");
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void fullInventoriesGoOnInTheBackpack(GameTestHelper t) {
        ServerPlayer player = wearing(t, small());
        fill(player);
        ItemEntity found = new ItemEntity(t.getLevel(), player.getX(), player.getY(), player.getZ(), new ItemStack(Items.DIAMOND, 7));
        found.setNoPickUpDelay();
        found.playerTouch(player);
        t.assertTrue(found.isRemoved() && count(player, Items.DIAMOND) == 7, "Picked up " + count(player, Items.DIAMOND) + " of 7");
        SimpleContainer chest = new SimpleContainer(27);
        for (int i = 0; i < 10; i++) chest.setItem(i, new ItemStack(Items.GOLDEN_SWORD));
        player.containerMenu = ChestMenu.threeRows(5, player.getInventory(), chest);
        for (int i = 0; i < 10; i++) click(player, i, ClickType.QUICK_MOVE);
        player.containerMenu = player.inventoryMenu;
        t.assertTrue(count(player, Items.GOLDEN_SWORD) == 8 && chest.countItem(Items.GOLDEN_SWORD) == 2, "Took " + count(player, Items.GOLDEN_SWORD) + " swords and left " + chest.countItem(Items.GOLDEN_SWORD));
        // With no room anywhere, nothing moves within the backpack either
        click(player, FIRST, ClickType.QUICK_MOVE);
        t.assertTrue(count(player, Items.DIAMOND) == 7 && Backpacks.pack(player).used() == 9, "Now there are " + count(player, Items.DIAMOND) + " diamonds");
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void fullBackpacksAreHeavy(GameTestHelper t) {
        ServerPlayer player = wearing(t, large());
        Body.tick(player);
        double empty = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        for (int i = 1; i <= Pack.MOST; i++) Backpacks.pack(player).setItem(i, new ItemStack(Items.IRON_SWORD));
        t.assertTrue(Math.abs(Backpacks.weight(player) - 9.75) < 0.01, "It weighs " + Backpacks.weight(player));
        Body.tick(player);
        t.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) < empty * 0.95, "It slows nobody down");
        // One in the inventory weighs as much
        player.getInventory().setItem(3, Backpacks.pack(player).removeItemNoUpdate(0));
        t.assertTrue(Math.abs(Backpacks.weight(player) - 9.75) < 0.01, "Carried by hand it weighs " + Backpacks.weight(player));
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void backpacksAreSaved(GameTestHelper t) {
        ServerPlayer player = wearing(t, large());
        Backpacks.pack(player).setItem(27, new ItemStack(Items.DIAMOND, 9));
        CompoundTag saved = player.saveWithoutId(new CompoundTag());
        ServerPlayer other = BodyTests.player(t);
        var id = other.getUUID();
        other.load(saved);
        other.setUUID(id);
        t.assertTrue(Backpacks.pack(other).slots() == 27 && Backpacks.pack(other).getItem(27).getCount() == 9, "Loaded " + Backpacks.pack(other).worn());
        BodyTests.leave(player);
        BodyTests.leave(other);
        t.succeed();
    }

    /** Runs alone, because it changes a rule of the world. */
    @GameTest(template = "empty", batch = "keep_inventory")
    public static void theDeadLeaveTheirBackpackInTheBag(GameTestHelper t) {
        GameRules.BooleanValue keep = t.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        ServerPlayer lucky = wearing(t, small());
        keep.set(true, t.getLevel().getServer());
        lucky.kill();
        keep.set(false, t.getLevel().getServer());
        ServerPlayer again = lucky.server.getPlayerList().respawn(lucky, false, Entity.RemovalReason.KILLED);
        t.assertTrue(Backpacks.pack(again).slots() == 9, "The rule does not keep it");
        BodyTests.leave(again);

        ServerPlayer player = wearing(t, large());
        fill(player);
        Backpacks.pack(player).setItem(2, new ItemStack(Items.DIAMOND, 6));
        player.kill();
        ServerPlayer next = player.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
        t.assertTrue(Backpacks.pack(next).isEmpty(), "They came back with it");
        BodyTests.leave(next);
        List<LootBag> bags = t.getLevel().getEntitiesOfClass(LootBag.class, new AABB(t.absolutePos(BodyTests.PLACE)).inflate(4));
        t.assertTrue(bags.size() == 1, "There are " + bags.size() + " bags");
        ServerPlayer finder = BodyTests.player(t);
        finder.setShiftKeyDown(true);
        bags.getFirst().interact(finder, InteractionHand.MAIN_HAND);
        t.assertTrue(Backpacks.pack(finder).slots() == 27 && count(finder, Items.DIAMOND) == 6 && count(finder, Items.IRON_SWORD) == 36, "Found " + Backpacks.pack(finder).worn() + " and " + count(finder, Items.IRON_SWORD) + " swords");
        bags.getFirst().tick();
        t.assertTrue(!bags.getFirst().isAlive(), "Something is left in the bag");
        BodyTests.leave(finder);
        t.succeed();
    }
}
