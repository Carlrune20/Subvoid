package subvoid.mod.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Bullets;
import subvoid.mod.arms.GunInput;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Past;
import subvoid.sim.arms.Ammo;
import subvoid.sim.arms.Gun;

/** What shots look and sound like: bright lines, flashes, sparks and dust. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class Shots {
    /** Lines move slower than bullets, or nobody would see them. In blocks a second. */
    private static final double SPEED = 320, LENGTH = 7, WIDTH = 0.018, CLOSE = 3;
    private static final double FLASH = 0.045, FLASH_SIZE = 0.13, FLASH_LENGTH = 0.4;
    private static final int BRASS = 0xFFC46A, COIL = 0x6FE8FF, SPARKS = 7, DUST = 8;
    private static final float LOUD = 5;
    private static final double HAND_FOV = 70, LAST_STEP = 0.02;

    private record Line(List<Vec3> points, double start, int color) {}

    /** @param shooter null if it is the player's own, which stays at the end of the barrel */
    private record Flash(Vec3 at, Vec3 way, double start, int color, boolean own, float turn) {}

    private static final List<Line> LINES = new ArrayList<>();
    private static final List<Flash> FLASHES = new ArrayList<>();
    /** How much of the world the player sees now, in degrees. */
    private static double fov = HAND_FOV;

    private Shots() {}

    private static double now() { return Util.getNanos() / 1e9; }

    /** Shows a shot, of the player or of someone else. */
    static void show(GunInput.Shot shot) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        Gun gun = Guns.gun(shot.gun().getDefaultInstance());
        Ammo ammo = Guns.ammo(shot.ammo());
        if (level == null || minecraft.player == null || gun == null || ammo == null) return;
        Entity shooter = level.getEntity(shot.shooter());
        boolean own = shooter == minecraft.player;
        GunInput.Aimed aimed = shot.aimed();
        Vec3 ahead = Vec3.directionFromRotation(aimed.pitch(), aimed.yaw());
        Vec3 muzzle = own && minecraft.options.getCameraType().isFirstPerson() ? muzzle(minecraft) : aimed.from().add(ahead.scale(1.1)).add(Vec3.directionFromRotation(0, aimed.yaw() + 90).scale(0.3)).subtract(0, 0.2, 0);
        int color = gun.sound().equals("coil") ? COIL : BRASS;
        play(level, muzzle, Guns.sound("gun." + gun.sound()), LOUD, own);
        FLASHES.add(new Flash(muzzle, ahead, now(), color, own, level.random.nextFloat() * 90));
        for (Vec3 direction : Bullets.directions(aimed.yaw(), aimed.pitch(), shot.number(), aimed.spread(), ammo.pellets(), ammo.scatter())) {
            Bullets.Path path = Bullets.fly(level, shooter == null ? minecraft.player : shooter, gun, ammo.power(gun), aimed.from(), direction, Past.Moment::of);
            List<Vec3> points = new ArrayList<>(path.points());
            points.set(0, muzzle);
            LINES.add(new Line(points, now(), color));
            boolean loud = true;
            for (Bullets.Struck struck : path.struck()) {
                if (struck.block() == null) continue;
                strike(level, struck, loud && (ammo.pellets() == 1 || level.random.nextInt(3) == 0));
                loud = false;
            }
            if (!own) passing(level, minecraft.gameRenderer.getMainCamera().getPosition(), path);
        }
    }

    private static void play(ClientLevel level, Vec3 at, SoundEvent sound, float volume, boolean own) {
        level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, 0.96f + level.random.nextFloat() * 0.08f, !own);
    }

    private static void strike(ClientLevel level, Bullets.Struck struck, boolean loud) {
        Vec3 out = Vec3.atLowerCornerOf(struck.face().getNormal()), at = struck.at().add(out.scale(LAST_STEP));
        for (int i = 0; i < DUST; i++) level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, struck.block()), at.x, at.y, at.z, scatter(level, out.x), scatter(level, out.y), scatter(level, out.z));
        if (struck.metal()) for (int i = 0; i < SPARKS; i++) {
            Particle spark = Minecraft.getInstance().particleEngine.createParticle(ParticleTypes.CRIT, at.x, at.y, at.z, scatter(level, out.x), scatter(level, out.y) + 0.1, scatter(level, out.z));
            if (spark != null) spark.setColor(1, 0.8f, 0.4f);
        } else level.addParticle(ParticleTypes.SMOKE, at.x, at.y, at.z, out.x * 0.03, out.y * 0.03 + 0.02, out.z * 0.03);
        if (loud) play(level, at, Guns.sound(struck.metal() ? "impact.metal" : Bullets.tier(struck.block()) >= 3 ? "impact.concrete" : "impact.soft"), 1, false);
    }

    private static double scatter(ClientLevel level, double out) { return out * 0.25 + (level.random.nextDouble() - 0.5) * 0.3; }

    /** Bullets that come close can be heard. */
    private static void passing(ClientLevel level, Vec3 ear, Bullets.Path path) {
        for (int i = 1; i < path.points().size(); i++) {
            Vec3 from = path.points().get(i - 1), way = path.points().get(i).subtract(from);
            double part = ear.subtract(from).dot(way) / way.lengthSqr();
            if (part <= 0 || part >= 1 || i == 1 && part * way.length() < CLOSE) continue;
            Vec3 at = from.add(way.scale(part));
            if (at.distanceTo(ear) > CLOSE) continue;
            play(level, at, Guns.sound("bullet.flyby"), 1, true);
            return;
        }
    }

    /** The end of the barrel in the world. Hands are drawn with their own field of view, so it has to be moved to where it looks to be. */
    private static Vec3 muzzle(Minecraft minecraft) {
        var camera = minecraft.gameRenderer.getMainCamera();
        double wide = Math.tan(Math.toRadians(fov) / 2) / Math.tan(Math.toRadians(HAND_FOV) / 2);
        Quaternionf view = camera.rotation();
        Vector3f seen = GunView.muzzle().toVector3f().rotate(new Quaternionf(view).conjugate()).mul((float) wide, (float) wide, 1);
        return camera.getPosition().add(new Vec3(seen.rotate(view)));
    }

    @SubscribeEvent
    static void onFov(ViewportEvent.ComputeFov event) { if (event.usedConfiguredFov()) fov = event.getFOV(); }

    @SubscribeEvent
    static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || LINES.isEmpty() && FLASHES.isEmpty()) return;
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 eye = event.getCamera().getPosition();
        double now = now();
        var source = minecraft.renderBuffers().bufferSource();
        VertexConsumer buffer = source.getBuffer(RenderType.lightning());
        LINES.removeIf(line -> !draw(buffer, line, (now - line.start) * SPEED, eye));
        FLASHES.removeIf(flash -> now - flash.start > FLASH);
        for (Flash flash : FLASHES) draw(buffer, flash, (flash.own && minecraft.options.getCameraType().isFirstPerson() ? muzzle(minecraft) : flash.at).subtract(eye), new Vec3(event.getCamera().getLeftVector()), new Vec3(event.getCamera().getUpVector()));
        source.endBatch(RenderType.lightning());
    }

    /** Draws the part of a line that has been reached. Returns whether there is more to come. */
    private static boolean draw(VertexConsumer buffer, Line line, double reached, Vec3 eye) {
        double done = 0;
        for (int i = 1; i < line.points.size(); i++) {
            Vec3 from = line.points.get(i - 1), way = line.points.get(i).subtract(from);
            double length = way.length(), a = Math.max(0, reached - LENGTH - done), b = Math.min(length, reached - done);
            if (length > 0 && a < b) ribbon(buffer, from.add(way.scale(a / length)).subtract(eye), from.add(way.scale(b / length)).subtract(eye), line.color, brightness(a + done, reached), brightness(b + done, reached));
            done += length;
        }
        return reached - LENGTH < done;
    }

    private static int brightness(double at, double reached) { return (int) (220 * Math.clamp(1 - (reached - at) / LENGTH, 0, 1)); }

    /** A flat strip that faces the eye. It gets wider far away, so that it stays visible. */
    private static void ribbon(VertexConsumer buffer, Vec3 a, Vec3 b, int color, int start, int end) {
        Vec3 side = b.subtract(a).cross(a.add(b)).normalize();
        Vec3 atA = side.scale(WIDTH * (1 + a.length() / 14)), atB = side.scale(WIDTH * (1 + b.length() / 14));
        quad(buffer, a.subtract(atA), a.add(atA), b.add(atB), b.subtract(atB), color, start, end);
    }

    /** A star that faces the eye, and a tongue ahead of the barrel. */
    private static void draw(VertexConsumer buffer, Flash flash, Vec3 at, Vec3 left, Vec3 up) {
        for (int i = 0; i < 3; i++) {
            double angle = Math.toRadians(flash.turn + 60 * i), size = FLASH_SIZE * (i == 0 ? 1.5 : 1);
            Vec3 out = left.scale(Math.cos(angle)).add(up.scale(Math.sin(angle))), across = left.scale(-Math.sin(angle)).add(up.scale(Math.cos(angle))).scale(size * 0.22);
            quad(buffer, at.subtract(across), at.add(across), at.add(out.scale(size)), at.add(out.scale(size)), flash.color, 230, 0);
            quad(buffer, at.subtract(across), at.add(across), at.subtract(out.scale(size)), at.subtract(out.scale(size)), flash.color, 230, 0);
        }
        ribbon(buffer, at, at.add(flash.way.scale(FLASH_LENGTH)), flash.color, 255, 0);
    }

    /** Both sides are drawn, because the game leaves out what faces away. */
    private static void quad(VertexConsumer buffer, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, int near, int far) {
        Vec3[] corners = {a, b, c, d, d, c, b, a};
        int[] bright = {near, near, far, far, far, far, near, near};
        for (int i = 0; i < corners.length; i++) buffer.addVertex((float) corners[i].x, (float) corners[i].y, (float) corners[i].z).setColor(color >> 16 & 255, color >> 8 & 255, color & 255, bright[i]);
    }
}
