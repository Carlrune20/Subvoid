package subvoid.mod.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Mods;
import subvoid.mod.arms.Shooting;
import subvoid.mod.guard.Guard;
import subvoid.sim.arms.Mod;

/** The lines of lasers. They are only on while someone aims, so that a line in the dark is a warning. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class Lasers {
    private static final double REACH = 64, SEEN = 80, WIDTH = 0.006, DOT = 0.025;
    private static final int NEAR = 110, FAR = 45, BRIGHT = 255;

    private Lasers() {}

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || minecraft.level == null) return;
        Vec3 eye = event.getCamera().getPosition();
        float part = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var source = minecraft.renderBuffers().bufferSource();
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity holder) || !holder.isAlive() || holder.distanceToSqr(eye) > SEEN * SEEN) continue;
            Mods mods = Guns.mods(holder.getMainHandItem());
            boolean own = holder == minecraft.player;
            if (!mods.has(Mod.LASER) || !(own ? GunControls.aim() > 0.5 : Shooting.stance(holder).aiming()) || holder instanceof Guard guard && guard.raised(part) > 0) continue;
            boolean firstPerson = own && minecraft.options.getCameraType().isFirstPerson();
            if (firstPerson && GunControls.scoped()) continue;
            Held.Gun held = Held.of(holder);
            Vec3 from = holder.getEyePosition(part), way = holder.getViewVector(part), start = firstPerson ? Shots.muzzle(minecraft) : held == null ? Shots.barrel(from, holder.getViewYRot(part), holder.getViewXRot(part)) : held.laser(), end = end(holder, from, way);
            line(source.getBuffer(RenderType.lightning()), start.subtract(eye), end.subtract(eye), mods.laser());
            if (Shine.collecting()) dot(Shine.into(Shine.BUFFERS).getBuffer(RenderType.lightning()), end.subtract(eye), mods.laser());
        }
        source.endBatch(RenderType.lightning());
    }

    private static Vec3 end(LivingEntity holder, Vec3 from, Vec3 way) {
        Vec3 end = holder.level().clip(new ClipContext(from, from.add(way.scale(REACH)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, holder)).getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(holder.level(), holder, from, end, new AABB(from, end).inflate(1), other -> other instanceof LivingEntity && other.isPickable(), 0);
        return hit == null ? end.subtract(way.scale(0.02)) : hit.getLocation();
    }

    private static void line(VertexConsumer buffer, Vec3 from, Vec3 to, int color) {
        Shots.ribbon(buffer, from, to, color, WIDTH, NEAR, FAR);
        dot(buffer, to, color);
    }

    /** A short bright line, as wide as it is long. */
    private static void dot(VertexConsumer buffer, Vec3 at, int color) {
        Vec3 up = new Vec3(0, DOT * (1 + at.length() / 14), 0);
        Shots.ribbon(buffer, at.subtract(up), at.add(up), color, DOT, BRIGHT, BRIGHT);
    }
}
