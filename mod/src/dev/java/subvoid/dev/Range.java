package subvoid.dev;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Fitting;
import subvoid.mod.arms.GunInput;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Loaded;
import subvoid.mod.arms.Shooting;
import subvoid.mod.arms.Target;
import subvoid.mod.content.Arms;
import subvoid.mod.content.Content;
import subvoid.mod.guard.Guard;
import subvoid.mod.guard.Guards;
import subvoid.sim.arms.Mod;

/** A shooting range for a real player on a real client, who holds the mouse buttons and follows the target. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class Range {
    private static final Logger LOG = LogUtils.getLogger();
    static final int TICKS = 160;
    private static final double CHEST = 1.1;

    /** Where the client showed the target, and what its clock said. */
    private record Seen(double time, Vec3 at) {}

    private static final List<Seen> SEEN = new ArrayList<>();
    private static boolean following;
    private static Mob shooter;
    private static double sum;
    private static BlockPos lever = BlockPos.ZERO;
    private static boolean on;
    private static int turns;
    /** Real buttons are pressed between ticks. */
    private static Boolean press;
    private static int measured;
    /** Blows that were swung here, those with the target well in reach, and those that hit. */
    private static int blows, near, hits, swung;
    private static float before;
    private static final double[] OFF = new double[13];

    private Range() {}

    private static String gun(String name) { return name.startsWith("aim-") || name.startsWith("hip-") ? name.substring(4) : name.equals("walking") ? "kd_dm11" : name.equals("empty") ? "cs_p04" : name.equals("melee") ? "scrap_machete" : name.equals("scrap") ? "steel_pipe" : name.equals("side") ? "br_mg6" : name.equals("loading") ? "vx_sm2" : "kd_ar14"; }

    /** A dark room with walls of everything, for what can be fitted to guns: lights, sights and the holes that bullets leave. */
    private static void room(ServerLevel level, BlockPos at, String name) {
        level.getServer().tickRateManager().setFrozen(false);
        level.setDayTime(18000);
        level.getEntitiesOfClass(Target.class, new AABB(at).inflate(40)).forEach(Entity::discard);
        level.getEntitiesOfClass(Guard.class, new AABB(at).inflate(40)).forEach(Entity::discard);
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-3, -1, -1), at.offset(12, 5, 20))) {
            int x = pos.getX() - at.getX(), y = pos.getY() - at.getY(), z = pos.getZ() - at.getZ();
            boolean edge = x == -3 || x == 12 || y == -1 || y == 5 || z == -1 || z == 20;
            Block block = edge ? y == -1 ? Content.STEEL_PLATE.get() : Content.CONCRETE.get() : Blocks.AIR;
            if (z == 9 && y < 3 && !edge && x % 3 != 1) block = x < 1 ? Content.STEEL_PLATE.get() : x < 4 ? Content.CONCRETE.get() : x < 7 ? Blocks.OAK_PLANKS : x < 10 ? Blocks.DIRT : Blocks.GLASS;
            if (name.endsWith("lit") && y == 4 && z == 5 && (x == 1 || x == 7)) block = Blocks.LIGHT;
            level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        Target target = Guns.TARGET.get().create(level);
        target.moveTo(at.getX() + 4.5, at.getY(), at.getZ() + 8.5, 180, 0);
        target.home(target.position(), false);
        level.addFreshEntity(target);
        ServerPlayer player = level.players().getFirst();
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(Subvoid.id(name.contains("pistol") ? "cs_p04" : name.contains("own") ? "kd_ar14" : "cs_cr3")));
        for (Mod mod : Mod.values()) if (Guns.fits(stack, mod) && mod != Mod.SCOPE && !name.contains("bare") && !(name.contains("shot") && mod == Mod.SUPPRESSOR)) Guns.fit(stack, Fitting.changed(Guns.mods(stack), mod));
        Guns.light(stack, Mod.FLASHLIGHT, name.contains("torch"));
        Guns.light(stack, Mod.LASER, name.contains("laser"));
        Guns.load(stack, new Loaded(Guns.gun(stack).magazine(), BuiltInRegistries.ITEM.get(Subvoid.id(name.contains("pistol") ? "ammo_9mm" : "ammo_5_56mm")), 0));
        player.removeEffect(MobEffects.INVISIBILITY);
        player.removeEffect(MobEffects.NIGHT_VISION);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, stack);
        for (var part : Arms.PARTS.values()) if (part.get().mod != Mod.SCOPE) player.getInventory().add(part.toStack());
        if (!name.contains("guard")) return;
        target.discard();
        Mob person = Guards.GUARD.get().create(level);
        // Towards the wall on the left of the player
        float turned = 290;
        person.setNoAi(true);
        person.setPersistenceRequired();
        ItemStack other = stack.copy();
        Guns.light(other, Mod.FLASHLIGHT, true);
        person.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, other);
        person.moveTo(at.getX() + 2.5, at.getY(), at.getZ() + 7.5, turned, 0);
        person.setYHeadRot(turned);
        person.setYBodyRot(turned);
        level.addFreshEntity(person);
        shooter = person;
    }

    static void build(ServerLevel level, BlockPos at, String name) {
        if (name.startsWith("fit-")) {
            room(level, at, name);
            return;
        }
        level.getServer().tickRateManager().setFrozen(false);
        level.setDayTime(6000);
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-3, -1, -1), at.offset(12, -1, 20))) level.setBlock(pos, Content.CONCRETE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-3, 0, 19), at.offset(12, 4, 19))) level.setBlock(pos, (pos.getX() - at.getX() < 5 ? Content.STEEL_PLATE : Content.CONCRETE).get().defaultBlockState(), Block.UPDATE_CLIENTS);
        lever = at.offset(4, 1, 4);
        level.setBlock(lever.south(), (name.equals("lever") ? Content.CONCRETE.get() : Blocks.AIR).defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(lever, name.equals("lever") ? Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH) : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.getEntitiesOfClass(Target.class, new AABB(at).inflate(40)).forEach(Entity::discard);
        Target target = Guns.TARGET.get().create(level);
        Vec3 home = at.getBottomCenter().add(4, 0, name.equals("walking") || name.equals("spray") ? 16 : 11);
        target.moveTo(home.x, home.y, home.z, 180, 0);
        target.setYBodyRot(180);
        target.home(home, name.equals("walking") || name.equals("spray"));
        level.addFreshEntity(target);
        if (name.equals("melee")) target.moveTo(at.getX() + 4.5, home.y, at.getZ() + 3.6, 180, 0);
        if (name.equals("melee")) target.home(target.position(), true);
        ServerPlayer player = level.players().getFirst();
        if (name.equals("armored") || name.equals("scrap")) dress(target, name.equals("scrap") ? "scrap" : "composite");
        if (name.equals("scrap")) target.moveTo(at.getX() + 4.5, home.y, at.getZ() + 3.9, 180, 0);
        if (name.equals("scrap")) target.home(target.position(), false);
        player.removeEffect(MobEffects.INVISIBILITY);
        player.getInventory().clearContent();
        if (name.equals("armored") || name.equals("scrap")) {
            dress(player, name.equals("scrap") ? "scrap" : "kevlar");
        }
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(Subvoid.id(gun(name))));
        var numbers = Guns.gun(stack);
        player.getInventory().setItem(0, stack);
        if (numbers == null) return;
        var ammo = BuiltInRegistries.ITEM.stream().filter(item -> Guns.ammo(item) != null && Guns.ammo(item).caliber().equals(numbers.caliber())).findFirst().orElseThrow();
        Guns.load(stack, new Loaded(name.equals("empty") ? 2 : name.equals("loading") ? 4 : numbers.magazine(), ammo, 0));
        player.getInventory().setItem(0, stack);
        player.getInventory().setItem(3, new ItemStack(ammo, 64));
        player.getInventory().setItem(4, new ItemStack(ammo, 30));
    }

    private static void dress(LivingEntity wearer, String set) { for (var piece : Arms.ARMOR) if (piece.get().set.equals(set)) wearer.setItemSlot(piece.get().getEquipmentSlot(), piece.toStack()); }

    /** Keeps the mouse on the target, wherever it is on the screen, and notes where that was. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onFrame(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (press != null) {
            if (press && !mc.options.keyUse.isDown()) KeyMapping.click(mc.options.keyUse.getKey());
            mc.options.keyUse.setDown(press);
            press = null;
        }
        if (!following || mc.player == null || mc.level == null) return;
        float part = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        for (Entity entity : mc.level.entitiesForRendering())
            if (entity instanceof Target target) {
                Vec3 at = target.getPosition(part), way = at.add(0, CHEST, 0).subtract(mc.player.getEyePosition(part));
                mc.player.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
                mc.player.setXRot((float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
                synchronized (SEEN) { SEEN.add(new Seen(mc.level.getGameTime() + part, at)); }
            }
    }

    static void run(Minecraft mc, ServerPlayer player, String name, int left) {
        mc.player.getInventory().selected = 0;
        mc.options.hideGui = false;
        boolean test = name.equals("walking") || name.equals("spray") || name.equals("empty") || name.equals("lever") || name.equals("melee");
        if (left == (test ? TICKS : 50) - 5) mc.getSingleplayerServer().execute(() -> {
            player.setGameMode(GameType.SURVIVAL);
            player.setHealth(player.getMaxHealth());
        });
        if (name.startsWith("fit-")) {
            mc.options.gamma().set(0.5);
            mc.options.keyUse.setDown(name.contains("aim") && left < 30);
            mc.options.keyAttack.setDown(false);
            if (name.contains("holes")) {
                // From the steel on the left to the glass on the right
                mc.player.setYRot(38 - (50 - left) * 1.9f);
                mc.options.keyAttack.setDown(left < 46 && left > 8);
                if (left < 8) mc.player.setYRot(0);
            }
            if (name.equals("fit-shot")) mc.options.keyAttack.setDown(left < 16);
            if (name.contains("other") && left < 12 && shooter != null) mc.getSingleplayerServer().execute(() -> Shooting.shoot(shooter, new GunInput.Aimed(shooter.getEyePosition(), 250, 0, 0), body -> true));
            if (name.contains("screen") && left == 20) KeyMapping.click(InputConstants.getKey("key.keyboard.b"));
            return;
        }
        if (!test) {
            mc.options.keyUse.setDown(name.startsWith("aim-") && left < 30);
            if (name.equals("steel")) mc.player.setYRot(12);
            if (name.equals("loading") && left == 12) KeyMapping.click(InputConstants.getKey("key.keyboard.r"));
            mc.options.keyAttack.setDown((name.equals("hip") || name.equals("armored") || name.equals("scrap") || name.equals("steel") || name.equals("side")) && left < 6 || name.startsWith("hip-") && left < 2);
            return;
        }
        if (name.equals("lever")) {
            // Holds the button to aim down in front of a lever. Only one click may reach it.
            if (left == TICKS - 21) turns = 0;
            press = left < TICKS - 40 && left > 60;
            boolean now = player.level().getBlockState(lever).getOptionalValue(BlockStateProperties.POWERED).orElse(false);
            if (now != on) turns++;
            on = now;
            if (left == 2) LOG.info("RANGE lever: turned {} times", turns);
            return;
        }
        boolean go = left < TICKS - 40 && left > 40;
        following = left < TICKS - 30 && left > 20 && !name.equals("empty");
        // Clicks again and again, except with a gun that goes on by itself.
        mc.options.keyAttack.setDown(go && (name.equals("spray") || name.equals("melee") || left % 4 < 2));
        mc.options.keyUse.setDown(left < TICKS - 30 && left > 40 && !name.equals("empty") && !name.equals("melee"));
        Target target = player.serverLevel().getEntitiesOfClass(Target.class, player.getBoundingBox().inflate(40)).stream().findFirst().orElse(null);
        if (left == TICKS - 41) {
            sum = measured = blows = near = hits = 0;
            Arrays.fill(OFF, 0);
        }
        if (target != null && go) {
            if (mc.player.swinging && mc.player.swingTime <= swung) {
                blows++;
                for (Entity shown : mc.level.entitiesForRendering()) if (shown instanceof Target && shown.getBoundingBox().distanceToSqr(mc.player.getEyePosition()) < 2.6 * 2.6) near++;
            }
            swung = mc.player.swinging ? mc.player.swingTime : 99;
            if (target.getHealth() < before) hits++;
            before = target.getHealth();
        }
        if (target != null && go && target.getHealth() < 60 && !name.equals("empty")) {
            sum += target.getMaxHealth() - target.getHealth();
            mc.getSingleplayerServer().execute(() -> target.setHealth(target.getMaxHealth()));
        }
        if (following && target != null) mc.getSingleplayerServer().execute(() -> compare(target));
        if (left == 2) {
            Loaded here = Guns.loaded(mc.player.getMainHandItem()), there = Guns.loaded(player.getMainHandItem());
            double lost = sum + (target == null ? 0 : target.getMaxHealth() - target.getHealth());
            if (name.equals("melee")) LOG.info("RANGE melee: {} blows, {} well in reach, {} hit", blows, near, hits);
            StringBuilder off = new StringBuilder();
            for (int i = 0; i < OFF.length; i++) off.append(String.format(Locale.ROOT, " %.1f:%.3f", i * 0.5, OFF[i] / Math.max(1, measured)));
            LOG.info("RANGE {}: {} shots, took {} health in all, rounds {} here and {} on the server, spare {}; distance by delay{}", name, there.shots(), lost, here.rounds(), there.rounds(), player.getInventory().countItem(there.ammo()), off);
        }
    }

    /** Finds out which delay fits best between what the client showed and where the target was. */
    private static void compare(Target target) {
        List<Seen> seen;
        synchronized (SEEN) {
            seen = List.copyOf(SEEN);
            SEEN.clear();
        }
        double now = target.level().getGameTime();
        for (Seen s : seen) {
            if (s.time - 6 < now - 11) continue;
            measured++;
            for (int i = 0; i < OFF.length; i++) OFF[i] += Shooting.then(target, s.time - i * 0.5).at().distanceTo(s.at);
        }
    }
}
