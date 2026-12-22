package subvoid.dev;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Tablet;
import subvoid.sim.hardware.Chip;
import subvoid.sim.hardware.Part;
import subvoid.sim.shell.Firmware;

/** Microcontrollers and tablets in the hands of a player. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class TabletTests {
    private static final BlockPos GENERATOR = new BlockPos(2, 2, 2), DEVICE = new BlockPos(5, 2, 2), LAMP = new BlockPos(8, 3, 2);

    private TabletTests() {}

    private static FakePlayer player(GameTestHelper t, ItemStack held) {
        FakePlayer player = FakePlayerFactory.get(t.getLevel(), new GameProfile(UUID.randomUUID(), "tester"));
        player.setPos(t.absoluteVec(DEVICE.getCenter().add(0, 0, 2)));
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        return player;
    }

    /** What the item is used on, clicked from above. */
    private static UseOnContext on(GameTestHelper t, FakePlayer player, BlockPos at) {
        BlockPos pos = t.absolutePos(at);
        return new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
    }

    private static MachineBlockEntity machine(GameTestHelper t, BlockPos at) { return t.<MachineBlockEntity>getBlockEntity(at); }

    private static void generator(GameTestHelper t) {
        BusTests.floor(t);
        t.setBlock(GENERATOR, Content.GENERATOR.get().defaultBlockState().setValue(MachineBlock.ACTIVE, true));
    }

    private static void power(GameTestHelper t, BlockPos to) { BusTests.connect(t, GENERATOR, "power", to, "power", 2_000_000); }

    @GameTest(template = "empty")
    public static void firmwareStaysOnTheItem(GameTestHelper t) {
        Firmware firmware = Firmware.of("echo hello\n", true);
        ItemStack chip = Content.microcontroller(Chip.MILITARY);
        chip.set(Content.FIRMWARE, firmware);
        FakePlayer player = player(t, chip);
        generator(t);
        InteractionResult placed = chip.useOn(on(t, player, DEVICE.below()));
        t.assertTrue(t.getBlockState(DEVICE).getBlock() instanceof MachineBlock, "It was not placed: " + placed + " " + t.getBlockState(DEVICE));
        power(t, DEVICE);
        t.startSequence().thenIdle(5).thenExecute(() -> t.assertTrue(machine(t, DEVICE).reading().equals("waiting"), "It says " + machine(t, DEVICE).reading()))
                .thenExecute(() -> t.getLevel().destroyBlock(t.absolutePos(DEVICE), true)).thenIdle(2).thenExecute(() -> {
                    List<ItemEntity> dropped = t.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(t.absolutePos(DEVICE)).inflate(3), e -> e.getItem().has(Content.FIRMWARE));
                    t.assertTrue(dropped.size() == 1 && firmware.equals(dropped.getFirst().getItem().get(Content.FIRMWARE)), "It dropped " + dropped);
                }).thenSucceed();
    }

    /** There was only one kind of microcontroller before. Worlds from then have it under its old name. */
    @GameTest(template = "empty")
    public static void olderMicrocontrollersBecomeIndustrial(GameTestHelper t) {
        CompoundTag saved = new CompoundTag();
        saved.putString("Name", "subvoid:microcontroller");
        BlockState state = BlockState.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        t.assertTrue(state.is(((BlockItem) Content.microcontroller(Chip.INDUSTRIAL).getItem()).getBlock()), "It became " + state);
        BlockState placed = NbtUtils.readBlockState(t.getLevel().holderLookup(Registries.BLOCK), saved);
        t.assertTrue(placed.is(state.getBlock()), "In a site it became " + placed);
        saved = new CompoundTag();
        saved.putString("id", "subvoid:microcontroller");
        saved.putInt("count", 1);
        ItemStack stack = ItemStack.parseOptional(t.getLevel().registryAccess(), saved);
        t.assertTrue(stack.is(Content.microcontroller(Chip.INDUSTRIAL).getItem()), "It became " + stack);
        t.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void tabletFlashesAMicrocontrollerAndCharges(GameTestHelper t) {
        ItemStack tablet = Content.TABLET.toStack();
        tablet.set(Content.CHARGE, 9_000_000);
        FakePlayer player = player(t, tablet);
        generator(t);
        t.setBlock(DEVICE, ((BlockItem) Content.microcontroller(Chip.BASIC).getItem()).getBlock().defaultBlockState().setValue(MachineBlock.Mounted.FACE, AttachFace.FLOOR));
        power(t, DEVICE);
        int[] charge = new int[1];
        t.onEachTick(() -> tablet.inventoryTick(t.getLevel(), player, 0, true));
        t.startSequence().thenIdle(5).thenExecute(() -> tablet.onItemUseFirst(on(t, player, DEVICE)))
                .thenWaitUntil(() -> t.assertTrue(screen(player).contains("basic chip, blank"), "The tablet shows " + screen(player)))
                .thenExecute(() -> Tablet.openFor(player).act(ComputerMachine.Action.KEY, "enter"))
                .thenWaitUntil(() -> t.assertTrue(machine(t, DEVICE).reading().startsWith("running"), "The microcontroller says " + machine(t, DEVICE).reading()))
                .thenWaitUntil(() -> t.assertTrue(tablet.get(Content.CHARGE) > 12_000_000, "The battery holds " + tablet.get(Content.CHARGE)))
                .thenExecute(() -> player.setPos(player.position().add(0, 0, 9))).thenIdle(3).thenExecute(() -> charge[0] = tablet.get(Content.CHARGE))
                .thenIdle(40).thenExecute(() -> t.assertTrue(tablet.get(Content.CHARGE) <= charge[0], "It still charges without its cable")).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void tabletWorksALampByRadio(GameTestHelper t) {
        ItemStack tablet = Content.TABLET.toStack();
        tablet.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(Content.part(Part.BASIC_RADIO))));
        FakePlayer player = player(t, tablet);
        generator(t);
        t.setBlock(DEVICE, Content.ANTENNA.get().defaultBlockState().setValue(MachineBlock.Mounted.FACE, AttachFace.FLOOR));
        BusTests.onWall(t, LAMP, Content.LAMP.get());
        power(t, DEVICE);
        power(t, LAMP);
        BusTests.connect(t, DEVICE, "data", LAMP, "data", 256);
        machine(t, DEVICE).configure("channel", "11");
        machine(t, LAMP).configure("name", "far_lamp");
        t.onEachTick(() -> tablet.inventoryTick(t.getLevel(), player, 0, true));
        t.startSequence().thenIdle(5).thenExecute(() -> tablet.use(t.getLevel(), player, InteractionHand.MAIN_HAND)).thenIdle(20)
                .thenExecute(() -> t.assertTrue(machine(t, LAMP).reading().startsWith("60 W"), "The lamp says " + machine(t, LAMP).reading()))
                .thenExecute(() -> type(player, "channel 11")).thenIdle(60).thenExecute(() -> type(player, "echo 0 > /dev/far_lamp"))
                .thenWaitUntil(() -> t.assertTrue(machine(t, LAMP).reading().equals("switched off"), "The lamp says " + machine(t, LAMP).reading() + ", the tablet " + screen(player)))
                // Out of the hands of its owner it goes to sleep.
                .thenExecute(() -> player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY)).thenIdle(3).thenExecute(() -> t.assertTrue(Tablet.openFor(player) == null, "Its screen is still open")).thenSucceed();
    }

    private static void type(FakePlayer player, String line) { Tablet.openFor(player).act(ComputerMachine.Action.TYPE, line); }

    private static String screen(FakePlayer player) { return Tablet.openFor(player) == null ? "nothing" : String.join("|", Tablet.openFor(player).view().lines()); }
}
