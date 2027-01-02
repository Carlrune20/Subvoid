package subvoid.mod.client;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import subvoid.mod.arms.Guns;
import subvoid.sim.sound.Surroundings;

/** The sounds of shots, and how they roll away over open land. */
final class GunSounds {
    /** How loud a shot is. 1 is heard up to 16 blocks away. */
    private static final float LOUD = 5, HUSHED = 0.95f;
    /** How loud the echo in the open is next to the shot, and how much of it goes on when the next shot comes. */
    private static final double ROLL = 0.5, NEXT = 0.45;
    /** How far the echo is heard, in blocks. It goes further than the shot. */
    private static final double FAR = 150;
    /** Someone who shoots fast starts an echo at most once in this many ticks, and has at most this many of them. */
    private static final int PAUSE = 2, MOST = 7;
    /** Ticks between two shots that sound like one burst. */
    private static final int BURST = 12;
    private static final int TRIES = 4;

    private static final Map<ResourceLocation, ResourceLocation> LAST = new HashMap<>();
    private static final Map<Integer, Deque<Roll>> ROLLS = new HashMap<>();

    private GunSounds() {}

    /** Plays a sound in the world. It takes its time to get here, and never uses the same recording twice in a row. */
    static void play(ClientLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        double distance = at.distanceTo(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        Minecraft.getInstance().getSoundManager().playDelayed(new Varied(sound, volume, pitch * (0.97f + level.random.nextFloat() * 0.06f), at), (int) (distance / Surroundings.SPEED * 20));
    }

    /** @param shooter the number of whoever shot */
    static void shot(ClientLevel level, int shooter, Vec3 muzzle, String gun, boolean quiet) {
        play(level, muzzle, Guns.sound("gun." + gun + (quiet ? ".quiet" : "")), quiet ? HUSHED : LOUD, 1);
        if (!quiet) roll(level, shooter, muzzle, gun);
    }

    private static void roll(ClientLevel level, int shooter, Vec3 muzzle, String gun) {
        ROLLS.values().removeIf(rolls -> {
            rolls.removeIf(Roll::isStopped);
            return rolls.isEmpty();
        });
        Surroundings.Echo echo = Hearing.echo();
        Vec3 ear = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double distance = muzzle.distanceTo(ear), open = Math.sqrt(echo.open() * (distance < 3 ? echo.open() : Hearing.open(level, muzzle)));
        double size = switch (gun) { case "pistol", "smg" -> 0.7; case "sniper", "shotgun", "coil" -> 1.15; case "marksman", "machine_gun" -> 1; default -> 0.85; };
        // Walls on both sides keep more of it than an open field with as little sky.
        double walls = echo.walls(), loud = ROLL * Hearing.strength() * size * Math.pow(open, 1 - walls / 2) * Math.max(0, 1 - distance / FAR);
        if (loud < 0.01) return;
        Deque<Roll> rolls = ROLLS.computeIfAbsent(shooter, id -> new ArrayDeque<>());
        long now = level.getGameTime();
        if (!rolls.isEmpty() && now - rolls.getLast().start < PAUSE) return;
        for (Roll roll : rolls) if (now - roll.start < BURST) roll.goal = Math.min(roll.goal, NEXT);
        if (rolls.size() >= MOST) rolls.removeFirst().goal = 0;
        // Between walls it is shorter and brighter than over a field.
        int delay = (int) (distance / Surroundings.SPEED * 20);
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        Roll field = new Roll(Guns.sound(walls > 0.5 ? "echo.walls" : size > 1 ? "echo.open_big" : "echo.open"), loud, now, level.random);
        rolls.add(field);
        sounds.playDelayed(field, delay);
    }

    private static class Varied extends SimpleSoundInstance {
        Varied(SoundEvent sound, float volume, float pitch, Vec3 at) { super(sound, SoundSource.PLAYERS, volume, pitch, RandomSource.create(), at.x, at.y, at.z); }

        @Override
        public WeighedSoundEvents resolve(SoundManager manager) {
            WeighedSoundEvents all = super.resolve(manager);
            for (int i = 0; i < TRIES && sound.getLocation().equals(LAST.get(location)); i++) all = super.resolve(manager);
            LAST.put(location, sound.getLocation());
            return all;
        }
    }

    /** What the land gives back of a shot. It is all around, so it has no place. */
    private static final class Roll extends AbstractTickableSoundInstance {
        private final long start;
        private final double loud;
        private double share = 1, goal = 1;

        Roll(SoundEvent sound, double loud, long start, RandomSource random) {
            super(sound, SoundSource.PLAYERS, random);
            this.loud = loud;
            this.start = start;
            relative = true;
            attenuation = Attenuation.NONE;
            pitch = 0.95f + random.nextFloat() * 0.1f;
            volume = (float) loud;
        }

        @Override
        public void tick() {
            share += (goal - share) * 0.4;
            volume = (float) (loud * share);
            if (goal == 0 && share < 0.02) stop();
        }
    }
}
