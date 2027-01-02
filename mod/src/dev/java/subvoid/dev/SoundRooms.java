package subvoid.dev;

import com.mojang.logging.LogUtils;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.GunInput;
import subvoid.mod.client.Hearing;
import subvoid.mod.content.Content;

/**
 * Places that sound different, with a single shot, a burst and a suppressed shot in each. To keep what the game plays, point {@code ALSOFT_CONF} at a file with
 * {@code drivers = wave} in {@code [general]} and {@code file = ...} in {@code [wave]}. The log says when each shot was.
 */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class SoundRooms {
    static final String PREFIX = "sound-";
    /** In the last three, someone else shoots outside: over open land, behind a closed wall, and around the corner of an open door. */
    static final List<String> NAMES = List.of("field", "street", "concrete", "steel", "wool", "hall", "far", "walled", "door");
    static final int TIME = 260;
    private static final int SINGLE = 200, BURST = 140, SHOTS = 8, QUIET = 50, APART = 200, NOBODY = 9999;

    private SoundRooms() {}

    private static BlockPos corner(String name) { return new BlockPos(1000 + APART * NAMES.indexOf(name), 200, 1000); }

    static Vec3 ear(String name) { return Vec3.atBottomCenterOf(corner(name)).add(0, 1.62, 0); }

    static void build(ServerLevel level, String name) {
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
        level.getEntitiesOfClass(Mob.class, AABB.ofSize(ear(name), 200, 100, 200)).forEach(Mob::discard);
        BlockPos at = corner(name);
        fill(level, at.offset(-40, -1, -40), at.offset(40, -1, 60), Blocks.GRASS_BLOCK.defaultBlockState());
        BlockState concrete = Content.CONCRETE.get().defaultBlockState();
        switch (name) {
            case "street" -> {
                fill(level, at.offset(-10, 0, -40), at.offset(-10, 15, 60), concrete);
                fill(level, at.offset(10, 0, -40), at.offset(10, 15, 60), concrete);
            }
            case "concrete", "walled", "door" -> box(level, at, 4, 4, concrete);
            case "steel" -> box(level, at, 4, 4, Content.STEEL_PLATE.get().defaultBlockState());
            case "wool" -> box(level, at, 4, 4, Blocks.GRAY_WOOL.defaultBlockState());
            case "hall" -> box(level, at, 16, 12, concrete);
            default -> {}
        }
        if (name.equals("door")) fill(level, at.offset(4, 0, 0), at.offset(4, 2, 1), Blocks.AIR.defaultBlockState());
    }

    /** @param half from the middle to each wall */
    private static void box(ServerLevel level, BlockPos at, int half, int high, BlockState wall) {
        fill(level, at.offset(-half, -1, -half), at.offset(half, high, half), wall);
        fill(level, at.offset(1 - half, 0, 1 - half), at.offset(half - 1, high - 1, half - 1), Blocks.AIR.defaultBlockState());
    }

    private static void fill(ServerLevel level, BlockPos from, BlockPos to, BlockState state) { for (BlockPos pos : BlockPos.betweenClosed(from, to)) level.setBlock(pos, state, Block.UPDATE_CLIENTS); }

    /** Everything else that plays is in the recording too. */
    @SubscribeEvent
    static void onPlay(PlaySoundEvent event) { if (Showcase.SHOTS != null) LogUtils.getLogger().info("HEARD {}", event.getName()); }

    /** @param left ticks until the next place */
    static void run(Minecraft minecraft, ServerPlayer player, String view, int left) {
        String name = view.substring(PREFIX.length());
        if (left == SINGLE) shoot(player, name, "kd_ar14", "ammo_5_56mm", false);
        if (left <= BURST && left > BURST - 2 * SHOTS && left % 2 == 0) shoot(player, name, "br_mg6", "ammo_7_62mm", false);
        if (left == QUIET) shoot(player, name, "kd_ar14", "ammo_5_56mm", true);
    }

    private static void shoot(ServerPlayer player, String name, String gun, String ammo, boolean quiet) {
        boolean other = List.of("far", "walled", "door").contains(name);
        Vec3 from = other ? ear(name).add(name.equals("far") ? new Vec3(0, 0, 50) : new Vec3(2, 0, 14)) : ear(name);
        LogUtils.getLogger().info("SOUND {} {} {}: {}", name, gun, quiet ? "quiet" : "loud", Hearing.echo());
        PacketDistributor.sendToPlayer(player, new GunInput.Shot(other ? NOBODY : player.getId(), new GunInput.Aimed(from, 90, 0, 0), 1, GunTests.item(gun), GunTests.item(ammo), quiet));
    }
}
