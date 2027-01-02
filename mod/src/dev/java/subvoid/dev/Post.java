package subvoid.dev;

import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Mods;
import subvoid.mod.arms.Shooting;
import subvoid.mod.content.Building;
import subvoid.mod.content.Content;
import subvoid.mod.guard.Guard;
import subvoid.mod.guard.Guards;
import subvoid.sim.arms.Mod;

/** Guards for the pictures: in a row, as a squad in a dark hall, behind cover, and in a real fight. */
final class Post {
    private static final List<String> OUTFITS = List.of("rifleman", "breach", "comms", "vanguard");

    private Post() {}

    static void build(ServerLevel level, BlockPos at, String name) {
        boolean dark = name.equals("squad") || name.equals("leader") || name.equals("fight");
        level.getServer().tickRateManager().setFrozen(false);
        level.setDayTime(dark ? 18000 : 6000);
        level.getEntitiesOfClass(Guard.class, new AABB(at).inflate(60)).forEach(Entity::discard);
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-10, -1, -12), at.offset(10, 6, 12))) {
            int x = pos.getX() - at.getX(), y = pos.getY() - at.getY(), z = pos.getZ() - at.getZ();
            boolean shell = y == -1 || dark && (y == 6 || Math.abs(x) == 10 || Math.abs(z) == 12);
            boolean lamp = dark && y == 6 && Math.abs(x) == 5 && z % 6 == 0;
            level.setBlock(pos, (lamp ? Blocks.OCHRE_FROGLIGHT : shell ? y == -1 ? Content.CONCRETE.get() : Content.STEEL_PLATE.get() : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        ServerPlayer player = level.players().getFirst();
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.INVISIBILITY, 1_000_000, 0, false, false));
        player.getInventory().clearContent();
        switch (name) {
            case "squad", "leader" -> {
                for (int i = 0; i < 4; i++) {
                    Guard guard = guard(level, at.offset(i * 2 - 3, 0, -(i % 2) * 2), OUTFITS.get(new int[] {0, 0, 3, 2}[i]), i == 1, 0);
                    fit(guard, i == 2 ? "kd_br7" : "cs_cr3", Set.of(Mod.LASER, i == 2 ? Mod.SCOPE : Mod.SIGHT));
                    Shooting.stance(guard, new Shooting.Stance(true, false));
                }
            }
            case "cover" -> {
                for (int x = -3; x <= 3; x++) if (x != 0) level.setBlock(at.offset(x, 0, -1), Content.CONCRETE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
                Guard down = guard(level, at.offset(-2, 0, 0), "rifleman", false, 180), up = guard(level, at.offset(2, 0, 0), "comms", false, 180);
                down.setPose(Pose.CROUCHING);
                Shooting.stance(up, new Shooting.Stance(true, false));
            }
            // Close to steel doors that are only a fifth of a block thick, as they stand in containers.
            case "thin", "thin-side" -> {
                for (int x = -4; x <= 4; x++) for (int y = 0; y < 3; y++) level.setBlock(at.offset(x, y, 0), Building.CONTAINER_DOOR.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), Block.UPDATE_CLIENTS);
                for (int i = 0; i < 3; i++) {
                    Guard guard = guard(level, at.offset(3 * i - 3, 0, -1), OUTFITS.get(i), false, 0);
                    guard.moveTo(guard.getX(), guard.getY(), at.getZ() + 0.35, 0, 0);
                    if (i == 0) guard.setPose(Pose.CROUCHING);
                    if (i == 2) Shooting.stance(guard, new Shooting.Stance(true, false));
                }
            }
            case "fight" -> {
                for (int x : new int[] {-6, -5, -1, 0, 4, 5, 6}) level.setBlock(at.offset(x, 0, -4), Content.CONCRETE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
                for (int i = 0; i < 4; i++) guard(level, at.offset(i * 3 - 5, 0, -8), OUTFITS.get(i), i == 1, 0).setNoAi(false);
                player.setGameMode(GameType.SURVIVAL);
                player.removeEffect(MobEffects.INVISIBILITY);
                player.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 1_000_000, 4, false, false));
            }
            case "kneel", "kneel-side" -> guard(level, at, "rifleman", false, -20).setPose(Pose.CROUCHING);
            case "fitted" -> {
                player.removeEffect(MobEffects.INVISIBILITY);
                ItemStack gun = new ItemStack(BuiltInRegistries.ITEM.get(Subvoid.id("cs_cr3")));
                Guns.fit(gun, new Mods(Set.of(Mod.LASER, Mod.SIGHT, Mod.FLASHLIGHT), Mods.GREEN));
                player.getInventory().setItem(player.getInventory().selected, gun);
                guard(level, at.offset(0, 0, -3), "vanguard", false, -40);
            }
            default -> { for (int i = 0; i < 5; i++) guard(level, at.offset(2 * i - 4, 0, 0), OUTFITS.get(i % 4), i == 4, 0); }
        }
    }

    private static Guard guard(ServerLevel level, BlockPos at, String outfit, boolean leader, float yaw) {
        Guard guard = Guards.GUARD.get().create(level);
        guard.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0);
        guard.setYBodyRot(yaw);
        guard.setYHeadRot(yaw);
        guard.lead(leader);
        guard.outfit(outfit);
        guard.setNoAi(true);
        level.addFreshEntity(guard);
        return guard;
    }

    private static void fit(Guard guard, String name, Set<Mod> mods) {
        ItemStack gun = new ItemStack(BuiltInRegistries.ITEM.get(Subvoid.id(name)));
        Guns.fit(gun, new Mods(mods, guard.leader() ? Guard.RED : Mods.GREEN));
        guard.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, gun);
    }
}
