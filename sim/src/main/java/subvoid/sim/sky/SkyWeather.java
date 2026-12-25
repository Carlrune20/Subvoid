package subvoid.sim.sky;

import java.util.Random;

/** Makes the same sky look different each time: more or fewer clouds, a stronger or weaker sun, a clearer or fainter nebula. */
public final class SkyWeather {
    private static final float MORE_CLOUDS = 0.2f, MOST_CLOUDS = 0.95f;
    /** Clouds of a cloudy turn hide what is behind them at least this well. */
    private static final float DENSE = 0.9f;
    private static final float SUN_FADES = 0.4f, LIGHT_FADES = 0.25f;
    private static final float DIMMER = 0.35f, BRIGHTER = 0.5f;
    /** Ticks for the slow and the quick part of how clouds open in front of the sun. */
    private static final double SLOW = 2900, QUICK = 1130;

    private SkyWeather() {}

    /** Changes the values of a sky for one turn. The turn alone decides, so everyone sees the same. */
    public static void vary(float[] sky, SkySchedule.Pick pick) {
        Random random = new Random(pick.turn() * 6151 + pick.when().ordinal() * 15485863L);
        random.nextInt();
        float cloudy = random.nextFloat() * 2 - 1, sun = 0.85f + 0.35f * random.nextFloat(), nebula = 0.7f + 0.5f * random.nextFloat();
        int clouds = SkyPart.CLOUD_LIGHT.firstNumber(), weight = SkyPart.CLOUD_DARK.firstNumber();
        sky[clouds] = Math.clamp(sky[clouds] + cloudy * MORE_CLOUDS, 0, Math.max(sky[clouds], MOST_CLOUDS));
        sky[weight] += (Math.max(sky[weight], DENSE) - sky[weight]) * Math.max(cloudy, 0);
        sky[SkyPart.SUN_FORM.firstNumber()] *= sun * (1 - SUN_FADES * cloudy);
        sky[SkyPart.SUNLIGHT.firstNumber()] *= 1 - LIGHT_FADES * cloudy;
        for (SkyPart part : new SkyPart[] {SkyPart.NEBULA_CORE, SkyPart.NEBULA_LEFT, SkyPart.NEBULA_RIGHT}) sky[part.firstNumber()] *= nebula;
    }

    /** How far the clouds in front of the sun are open at a time, from 0 to 1. They open for about a minute every few minutes. */
    public static float sunOut(double ticks) {
        double open = Math.sin(ticks * 2 * Math.PI / SLOW) + 0.5 * Math.sin(ticks * 2 * Math.PI / QUICK + 1);
        double t = Math.clamp((open + 0.1) / 0.9, 0, 1);
        return (float) (t * t * (3 - 2 * t));
    }

    /** Sunlight on the ground follows the clouds in front of the sun, in skies where they open and close. */
    public static void breakThrough(float[] sky, float sunOut) {
        float breaks = sky[SkyPart.SUN_FORM.firstNumber() + 1];
        sky[SkyPart.SUNLIGHT.firstNumber()] *= 1 + breaks * (BRIGHTER * sunOut - DIMMER * (1 - sunOut));
    }
}
