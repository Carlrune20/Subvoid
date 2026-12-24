package subvoid.dev;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Fighting;
import subvoid.mod.arms.GunInput.Aimed;
import subvoid.mod.arms.Protection;
import subvoid.mod.arms.Target;
import subvoid.mod.body.Body;
import subvoid.mod.body.Movement;
import subvoid.mod.content.Arms;
import subvoid.mod.content.Content;
import subvoid.sim.body.Vitals;

/** Armor against bullets, blows and teeth, its weight, and what melee weapons do. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class ArmorTests {
    private static final BlockPos NEAR = BodyTests.PLACE.south(2), FAR = BodyTests.PLACE.south(4);

    private ArmorTests() {}

    private static void wear(LivingEntity wearer, String set) { for (var piece : Arms.ARMOR) if (piece.get().set.equals(set)) wearer.setItemSlot(piece.get().getEquipmentSlot(), piece.toStack()); }

    private static boolean swing(ServerPlayer player, Vec3 at, double now) {
        Vec3 eyes = player.getEyePosition(), way = at.subtract(eyes);
        return Fighting.swing(player, new Aimed(eyes, (float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())), 0), player.level().getGameTime(), now);
    }

    private static void near(GameTestHelper t, double value, double expected, String what) { t.assertTrue(Math.abs(value - expected) < 0.06, what + " is " + value + ", not " + expected); }

    @GameTest(template = "empty")
    public static void armorStopsBulletsOfItsClass(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Target target = GunTests.target(t, FAR);
        wear(target, "kevlar");
        ItemStack vest = target.getItemBySlot(EquipmentSlot.CHEST);
        GunTests.arm(player, "cs_p04", "ammo_9mm", 12);
        GunTests.shoot(player, GunTests.part(target, 1.1));
        GunTests.lost(t, target, 100, 3.6);
        near(t, Protection.worn(vest), 14.4, "The wear of the vest");
        near(t, Protection.worn(target.getItemBySlot(EquipmentSlot.HEAD)), 0, "The wear of the helmet");
        GunTests.arm(player, "kd_ar14", "ammo_5_56mm", 30);
        GunTests.shoot(player, GunTests.part(target, 1.1));
        GunTests.lost(t, target, 96.4, 26);
        near(t, Protection.worn(vest), 27.4, "The wear of the vest");
        wear(target, "composite");
        near(t, Protection.overall(target).bullets(), 0.8, "What the whole set stops");
        GunTests.shoot(player, GunTests.part(target, 1.1));
        GunTests.lost(t, target, 70.4, 5.2);
        Protection.wear(target.getItemBySlot(EquipmentSlot.CHEST), 9999);
        GunTests.shoot(player, GunTests.part(target, 1.1));
        GunTests.lost(t, target, 65.2, 26);
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void armorHelpsAgainstArrowsButNotFalls(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        wear(player, "scavenger");
        player.hurt(player.damageSources().fall(), 4);
        near(t, player.getHealth(), 80, "Health");
        player.invulnerableTime = 0;
        player.hurt(player.damageSources().mobAttack(GunTests.target(t, FAR)), 4);
        near(t, player.getHealth(), 70, "Health");
        near(t, Protection.worn(player.getItemBySlot(EquipmentSlot.CHEST)), 4.5, "The wear of the jacket");
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void heavyArmorMakesPeopleSlow(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Movement.Ledge ledge = new Movement.Ledge(player.position().add(0, 1.3, 0.62), false);
        double speed = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        int climb = Movement.climbTicks(player, player.position(), ledge);
        wear(player, "scrap");
        player.setSprinting(false);
        Body.tick(player);
        near(t, player.getAttributeValue(Attributes.MOVEMENT_SPEED) / speed, 0.84, "Speed");
        t.assertTrue(Movement.climbTicks(player, player.position(), ledge) > climb * 1.3, "Climbing takes longer");
        near(t, Protection.noise(player), 0.8, "Noise");
        for (EquipmentSlot slot : EquipmentSlot.values()) if (slot.isArmor()) player.setItemSlot(slot, ItemStack.EMPTY);
        Body.tick(player);
        near(t, player.getAttributeValue(Attributes.MOVEMENT_SPEED) / speed, 1, "Speed");
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void kitsMendArmor(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        wear(player, "kevlar");
        ItemStack vest = player.getItemBySlot(EquipmentSlot.CHEST), kit = Arms.REPAIR_KIT.toStack();
        Protection.wear(vest, 200);
        Protection.wear(player.getItemBySlot(EquipmentSlot.HEAD), 10);
        player.setItemInHand(InteractionHand.MAIN_HAND, kit);
        kit.use(player.level(), player, InteractionHand.MAIN_HAND);
        GunTests.pass(player, 121);
        near(t, Protection.worn(vest), 90, "The wear of the vest");
        t.assertTrue(kit.getDamageValue() == 1, "The kit is used");
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void blowsTireAndStagger(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Target target = GunTests.target(t, NEAR);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(GunTests.item("steel_pipe")));
        double now = GunTests.later();
        t.assertTrue(swing(player, GunTests.part(target, 1.1), now), "The pipe swings");
        GunTests.lost(t, target, 100, 26);
        t.assertTrue(target.getDeltaMovement().z > 0.1, "It pushes back");
        near(t, Body.vitals(player).stamina(), Vitals.MAX - 9, "Breath");
        t.assertFalse(swing(player, GunTests.part(target, 1.1), now + 400), "The next blow comes too early");
        wear(target, "scrap");
        swing(player, GunTests.part(target, 1.1), GunTests.later());
        GunTests.lost(t, target, 74, 13);
        // A little to the side still hits. Further away does not.
        swing(player, GunTests.part(target, 1.1).add(0.6, 0, 0), GunTests.later());
        t.assertTrue(target.getHealth() < 61, "Blows are wide");
        float health = target.getHealth();
        target.setPos(target.position().add(0, 0, 2));
        t.runAfterDelay(2, () -> {
            swing(player, GunTests.part(target, 1.1), GunTests.later());
            t.assertTrue(target.getHealth() == health, "Too far away");
            BodyTests.leave(player);
            t.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void wallsStopBlows(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Target target = GunTests.target(t, NEAR);
        t.setBlock(BodyTests.PLACE.south().above(), Blocks.GLASS);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(GunTests.item("scrap_machete")));
        swing(player, GunTests.part(target, 1.5), GunTests.later());
        GunTests.lost(t, target, 100, 0);
        BodyTests.leave(player);
        t.succeed();
    }

    /** Holds the use button on a block. */
    private static void work(GameTestHelper t, ServerPlayer player, String tool, BlockPos at, int ticks) {
        ItemStack stack = new ItemStack(GunTests.item(tool));
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        Vec3 middle = t.absoluteVec(at.getCenter()), way = middle.subtract(player.getEyePosition());
        player.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        player.setXRot((float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
        var hit = (BlockHitResult) player.pick(5, 1, false);
        t.assertTrue(hit.getBlockPos().equals(t.absolutePos(at)), "Looks at " + hit.getBlockPos());
        player.gameMode.useItemOn(player, player.level(), stack, InteractionHand.MAIN_HAND, hit);
        GunTests.pass(player, ticks);
    }

    @GameTest(template = "empty")
    public static void crowbarsOpenIronDoors(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        t.setBlock(NEAR, Blocks.IRON_DOOR.defaultBlockState());
        t.setBlock(NEAR.above(), Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        work(t, player, "crowbar", NEAR.above(), 40);
        t.assertBlockProperty(NEAR, DoorBlock.OPEN, false);
        GunTests.pass(player, 12);
        t.assertBlockProperty(NEAR, DoorBlock.OPEN, true);
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void wrenchesTakeMachinesApart(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        t.setBlock(NEAR, Content.CONCRETE.get());
        player.setShiftKeyDown(true);
        work(t, player, "wrench", NEAR, 25);
        t.assertBlockPresent(Content.CONCRETE.get(), NEAR);
        var battery = BuiltInRegistries.BLOCK.get(Subvoid.id("battery"));
        t.setBlock(NEAR, battery);
        work(t, player, "wrench", NEAR, 25);
        t.assertBlockPresent(Blocks.AIR, NEAR);
        t.assertItemEntityPresent(battery.asItem(), NEAR, 2);
        BodyTests.leave(player);
        t.succeed();
    }
}
