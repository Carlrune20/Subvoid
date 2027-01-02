package subvoid.mod.client;

import com.mojang.blaze3d.audio.Channel;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import net.neoforged.neoforge.client.event.sound.PlayStreamingSourceEvent;
import net.neoforged.neoforge.client.event.sound.SoundEngineLoadEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.Subvoid;
import subvoid.sim.sound.Muffle;
import subvoid.sim.sound.Surface;
import subvoid.sim.sound.Surroundings;
import subvoid.sim.sound.Surroundings.Echo;

/**
 * What the player hears of the world around them. Rays from the ear bounce off what is there. They tell how big the place is, what it is made of and how much sky is above,
 * and from that comes the echo. Sounds behind walls are dull and quiet, unless they find a way around.
 */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
public final class Hearing {
    private static final ModConfigSpec.Builder OPTIONS = new ModConfigSpec.Builder();
    private static final ModConfigSpec.BooleanValue ECHOES = OPTIONS.comment("Rooms echo by their size and by what their walls are made of.").define("echoes", true);
    private static final ModConfigSpec.IntValue STRENGTH = OPTIONS.comment("How loud echoes are, in percent, indoors and after shots in the open.").defineInRange("echo_strength", 100, 0, 200);
    private static final ModConfigSpec.BooleanValue MUFFLING = OPTIONS.comment("Walls, water and distance make sounds dull and quiet.").define("muffling", true);
    public static final ModConfigSpec CONFIG = OPTIONS.build();

    /** All rays are sent once in {@code RAYS / EACH} ticks. */
    private static final int RAYS = 96, EACH = 16, BOUNCES = 4;
    private static final double REACH = 56, APART = 0.01, SMOOTH = 0.2;
    /** Sounds this close are in the hands or under the feet of the player, and nothing is in between. */
    private static final double CLOSE = 1.5;
    /** Ways around corners are looked for at this many places that the ear can see, and in this many steps along the rays that go farthest. Sounds that play are looked at again every few ticks. */
    private static final int WAYS = 96, FAR = 16, STEPS = 3, AGAIN = 4, KEPT = 8;
    /** Ticks to wait for a sound that should play. It may never do so, for example when it is turned down. */
    private static final int WAITING = 60;
    /** Blocks away at which half of a sound gets into the echo. */
    private static final double HALF = 40;

    private record Leg(Vec3 end, double distance, Acoustics.@Nullable Hit hit) {}

    private record Ray(double rise, Leg[] legs) {}

    /** @param from where it seems to come from, or null if that is where it is */
    private record Heard(Muffle muffle, double echo, @Nullable Vec3 from, int since) {}

    private static final Ray[] AROUND = new Ray[RAYS];
    private static final Deque<Detour> KNOWN = new ArrayDeque<>();
    private static final Random RANDOM = new Random();
    /** Worked out on the thread of the game, and used on that of the sound engine. */
    private static final Map<SoundInstance, Heard> HEARD = new ConcurrentHashMap<>();
    private static @Nullable SoundEngine engine;
    private static @Nullable ClientLevel world;
    private static volatile boolean restarted;
    /** The rays that got the farthest before they met anything. */
    private static List<Ray> farthest = List.of();
    private static Echo echo = Echo.NONE;
    private static int next, ticks;

    private Hearing() {}

    /** What the player's surroundings sound like now. */
    public static Echo echo() { return echo; }

    static double strength() { return ECHOES.get() ? STRENGTH.get() / 100.0 : 0; }

    private static Vec3 ear() { return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(); }

    private static boolean sunk() { return Minecraft.getInstance().player.isUnderWater(); }

    static void onEngine(SoundEngineLoadEvent event) {
        engine = event.getEngine();
        restarted = true;
        HEARD.clear();
    }

    @SubscribeEvent
    static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) { Acoustics.forget(); }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (restarted) {
            restarted = false;
            Reverb.start();
        }
        if (minecraft.level == null || minecraft.player == null || minecraft.isPaused()) return;
        ticks++;
        boolean fresh = world != minecraft.level;
        if (fresh) KNOWN.clear();
        world = minecraft.level;
        Vec3 ear = ear();
        for (int i = 0; i < (fresh ? RAYS : EACH); i++) {
            AROUND[next] = send(world, ear, way(next));
            next = (next + 1) % RAYS;
        }
        farthest = Arrays.stream(AROUND).filter(Objects::nonNull).sorted(Comparator.comparingDouble(ray -> -ray.legs[0].distance)).limit(FAR).toList();
        Echo found = gather();
        echo = fresh ? found : echo.toward(found, SMOOTH);
        Reverb.show(echo, strength());
        follow(ear);
    }

    /** Evenly spread over all directions, and turned a little every time. */
    private static Vec3 way(int ray) {
        double up = 1 - 2 * (ray + RANDOM.nextDouble()) / RAYS, turn = ray * 2.399963 + RANDOM.nextDouble() * 0.5, flat = Math.sqrt(1 - up * up);
        return new Vec3(Math.cos(turn) * flat, up, Math.sin(turn) * flat);
    }

    private static Ray send(ClientLevel level, Vec3 from, Vec3 way) {
        double rise = way.y;
        Leg[] legs = new Leg[BOUNCES];
        for (int i = 0; i < BOUNCES; i++) {
            Vec3 to = from.add(way.scale(REACH));
            Acoustics.Hit hit = Acoustics.hit(level, from, to);
            if (hit == null) {
                // Halls can be bigger than the reach, and then the end is a wall that nobody has seen yet.
                legs[i] = new Leg(to, REACH, Acoustics.sky(level, to) ? null : new Acoustics.Hit(to, Direction.UP, Surface.STONE));
                break;
            }
            legs[i] = new Leg(hit.at(), hit.at().distanceTo(from), hit);
            Vec3 out = Vec3.atLowerCornerOf(hit.face().getNormal());
            Vec3 mirrored = way.subtract(out.scale(2 * way.dot(out))), scattered = out.add(new Vec3(RANDOM.nextGaussian(), RANDOM.nextGaussian(), RANDOM.nextGaussian()).normalize());
            way = mirrored.lerp(scattered, hit.surface().rough()).normalize();
            from = hit.at().add(out.scale(APART));
        }
        return new Ray(rise, legs);
    }

    private static Echo gather() {
        Surroundings around = new Surroundings();
        int rays = 0;
        for (Ray ray : AROUND) {
            if (ray == null) continue;
            rays++;
            for (int i = 0; i < BOUNCES && ray.legs[i] != null; i++) {
                if (ray.legs[i].hit == null) around.escape(i == 0, ray.rise);
                else around.hit(i == 0, ray.rise, ray.legs[i].hit.face().getAxis().isHorizontal(), ray.legs[i].distance, ray.legs[i].hit.surface());
            }
        }
        return around.echo(rays);
    }

    /** How much sky is above another place, 0 to 1. */
    static double open(ClientLevel level, Vec3 at) {
        int open = 0, all = 12;
        for (int i = 0; i < all; i++) {
            double up = (i + 0.5) / all, turn = i * 2.399963, flat = Math.sqrt(1 - up * up);
            Vec3 to = at.add(Math.cos(turn) * flat * REACH, up * REACH, Math.sin(turn) * flat * REACH);
            if (Acoustics.hit(level, at, to) == null && Acoustics.sky(level, to)) open++;
        }
        return (double) open / all;
    }

    private static boolean placed(SoundInstance sound) { return !sound.isRelative() && sound.getAttenuation() != SoundInstance.Attenuation.NONE && sound.getSource() != SoundSource.MUSIC && sound.getSource() != SoundSource.MASTER; }

    private static Heard hear(ClientLevel level, Vec3 ear, SoundInstance sound) {
        Vec3 at = new Vec3(sound.getX(), sound.getY() + 0.1, sound.getZ());
        double distance = at.distanceTo(ear);
        Muffle muffle = Muffle.CLEAR;
        Vec3 from = null;
        if (MUFFLING.get() && distance > CLOSE && distance < 160) {
            double loss = Acoustics.loss(level, ear, at);
            if (loss > 0) {
                muffle = Muffle.through(loss);
                Detour detour = detour(level, ear, at);
                if (detour != null) {
                    double way = detour.length(ear, at);
                    Muffle around = Muffle.around(way - distance);
                    if (around.gain() > muffle.gain()) {
                        muffle = around;
                        // As far away as it is in a straight line, or quiet sounds would end before the corner does.
                        from = ear.add(detour.first.subtract(ear).normalize().scale(distance)).subtract(0, 0.1, 0);
                        distance = way;
                    }
                }
            }
            muffle = muffle.over(distance);
        }
        if (MUFFLING.get() && distance > CLOSE && sunk()) muffle = muffle.sunk();
        return new Heard(muffle, Math.sqrt(muffle.gain()) * HALF / (HALF + distance), from, ticks);
    }

    /**
     * A way around what is in between.
     *
     * @param first where it leaves the straight line from the ear
     * @param last the place that the sound can see. It can be the same
     */
    private record Detour(Vec3 first, Vec3 last) {
        double length(Vec3 ear, Vec3 sound) { return first.distanceTo(ear) + last.distanceTo(first) + sound.distanceTo(last); }
    }

    /** The shortest way around that is known, or null. Everywhere a ray went is a candidate, and so are the ways that helped lately, because few rays find a door. */
    private static @Nullable Detour detour(ClientLevel level, Vec3 ear, Vec3 sound) {
        Detour best = null;
        double least = 3 * ear.distanceTo(sound) + 12;
        for (Detour known : KNOWN) {
            if (known.length(ear, sound) >= least || Acoustics.loss(level, known.last, sound) > 0 || Acoustics.loss(level, ear, known.first) > 0) continue;
            least = known.length(ear, sound);
            best = known;
        }
        boolean found = false;
        for (int i = 0, tried = 0; i < 2 * RAYS && tried < WAYS; i++) {
            // Rays that go far may have found an opening. The others are not taken in order, because neighbors see much the same.
            boolean far = i % 2 == 0 && i / 2 < FAR * STEPS && farthest.size() == FAR;
            Ray ray = far ? farthest.get(i / 2 % FAR) : AROUND[i * 37 % RAYS];
            if (ray == null) continue;
            // Not at the wall itself, but somewhere on the way to it, and rather close. Some tries go around one more corner.
            double part = far ? (i / 2 / FAR + RANDOM.nextDouble()) / STEPS : RANDOM.nextDouble();
            part = 0.05 + 0.9 * part * part;
            Vec3 first = ray.legs[0].end, last = first;
            if (far || i % 4 == 1 || ray.legs[1] == null) first = last = ear.lerp(first, part);
            else last = first.lerp(ray.legs[1].end, part);
            Detour way = new Detour(first, last);
            if (way.length(ear, sound) >= least) continue;
            tried++;
            if (Acoustics.loss(level, last, sound) > 0) continue;
            least = way.length(ear, sound);
            best = way;
            found = true;
        }
        if (found) {
            KNOWN.addFirst(best);
            if (KNOWN.size() > KEPT) KNOWN.removeLast();
        }
        return best;
    }

    @SubscribeEvent
    static void onPlay(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        Minecraft minecraft = Minecraft.getInstance();
        if (sound == null || minecraft.level == null || minecraft.player == null || !minecraft.isSameThread() || !placed(sound)) return;
        HEARD.put(sound, hear(minecraft.level, ear(), sound));
    }

    @SubscribeEvent
    static void onSource(PlaySoundSourceEvent event) { apply(event.getSound(), event.getChannel()); }

    @SubscribeEvent
    static void onStream(PlayStreamingSourceEvent event) { apply(event.getSound(), event.getChannel()); }

    private static void apply(SoundInstance sound, Channel channel) {
        Heard heard = HEARD.get(sound);
        if (heard == null) return;
        Reverb.set(channel.source, heard.muffle, heard.echo);
        // Sounds that move set their place themselves.
        if (!(sound instanceof TickableSoundInstance)) channel.setSelfPosition(heard.from != null ? heard.from : new Vec3(sound.getX(), sound.getY(), sound.getZ()));
    }

    /** Someone who walks around a corner hears what is there better and better. */
    private static void follow(Vec3 ear) {
        if (engine == null) return;
        int turn = 0;
        for (Iterator<Map.Entry<SoundInstance, Heard>> all = HEARD.entrySet().iterator(); all.hasNext(); turn++) {
            Map.Entry<SoundInstance, Heard> entry = all.next();
            SoundInstance sound = entry.getKey();
            ChannelAccess.ChannelHandle channel = engine.instanceToChannel.get(sound);
            if (channel == null || channel.isStopped()) {
                if (ticks - entry.getValue().since > WAITING || channel != null) all.remove();
                continue;
            }
            if ((turn + ticks) % AGAIN != 0) continue;
            entry.setValue(hear(world, ear, sound));
            channel.execute(live -> apply(sound, live));
        }
    }
}
