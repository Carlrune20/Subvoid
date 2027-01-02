package subvoid.dev;

import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.network.connection.ConnectionType;
import subvoid.mod.Stacks;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Building;
import subvoid.mod.content.Content;

/** Stacks of 128: what has them, and that nothing on their way cuts them down or loses them. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class StackTests {
    private static final BlockPos AT = new BlockPos(2, 2, 2);

    private StackTests() {}

    private static ItemStack full() { return new ItemStack(Items.DIAMOND, Stacks.MOST); }

    private static void same(GameTestHelper t, ItemStack found, String where) { t.assertTrue(ItemStack.matches(found, full()), where + " has " + found); }

    @GameTest(template = "empty")
    public static void onlyWhatHad64Has128(GameTestHelper t) {
        List<Item> left = BuiltInRegistries.ITEM.stream().filter(item -> item.getDefaultMaxStackSize() == 64 || item.getDefaultMaxStackSize() > Stacks.MOST).toList();
        t.assertTrue(left.isEmpty(), "These do not stack to 128: " + left);
        for (Item item : List.of(Items.STONE, Items.DIAMOND, BuiltInRegistries.ITEM.get(Subvoid.id("ammo_5_56mm")), BuiltInRegistries.ITEM.get(Subvoid.id("steel_plate"))))
            t.assertTrue(new ItemStack(item).getMaxStackSize() == 128, item + " stacks to " + new ItemStack(item).getMaxStackSize());
        t.assertTrue(new ItemStack(Items.ENDER_PEARL).getMaxStackSize() == 16 && new ItemStack(Items.IRON_SWORD).getMaxStackSize() == 1, "Smaller limits changed");
        t.assertTrue(Content.FUEL_CAN.toStack().getMaxStackSize() == 8 && Content.SOLAR_PANEL.toStack().getMaxStackSize() == 16, "Smaller limits of the mod changed");
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void theyAreSavedAndSent(GameTestHelper t) {
        var registries = t.getLevel().registryAccess();
        same(t, ItemStack.parseOptional(registries, (CompoundTag) full().save(registries)), "What was saved");
        // A stack that carries its own limit
        ItemStack limited = new ItemStack(Items.ENDER_PEARL, 100);
        limited.set(DataComponents.MAX_STACK_SIZE, Stacks.MOST);
        t.assertTrue(ItemStack.matches(ItemStack.parseOptional(registries, (CompoundTag) limited.save(registries)), limited), "Its own limit is not saved");
        // The creative menu sends stacks this way, and it checks them
        var codec = ItemStack.validatedStreamCodec(ItemStack.OPTIONAL_STREAM_CODEC);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries, ConnectionType.NEOFORGE);
        codec.encode(buffer, full());
        same(t, codec.decode(buffer), "What was sent");
        buffer.release();
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void containersHoldAndKeepThem(GameTestHelper t) {
        for (Block block : List.of(Blocks.CHEST, Blocks.BARREL, Blocks.HOPPER, Blocks.SHULKER_BOX, Building.STORAGE_CRATE.get(), Content.BOLTED_LOCKER.get())) {
            t.setBlock(AT, block);
            IItemHandler items = t.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, t.absolutePos(AT), null);
            t.assertTrue(items != null, block + " takes nothing");
            t.assertTrue(ItemHandlerHelper.insertItem(items, full(), false).isEmpty(), block + " does not take all");
            same(t, items.getStackInSlot(0), block.toString());
            var registries = t.getLevel().registryAccess();
            BlockEntity here = t.getBlockEntity(AT);
            CompoundTag saved = here.saveWithFullMetadata(registries);
            BlockEntity loaded = BlockEntity.loadStatic(t.absolutePos(AT), here.getBlockState(), saved, registries);
            t.assertTrue(loaded instanceof net.minecraft.world.Container box && ItemStack.matches(box.getItem(0), full()), block + " loses them when it is saved");
            ((net.minecraft.world.Container) here).clearContent();
        }
        ItemStackHandler handler = new ItemStackHandler(1);
        t.assertTrue(handler.insertItem(0, full(), false).isEmpty(), "A container of NeoForge does not take all");
        t.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void hoppersFillThem(GameTestHelper t) {
        t.setBlock(AT, Blocks.CHEST);
        t.setBlock(AT.above(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, net.minecraft.core.Direction.DOWN));
        net.minecraft.world.Container chest = t.getBlockEntity(AT);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 126));
        HopperBlockEntity hopper = t.getBlockEntity(AT.above());
        hopper.setItem(0, new ItemStack(Items.DIAMOND, 3));
        t.succeedWhen(() -> {
            same(t, chest.getItem(0), "The chest");
            t.assertTrue(chest.getItem(1).getCount() == 1, "The next one went to " + chest.getItem(1));
        });
    }

    @GameTest(template = "empty")
    public static void playersPickThemUpAndCommandsGiveThem(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        player.getInventory().add(new ItemStack(Items.DIAMOND, 100));
        player.getInventory().add(new ItemStack(Items.DIAMOND, 28));
        same(t, player.getInventory().getItem(0), "The inventory");
        player.getInventory().clearContent();
        var commands = player.server.getCommands();
        commands.performPrefixedCommand(player.createCommandSourceStack().withPermission(4), "item replace entity @s hotbar.3 with diamond 128");
        same(t, player.getInventory().getItem(3), "The command /item");
        player.getInventory().clearContent();
        commands.performPrefixedCommand(player.createCommandSourceStack().withPermission(4), "give @s diamond 128");
        same(t, player.getInventory().getItem(0), "The command /give");
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void theyJoinOnTheGround(GameTestHelper t) {
        BusTests.floor(t);
        var at = t.absoluteVec(AT.getBottomCenter());
        for (int i = 0; i < 2; i++) t.getLevel().addFreshEntity(new ItemEntity(t.getLevel(), at.x, at.y, at.z, new ItemStack(Items.DIAMOND, 64), 0, 0, 0));
        t.succeedWhen(() -> {
            var found = t.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(t.absolutePos(AT)).inflate(2));
            t.assertTrue(found.size() == 1, "There are " + found.size() + " stacks");
            same(t, found.getFirst().getItem(), "The ground");
        });
    }
}
