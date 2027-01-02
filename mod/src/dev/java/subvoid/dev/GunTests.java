package subvoid.dev;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.GunInput.Aimed;
import subvoid.mod.arms.Fitting;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Loaded;
import subvoid.mod.arms.Shooting;
import subvoid.mod.arms.Target;
import subvoid.mod.body.Body;
import subvoid.mod.content.Arms;
import subvoid.mod.content.Content;
import subvoid.mod.content.PowerCell;
import subvoid.mod.content.PowerCellItem;
import subvoid.sim.arms.Mod;

/** Shooting, loading and what stops bullets. Shots are fired the way a client would ask for them. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class GunTests {
    private static final BlockPos FAR = BodyTests.PLACE.south(4);
    private static final float NO_SPREAD = 0;
    /** Enough time for any gun to be ready again. */
    private static final double LATER = 5000;

    private static double now;

    private GunTests() {}

    static Item item(String name) { return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(Subvoid.id(name)); }

    /** Puts a gun with rounds in someone's hand. */
    static ItemStack arm(ServerPlayer player, String gun, String ammo, int rounds) {
        ItemStack stack = new ItemStack(item(gun));
        Guns.load(stack, new Loaded(rounds, item(ammo), 0));
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return stack;
    }

    static Target target(GameTestHelper t, BlockPos at) {
        Target target = t.spawn(Guns.TARGET.get(), at);
        target.home(target.position(), false);
        target.setNoAi(true);
        return target;
    }

    /** A time when any weapon is ready again. */
    static double later() { return now += LATER; }

    /** Shoots from the eyes at a point, long after the shot before. */
    static boolean shoot(ServerPlayer player, Vec3 at) { return shoot(player, at, now += LATER, player.level().getGameTime()); }

    private static boolean shoot(ServerPlayer player, Vec3 at, double when, double seen) {
        Vec3 eyes = player.getEyePosition(), way = at.subtract(eyes);
        float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z)), pitch = (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()));
        return Shooting.shoot(player, new Aimed(eyes, yaw, pitch, NO_SPREAD), seen, when);
    }

    static Vec3 part(LivingEntity target, double height) { return target.position().add(0, height, 0); }

    static void lost(GameTestHelper t, LivingEntity target, double before, double expected) {
        double lost = before - target.getHealth();
        t.assertTrue(Math.abs(lost - expected) < 0.05, "Lost " + lost + " health, not " + expected);
    }

    @GameTest(template = "empty")
    public static void headsTakeDoubleAndLegsLess(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Target target = target(t, FAR);
        ItemStack gun = arm(player, "cs_p04", "ammo_9mm", 12);
        t.assertTrue(shoot(player, part(target, 1.1)), "The gun shoots");
        lost(t, target, 100, 18);
        shoot(player, part(target, 1.65));
        lost(t, target, 82, 36);
        shoot(player, part(target, 0.3));
        lost(t, target, 46, 12.6);
        t.assertTrue(Guns.loaded(gun).rounds() == 9 && Guns.loaded(gun).shots() == 3, "Three rounds are gone");
        shoot(player, part(target, 2.3));
        lost(t, target, 33.4, 0);
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void bulletsHurtPeopleOnceAndMonstersLess(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t), other = BodyTests.player(t);
        player.server.setPvpAllowed(true);
        other.moveTo(t.absoluteVec(FAR.getBottomCenter()));
        other.setYBodyRot(180);
        arm(player, "kd_ar14", "ammo_5_56mm", 30);
        t.runAfterDelay(2, () -> bulletsHurt(t, player, other));
    }

    private static void bulletsHurt(GameTestHelper t, ServerPlayer player, ServerPlayer other) {
        shoot(player, part(other, 1.1));
        lost(t, other, 100, 26);
        // No pause after a hit.
        shoot(player, part(other, 1.1));
        lost(t, other, 100, 52);
        t.assertTrue(Body.vitals(other).bleeding() > 0, "Bullets cause bleeding");
        BodyTests.leave(other);
        LivingEntity skeleton = t.spawnWithNoFreeWill(EntityType.SKELETON, FAR);
        skeleton.setYBodyRot(180);
        shoot(player, part(skeleton, 1.1));
        lost(t, skeleton, 20, 26 / 5.0);
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void wallsStopWhatIsTooWeak(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Target target = target(t, FAR);
        BlockPos wall = BodyTests.PLACE.south(2).above();
        try (Lane lane = new Lane(t, player, target, wall)) {
            lane.through("cs_p04", "ammo_9mm", Blocks.OAK_PLANKS, false);
            lane.through("kd_ar14", "ammo_5_56mm", Blocks.OAK_TRAPDOOR, true);
            lane.through("cs_p04", "ammo_9mm", Blocks.GLASS_PANE, true);
            lane.through("kd_ar14", "ammo_5_56mm", Content.CONCRETE.get(), false);
            lane.through("kd_ar14", "ammo_5_56mm_ap", Content.CONCRETE.get(), false);
            lane.through("kd_dm11", "ammo_7_62mm_ap", Content.CONCRETE.get(), true);
            lane.through("kd_dm11", "ammo_7_62mm", Content.STEEL_PLATE.get(), false);
            lane.through("ux_rg9", "lithium_cell", Content.CONCRETE.get(), true);
            lane.through("ux_rg9", "lithium_cell", Blocks.OBSIDIAN, false);
        }
        BodyTests.leave(player);
        t.succeed();
    }

    /** One cell has enough for a whole magazine, and stays when it is empty. */
    @GameTest(template = "empty")
    public static void railgunsLoadFromCells(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        ItemStack gun = arm(player, "ux_rg9", "lithium_cell", 2), cell = PowerCellItem.full(item("lithium_cell"));
        player.getInventory().setItem(10, new ItemStack(item("lithium_cell")));
        t.assertTrue(Guns.supply(player, Guns.gun(gun)).isEmpty(), "An empty cell counts as ammo");
        player.getInventory().setItem(11, cell);
        Shooting.reload(player, false);
        pass(player, 71);
        t.assertTrue(Guns.loaded(gun).rounds() == 8, "It has " + Guns.loaded(gun).rounds() + " rounds");
        t.assertTrue(player.getInventory().getItem(11) == cell && PowerCell.shots(cell) == 2, "The cell has " + PowerCell.shots(cell) + " shots left");
        BodyTests.leave(player);
        t.succeed();
    }

    private record Lane(GameTestHelper t, ServerPlayer player, Target target, BlockPos wall) implements AutoCloseable {
        void through(String gun, String ammo, Block block, boolean expected) {
            target.setHealth(target.getMaxHealth());
            t.setBlock(wall, block);
            arm(player, gun, ammo, 1);
            shoot(player, part(target, 1.62));
            double lost = target.getMaxHealth() - target.getHealth();
            t.assertTrue(lost > 0 == expected, gun + " with " + ammo + " took " + lost + " through " + block);
        }

        @Override public void close() { t.setBlock(wall, Blocks.AIR); }
    }

    @GameTest(template = "empty")
    public static void shotsHitWhatTheShooterSaw(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Target target = target(t, FAR);
        Vec3 before = target.position();
        arm(player, "kd_dm11", "ammo_7_62mm", 10);
        t.runAfterDelay(4, () -> {
            long seen = t.getLevel().getGameTime();
            target.setPos(before.add(2, 0, 0));
            t.runAfterDelay(4, () -> {
                double time = t.getLevel().getGameTime();
                shoot(player, part(target, 1.1).subtract(2, 0, 0), now += LATER, time);
                lost(t, target, 100, 0);
                shoot(player, part(target, 1.1).subtract(2, 0, 0), now += LATER, seen);
                lost(t, target, 100, 48);
                // Nobody gets to pick a time long ago.
                shoot(player, part(target, 1.1).subtract(2, 0, 0), now += LATER, seen - 1000);
                lost(t, target, 100, 96);
                BodyTests.leave(player);
                t.succeed();
            });
        });
    }

    @GameTest(template = "empty")
    public static void nobodyShootsTooFastOrFromElsewhere(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Target target = target(t, FAR);
        ItemStack gun = arm(player, "kd_sr40", "ammo_7_62mm", 5);
        now += LATER;
        t.assertTrue(shoot(player, part(target, 0.3), now, 0), "The first shot counts");
        t.assertFalse(shoot(player, part(target, 0.3), now + 500, 0), "The second comes too early");
        t.assertTrue(shoot(player, part(target, 0.3), now + 1300, 0), "The third is in time");
        t.assertTrue(Guns.loaded(gun).rounds() == 3, "Only two rounds are gone");
        now += LATER;
        float health = target.getHealth();
        // Claims to stand right in front of the target, but then shoots from its own place, over it.
        Shooting.shoot(player, new Aimed(part(target, 1).subtract(0, 0, 1), 0, -60, 0), 0, now += LATER);
        t.assertTrue(target.getHealth() == health, "The shot starts where the player is");
        BodyTests.leave(player);
        t.succeed();
    }

    /** Lets time pass for someone's hands. */
    static void pass(ServerPlayer player, int ticks) { for (int i = 0; i < ticks; i++) player.doTick(); }

    private static int count(ServerPlayer player, String item) { return player.getInventory().countItem(item(item)); }

    @GameTest(template = "empty")
    public static void loadingTakesTimeAndRounds(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        ItemStack gun = arm(player, "kd_ar14", "ammo_5_56mm", 5);
        player.getInventory().add(new ItemStack(item("ammo_5_56mm"), 40));
        player.getInventory().add(new ItemStack(item("ammo_5_56mm_ap"), 10));
        Shooting.reload(player, false);
        pass(player, 45);
        t.assertTrue(Guns.loaded(gun).rounds() == 5 && Shooting.stance(player).reloading(), "Not done yet");
        t.assertFalse(shoot(player, part(player, 1)), "No shooting while loading");
        pass(player, 1);
        t.assertTrue(Guns.loaded(gun).rounds() == 30 && count(player, "ammo_5_56mm") == 15 && !Shooting.stance(player).reloading(), "The magazine is full");
        Shooting.reload(player, true);
        pass(player, 46);
        t.assertTrue(Guns.loaded(gun).rounds() == 10 && Guns.loaded(gun).ammo() == item("ammo_5_56mm_ap"), "The other rounds are in now");
        t.assertTrue(count(player, "ammo_5_56mm") == 45 && count(player, "ammo_5_56mm_ap") == 0, "The old ones came back");
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void shellsGoInOneByOne(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        Target target = target(t, FAR);
        ItemStack gun = arm(player, "br_sg12", "ammo_buckshot", 0);
        player.getInventory().add(new ItemStack(item("ammo_buckshot"), 5));
        Shooting.reload(player, false);
        pass(player, 12 * 3);
        t.assertTrue(Guns.loaded(gun).rounds() == 3, "Three shells are in");
        t.assertTrue(shoot(player, part(target, 1.1)), "The shot interrupts loading");
        t.assertTrue(target.getHealth() < 60, "Most pellets hit, and each counts: " + target.getHealth());
        pass(player, 30);
        t.assertTrue(Guns.loaded(gun).rounds() == 2 && count(player, "ammo_buckshot") == 2, "Loading stopped");
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void lyingPeopleAreHitWhereTheyLie(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        ServerPlayer other = BodyTests.player(t);
        player.server.setPvpAllowed(true);
        other.moveTo(t.absoluteVec(FAR.getBottomCenter()));
        other.setYBodyRot(0);
        other.setForcedPose(Pose.SWIMMING);
        other.setPose(Pose.SWIMMING);
        arm(player, "cs_p04", "ammo_9mm", 12);
        t.runAfterDelay(2, () -> {
            shoot(player, part(other, 1.1));
            lost(t, other, 100, 0);
            // The legs are behind the box that the game uses for someone who lies.
            shoot(player, part(other, 0.3).subtract(0, 0, 0.8));
            lost(t, other, 100, 12.6);
            BodyTests.leave(other);
            BodyTests.leave(player);
            t.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void partsGoOnGunsAndComeBack(GameTestHelper t) {
        ServerPlayer player = BodyTests.player(t);
        ItemStack gun = arm(player, "cs_cr3", "ammo_5_56mm", 5);
        t.assertFalse(Fitting.change(player, Mod.SIGHT, true), "Nobody can fit what they do not have");
        for (Mod mod : List.of(Mod.SIGHT, Mod.SCOPE, Mod.SUPPRESSOR, Mod.FLASHLIGHT)) player.getInventory().add(Arms.PARTS.get(mod).toStack());
        t.assertTrue(Fitting.change(player, Mod.SIGHT, true) && count(player, "mod_sight") == 0, "The sight is on");
        t.assertTrue(Fitting.change(player, Mod.SCOPE, true) && count(player, "mod_sight") == 1, "The scope takes its place");
        t.assertTrue(Guns.mods(gun).has(Mod.SCOPE) && !Guns.mods(gun).has(Mod.SIGHT) && Guns.gun(gun).aim().zoom() == 3, "Only the scope counts");
        t.assertTrue(Fitting.change(player, Mod.SCOPE, false) && count(player, "mod_scope") == 1 && Guns.mods(gun).fitted().isEmpty(), "It came back");
        t.assertTrue(Guns.loaded(gun).rounds() == 5, "The rounds are still there");
        Fitting.change(player, Mod.FLASHLIGHT, true);
        t.assertFalse(Guns.lit(player, Mod.FLASHLIGHT), "It starts dark");
        Fitting.light(player, Mod.FLASHLIGHT, true);
        Fitting.light(player, Mod.LASER, true);
        t.assertTrue(Guns.lit(player, Mod.FLASHLIGHT) && !Guns.lit(player, Mod.LASER), "Only what is there can be lit");
        arm(player, "br_r50", "ammo_9mm", 5);
        t.assertFalse(Fitting.change(player, Mod.SUPPRESSOR, true), "A suppressor does not fit a revolver");
        t.assertTrue(count(player, "mod_suppressor") == 1, "It is not lost");
        BodyTests.leave(player);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void everyGunInThePlanHasNumbers(GameTestHelper t) {
        long ready = Arms.GUNS.stream().filter(gun -> Guns.gun(gun.toStack()) != null).count();
        t.assertTrue(ready == 16, ready + " guns shoot");
        for (var gun : Arms.GUNS) if (Guns.gun(gun.toStack()) instanceof subvoid.sim.arms.Gun numbers) t.assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.stream().anyMatch(ammo -> Guns.ammo(ammo) != null && Guns.ammo(ammo).caliber().equals(numbers.caliber())), "No ammo for " + gun.getId());
        for (var gun : Arms.GUNS) if (Guns.gun(gun.toStack()) instanceof subvoid.sim.arms.Gun numbers) for (String way : List.of("", ".quiet")) {
            String sound = "gun." + numbers.sound() + way;
            t.assertTrue(Guns.sound(sound).getLocation().getPath().equals(sound), "No sound " + sound);
        }
        t.succeed();
    }
}
