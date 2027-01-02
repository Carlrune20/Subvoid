package subvoid.mod.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;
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
    /** How long a flash stays, how much of that it stays whole, and how much smaller it looks with the sights up. */
    private static final double FLASH = 0.05, WHOLE = 0.6, AIMED = 0.55;
    /** Moving the player's own flash closer and making it smaller by the same amount looks the same, but puts it in front of the gun. */
    private static final double NEARER = 0.6;
    private static final int BRASS = 0xFFC46A, COIL = 0x6FE8FF, SPARKS = 7, DUST = 8;
    private static final float LOUD = 5, HUSHED = 1.2f, HIGHER = 1.3f;
    private static final double HAND_FOV = 70, LAST_STEP = 0.02;

    /** The rows of the picture with the flashes, how far each reaches from its middle, in blocks, and how much it lights up the room. */
    private enum Fire {
        SMALL(0.24, 0.7), STAR(0.32, 1), BIG(0.4, 1.35), COIL(0.3, 1);

        private final double size, light;

        Fire(double size, double light) {
            this.size = size;
            this.light = light;
        }

        static Fire of(Gun gun) {
            return switch (gun.sound()) {
                case "pistol", "smg" -> SMALL;
                case "shotgun", "sniper", "machine_gun" -> BIG;
                case "coil" -> COIL;
                default -> STAR;
            };
        }
    }

    private static final RenderType FLASH_LAYER = RenderType.entityTranslucentEmissive(Subvoid.id("textures/entity/muzzle_flash.png"));
    /** Each kind has this many pictures. */
    private static final int PICTURES = 4;

    private record Line(List<Vec3> points, double start, int color) {}

    /**
     * @param own whether it is the player's own, which stays at the end of the barrel
     * @param turn in degrees
     */
    private record Flash(Vec3 at, double start, boolean own, Fire fire, int picture, double turn, double size) {}

    private static final List<Line> LINES = new ArrayList<>();
    private static final List<Flash> FLASHES = new ArrayList<>();
    private static int lastPicture;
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
        Held.Gun held = shooter instanceof LivingEntity holder ? Held.of(holder) : null;
        Vec3 muzzle = own && minecraft.options.getCameraType().isFirstPerson() ? muzzle(minecraft) : held == null ? barrel(aimed.from(), aimed.yaw(), aimed.pitch()) : held.muzzle();
        int color = gun.sound().equals("coil") ? COIL : BRASS;
        play(level, muzzle, Guns.sound("gun." + gun.sound()), shot.quiet() ? HUSHED : LOUD, shot.quiet() ? HIGHER : 1, own);
        // Never the same picture twice in a row.
        lastPicture = (lastPicture + 1 + level.random.nextInt(PICTURES - 1)) % PICTURES;
        if (!shot.quiet()) Torches.flash(muzzle, Fire.of(gun).light, color, own);
        if (!shot.quiet()) FLASHES.add(new Flash(muzzle, now(), own, Fire.of(gun), lastPicture, level.random.nextDouble() * 360, 0.85 + level.random.nextDouble() * 0.3));
        for (Vec3 direction : Bullets.directions(aimed.yaw(), aimed.pitch(), shot.number(), aimed.spread(), ammo.pellets(), ammo.scatter())) {
            Bullets.Path path = Bullets.fly(level, shooter == null ? minecraft.player : shooter, gun, ammo.power(gun), aimed.from(), direction, Past.Moment::of);
            List<Vec3> points = new ArrayList<>(path.points());
            points.set(0, muzzle);
            LINES.add(new Line(points, now(), color));
            boolean loud = true;
            for (Bullets.Struck struck : path.struck()) {
                if (struck.block() == null) continue;
                Holes.add(level, struck, gun, ammo);
                strike(level, struck, loud && (ammo.pellets() == 1 || level.random.nextInt(3) == 0));
                loud = false;
            }
            if (!own) passing(level, minecraft.gameRenderer.getMainCamera().getPosition(), path);
        }
    }

    /** About where someone else holds the end of their barrel. */
    static Vec3 barrel(Vec3 eyes, float yaw, float pitch) { return eyes.add(Vec3.directionFromRotation(pitch, yaw).scale(1.1)).add(Vec3.directionFromRotation(0, yaw + 90).scale(0.3)).subtract(0, 0.2, 0); }

    private static void play(ClientLevel level, Vec3 at, SoundEvent sound, float volume, boolean own) { play(level, at, sound, volume, 1, own); }

    private static void play(ClientLevel level, Vec3 at, SoundEvent sound, float volume, float pitch, boolean own) {
        level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch * (0.96f + level.random.nextFloat() * 0.08f), !own);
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
    static Vec3 muzzle(Minecraft minecraft) { return held(minecraft, GunView.muzzle()); }

    /** The same for any part of the gun in the player's hand. */
    static Vec3 held(Minecraft minecraft, Vec3 part) {
        var camera = minecraft.gameRenderer.getMainCamera();
        double wide = Math.tan(Math.toRadians(fov) / 2) / Math.tan(Math.toRadians(HAND_FOV) / 2);
        Quaternionf view = camera.rotation();
        Vector3f seen = part.toVector3f().rotate(new Quaternionf(view).conjugate()).mul((float) wide, (float) wide, 1);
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
        source.endBatch(RenderType.lightning());
        FLASHES.removeIf(flash -> now - flash.start > FLASH);
        VertexConsumer pictures = source.getBuffer(FLASH_LAYER);
        boolean firstPerson = minecraft.options.getCameraType().isFirstPerson();
        for (Flash flash : FLASHES) if (!flash.own || !firstPerson) draw(pictures, flash, (now - flash.start) / FLASH, flash.at.subtract(eye), 1, new Vec3(event.getCamera().getLeftVector()), new Vec3(event.getCamera().getUpVector()));
        source.endBatch(FLASH_LAYER);
    }

    /** The player's own flash is in front of the gun, which would hide most of it. The gun is drawn when the turn of the empty hand comes. */
    @SubscribeEvent
    static void onHand(RenderHandEvent event) {
        if (event.getHand() != InteractionHand.OFF_HAND || GunControls.scoped() || !(event.getMultiBufferSource() instanceof MultiBufferSource.BufferSource source)) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && GunControls.gun() != null) {
            source.endBatch();
            GunView.reticle(source, player.getMainHandItem());
        }
        if (FLASHES.stream().noneMatch(Flash::own)) return;
        source.endBatch();
        VertexConsumer pictures = source.getBuffer(FLASH_LAYER);
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        double now = now();
        for (Flash flash : FLASHES) if (flash.own && now - flash.start < FLASH) draw(pictures, flash, (now - flash.start) / FLASH, GunView.muzzle().scale(NEARER), NEARER, new Vec3(camera.getLeftVector()), new Vec3(camera.getUpVector()));
        source.endBatch(FLASH_LAYER);
    }

    /** Draws the part of a line that has been reached. Returns whether there is more to come. */
    private static boolean draw(VertexConsumer buffer, Line line, double reached, Vec3 eye) {
        double done = 0;
        for (int i = 1; i < line.points.size(); i++) {
            Vec3 from = line.points.get(i - 1), way = line.points.get(i).subtract(from);
            double length = way.length(), a = Math.max(0, reached - LENGTH - done), b = Math.min(length, reached - done);
            if (length > 0 && a < b) ribbon(buffer, from.add(way.scale(a / length)).subtract(eye), from.add(way.scale(b / length)).subtract(eye), line.color, WIDTH, brightness(a + done, reached), brightness(b + done, reached));
            done += length;
        }
        return reached - LENGTH < done;
    }

    private static int brightness(double at, double reached) { return (int) (220 * Math.clamp(1 - (reached - at) / LENGTH, 0, 1)); }

    /** A flat strip that faces the eye. It gets wider far away, so that it stays visible. */
    static void ribbon(VertexConsumer buffer, Vec3 a, Vec3 b, int color, double width, int start, int end) {
        Vec3 side = b.subtract(a).cross(a.add(b)).normalize();
        Vec3 atA = side.scale(width * (1 + a.length() / 14)), atB = side.scale(width * (1 + b.length() / 14));
        quad(buffer, a.subtract(atA), a.add(atA), b.add(atB), b.subtract(atB), color, start, end);
    }

    /** A picture that faces the eye. It shrinks and fades at the end. @param age from 0 to 1 @param part how much of its size it has */
    private static void draw(VertexConsumer buffer, Flash flash, double age, Vec3 at, double part, Vec3 left, Vec3 up) {
        double end = Math.clamp((age - WHOLE) / (1 - WHOLE), 0, 1), aimed = flash.own ? Mth.lerp(GunControls.aim(), 1, AIMED) : 1;
        double size = flash.fire.size * flash.size * part * aimed * (1 - 0.35 * end), angle = Math.toRadians(flash.turn);
        Vec3 out = left.scale(Math.cos(angle)).add(up.scale(Math.sin(angle))).scale(size), across = left.scale(-Math.sin(angle)).add(up.scale(Math.cos(angle))).scale(size);
        float u = (float) flash.picture / PICTURES, v = (float) flash.fire.ordinal() / Fire.values().length, wide = 1f / PICTURES, high = 1f / Fire.values().length;
        int bright = (int) (255 * (1 - 0.5 * end));
        corner(buffer, at.add(out).add(across), u, v, bright);
        corner(buffer, at.add(out).subtract(across), u, v + high, bright);
        corner(buffer, at.subtract(out).subtract(across), u + wide, v + high, bright);
        corner(buffer, at.subtract(out).add(across), u + wide, v, bright);
    }

    private static void corner(VertexConsumer buffer, Vec3 at, float u, float v, int bright) {
        buffer.addVertex((float) at.x, (float) at.y, (float) at.z).setColor(255, 255, 255, bright).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
    }

    /** Both sides are drawn, because the game leaves out what faces away. */
    private static void quad(VertexConsumer buffer, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, int near, int far) {
        Vec3[] corners = {a, b, c, d, d, c, b, a};
        int[] bright = {near, near, far, far, far, far, near, near};
        for (int i = 0; i < corners.length; i++) buffer.addVertex((float) corners[i].x, (float) corners[i].y, (float) corners[i].z).setColor(color >> 16 & 255, color >> 8 & 255, color & 255, bright[i]);
    }
}
