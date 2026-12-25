package subvoid.dev;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import subvoid.mod.Subvoid;
import subvoid.mod.body.Body;
import subvoid.mod.body.LootBag;
import subvoid.mod.body.SupplyItem;
import subvoid.mod.body.SupplyItem.Supply;
import subvoid.mod.content.Content;
import subvoid.sim.body.Vitals;

/** Health, hunger, medicine and loot bags. The players here only move on when a test says so. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class BodyTests {
    static final BlockPos PLACE = new BlockPos(5, 2, 5);

    private BodyTests() {}

    static ServerPlayer player(GameTestHelper t) { return player(t, 100); }

    private static ServerPlayer player(GameTestHelper t, int maxHealth) {
        BusTests.floor(t);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "tester"), false);
        ServerPlayer player = new ServerPlayer(t.getLevel().getServer(), t.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(maxHealth);
        player.setHealth(maxHealth);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        // The connection takes this for itself.
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        player.server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.moveTo(t.absoluteVec(PLACE.getBottomCenter()));
        player.getInventory().clearContent();
        // Players cannot be hurt for some time after they join.
        for (int i = 0; i < 61; i++) player.tick();
        return player;
    }

    static void leave(ServerPlayer player) { player.server.getPlayerList().remove(player); }

    private static void health(GameTestHelper t, ServerPlayer player, double expected) { t.assertTrue(Math.abs(player.getHealth() - expected) < 0.01, "Health is " + player.getHealth() + ", not " + expected); }

    private static List<LootBag> bags(GameTestHelper t) { return t.getLevel().getEntitiesOfClass(LootBag.class, new AABB(t.absolutePos(PLACE)).inflate(4)); }

    @GameTest(template = "empty")
    public static void hitsCountFiveTimesAndBleed(GameTestHelper t) {
        ServerPlayer player = player(t);
        health(t, player, 100);
        player.hurt(player.damageSources().fall(), 4);
        health(t, player, 80);
        t.assertTrue(Body.vitals(player).bleeding() == 0, "A fall does not bleed");
        player.invulnerableTime = 0;
        player.hurt(player.damageSources().arrow(new Arrow(t.getLevel(), 0, 0, 0, Items.ARROW.getDefaultInstance(), null), null), 4);
        health(t, player, 60);
        t.assertTrue(Body.vitals(player).bleeding() == 1, "An arrow bleeds");
        for (int i = 0; i < 100; i++) Body.tick(player);
        health(t, player, 58);
        leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void playersFromOlderWorldsGetFullHealth(GameTestHelper t) {
        ServerPlayer player = player(t, 20);
        health(t, player, 100);
        leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void bleedingKills(GameTestHelper t) {
        ServerPlayer player = player(t);
        player.setHealth(1);
        Body.set(player, new Vitals(100, 100, 3, 0));
        for (int i = 0; i < 40; i++) Body.tick(player);
        t.assertTrue(player.isDeadOrDying(), "Health is " + player.getHealth());
        t.assertTrue(player.getLastDamageSource() != null && player.getLastDamageSource().is(Body.BLED_TO_DEATH), "Died of " + player.getLastDamageSource());
        leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void suppliesWork(GameTestHelper t) {
        ServerPlayer player = player(t);
        player.setHealth(30);
        Body.set(player, new Vitals(30, 100, 2, 0));
        use(t, player, Supply.BANDAGE, true);
        t.assertTrue(Body.vitals(player).bleeding() == 0, "It still bleeds");
        use(t, player, Supply.BANDAGE, false);
        use(t, player, Supply.MEDKIT, true);
        // Two points went while the bandage was put on.
        health(t, player, 78);
        use(t, player, Supply.PAINKILLERS, true);
        t.assertTrue(Body.vitals(player).painkillers() > 0, "The painkillers do nothing");
        use(t, player, Supply.CANNED_FOOD, true);
        t.assertTrue(Math.abs(Body.vitals(player).hunger() - 70) < 1, "Hunger is " + Body.vitals(player).hunger());
        use(t, player, Supply.RATION, true);
        use(t, player, Supply.RATION, false);
        Body.set(player, new Vitals(50, 100, 0, 0));
        eat(player, new ItemStack(Items.BREAD));
        t.assertTrue(Math.abs(Body.vitals(player).hunger() - 75) < 1, "Bread makes hunger " + Body.vitals(player).hunger());
        leave(player);
        t.succeed();
    }

    /** Uses something up, unless it is of no use now. */
    private static void use(GameTestHelper t, ServerPlayer player, Supply supply, boolean works) {
        ItemStack stack = new ItemStack(Content.supply(supply), 2);
        eat(player, stack);
        t.assertTrue(stack.getCount() == (works ? 1 : 2), supply + ": " + stack.getCount() + " left of 2");
    }

    private static void eat(ServerPlayer player, ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.use(player.level(), player, InteractionHand.MAIN_HAND);
        for (int i = 0; i < 200 && player.isUsingItem(); i++) player.doTick();
    }

    @GameTest(template = "empty")
    public static void aHitInterruptsMedicineButNotFood(GameTestHelper t) {
        ServerPlayer player = player(t);
        player.setHealth(50);
        Body.set(player, new Vitals(50, 100, 0, 0));
        for (Supply supply : List.of(Supply.MEDKIT, Supply.CANNED_FOOD)) {
            ItemStack stack = new ItemStack(Content.supply(supply));
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            stack.use(player.level(), player, InteractionHand.MAIN_HAND);
            player.invulnerableTime = 0;
            player.hurt(player.damageSources().fall(), 1);
            t.assertTrue(player.isUsingItem() == (supply == Supply.CANNED_FOOD), supply + " after a hit: " + player.isUsingItem());
            player.stopUsingItem();
        }
        leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void tiredPeopleAreSlowerAndRunOutOfBreath(GameTestHelper t) {
        ServerPlayer player = player(t);
        double speed = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        Body.set(player, new Vitals(10, 100, 0, 0));
        Body.tick(player);
        t.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) < speed * 0.9, "Not slower");
        player.setSprinting(true);
        for (int i = 0; i < 100; i++) Body.tick(player);
        t.assertTrue(!player.isSprinting() && player.getFoodData().getFoodLevel() <= 6, "Still sprints");
        Body.set(player, new Vitals(90, 100, 0, 0));
        Body.tick(player);
        t.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed && player.getFoodData().getFoodLevel() > 6, "Still tired");
        leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void nobodyHasAnOffHand(GameTestHelper t) {
        ServerPlayer player = player(t);
        t.assertFalse(player.inventoryMenu.getSlot(InventoryMenu.SHIELD_SLOT).isActive(), "The slot is there");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
        player.connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
        t.assertTrue(player.getMainHandItem().is(Items.SHIELD), "The hands were swapped");
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TORCH, 7));
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        t.assertTrue(player.getOffhandItem().isEmpty() && player.getInventory().countItem(Items.TORCH) == 7, "The torches did not move");
        leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void aBagKeepsEverythingUntilItIsEmpty(GameTestHelper t) {
        ServerPlayer player = player(t);
        for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.IRON_SWORD));
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        player.inventoryMenu.setCarried(new ItemStack(Items.DIAMOND, 3));
        player.inventoryMenu.getCraftSlots().setItem(0, new ItemStack(Items.STICK, 7));
        player.hurt(player.damageSources().fall(), 1000);
        t.assertTrue(player.isDeadOrDying(), "Health is " + player.getHealth());
        leave(player);
        t.assertTrue(bags(t).size() == 1, "There are " + bags(t).size() + " bags");
        LootBag bag = bags(t).getFirst();

        CompoundTag saved = new CompoundTag();
        t.assertTrue(bag.save(saved), "It is not saved");
        bag.discard();
        LootBag loaded = (LootBag) EntityType.create(saved, t.getLevel()).orElseThrow();
        t.getLevel().addFreshEntity(loaded);

        ServerPlayer finder = player(t);
        finder.setShiftKeyDown(true);
        loaded.interact(finder, InteractionHand.MAIN_HAND);
        t.assertTrue(finder.getInventory().countItem(Items.IRON_SWORD) == 36, "Took " + finder.getInventory().countItem(Items.IRON_SWORD) + " swords");
        loaded.tick();
        t.assertTrue(loaded.isAlive() && !loaded.isEmpty(), "The bag went away with things in it");
        finder.getInventory().clearContent();
        loaded.interact(finder, InteractionHand.MAIN_HAND);
        var found = finder.getInventory();
        t.assertTrue(found.countItem(Items.IRON_HELMET) == 1 && found.countItem(Items.DIAMOND) == 3 && found.countItem(Items.STICK) == 7, "Something is missing: " + found.items);
        loaded.tick();
        t.assertTrue(!loaded.isAlive(), "The empty bag is still there");
        leave(finder);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void thoseWhoFallOutOfTheWorldLeaveTheirBagOnTheGround(GameTestHelper t) {
        ServerPlayer player = player(t);
        player.setOnGround(true);
        Body.tick(player);
        player.setOnGround(false);
        player.getInventory().add(new ItemStack(Items.DIAMOND));
        Vec3 at = player.position();
        player.moveTo(at.x, t.getLevel().getMinBuildHeight() - 70, at.z);
        player.kill();
        leave(player);
        t.assertTrue(bags(t).size() == 1 && bags(t).getFirst().position().distanceTo(at) < 0.1, "The bags are " + bags(t));
        bags(t).forEach(LootBag::discard);
        t.succeed();
    }
}
