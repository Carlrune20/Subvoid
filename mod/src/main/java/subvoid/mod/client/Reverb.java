package subvoid.mod.client;

import com.mojang.logging.LogUtils;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;
import org.slf4j.Logger;
import subvoid.sim.sound.Muffle;
import subvoid.sim.sound.Surroundings;

/** The effects of the sound card: one echo that everything in the world shares, and a filter for each sound. All calls are safe when there are none. */
final class Reverb {
    private static final Logger LOG = LogUtils.getLogger();
    /** How loud the echo of the smallest bare room is, next to the sound itself. */
    private static final float GAIN = 0.5f;

    private static volatile boolean works;
    private static int slot, effect, direct, send;

    private Reverb() {}

    /** The engine has started again, and everything from before is gone. */
    static void start() {
        works = false;
        long context = ALC10.alcGetCurrentContext();
        if (context == 0 || !ALC10.alcIsExtensionPresent(ALC10.alcGetContextsDevice(context), "ALC_EXT_EFX") || AL.getCapabilities().alGenEffects == 0) {
            LOG.warn("No sound effects on this device, so nothing echoes or is muffled");
            return;
        }
        AL10.alGetError();
        effect = EXTEfx.alGenEffects();
        EXTEfx.alEffecti(effect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_EAXREVERB);
        slot = EXTEfx.alGenAuxiliaryEffectSlots();
        // How loud the echo of a sound is depends on how the sound gets to the ear, which is worked out here.
        EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_AUXILIARY_SEND_AUTO, AL10.AL_FALSE);
        direct = filter();
        send = filter();
        int error = AL10.alGetError();
        works = error == AL10.AL_NO_ERROR;
        if (works) show(Surroundings.Echo.NONE, 0);
        else LOG.warn("Sound effects do not work on this device: error {}", error);
    }

    private static int filter() {
        int filter = EXTEfx.alGenFilters();
        EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
        return filter;
    }

    /** @param strength how loud, where 1 is usual */
    static void show(Surroundings.Echo echo, double strength) {
        if (!works) return;
        float gain = (float) Math.min(1, echo.gain() * strength);
        EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_DENSITY, 1);
        EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_DIFFUSION, (float) echo.diffusion());
        EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_GAIN, GAIN);
        EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_GAINHF, 0.8f);
        EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_DECAY_TIME, (float) echo.decay());
        EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_DECAY_HFRATIO, (float) echo.high());
        EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_DECAY_LFRATIO, (float) echo.low());
        // The first reflections stay low: one clear echo sounds like a tin can.
        EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_REFLECTIONS_GAIN, 0.35f * gain);
        EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_REFLECTIONS_DELAY, (float) echo.early());
        EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_LATE_REVERB_GAIN, gain);
        EXTEfx.alEffectf(effect, EXTEfx.AL_EAXREVERB_LATE_REVERB_DELAY, (float) echo.late());
        EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_EFFECT, effect);
    }

    /** Sets how a sound that plays arrives. Only for the thread of the sound engine. @param echo how much of it gets into the echo */
    static void set(int source, Muffle muffle, double echo) {
        if (!works) return;
        pass(direct, muffle);
        AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, direct);
        pass(send, new Muffle(echo, Math.sqrt(muffle.treble())));
        AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, slot, 0, send);
    }

    private static void pass(int filter, Muffle muffle) {
        EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAIN, (float) Math.clamp(muffle.gain(), 0, 1));
        EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAINHF, (float) Math.clamp(muffle.treble(), 0, 1));
    }
}
